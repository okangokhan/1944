package com.finanskokpit.data.repository

import com.finanskokpit.core.money.Fmt
import com.finanskokpit.core.text.TurkishNormalizer
import com.finanskokpit.core.time.AppClock
import com.finanskokpit.core.time.TrDate
import com.finanskokpit.data.local.AppJson
import com.finanskokpit.data.local.BackupEntry
import com.finanskokpit.data.local.BackupManager
import com.finanskokpit.data.local.JsonStorage
import com.finanskokpit.data.local.StorageProblem
import com.finanskokpit.data.local.sha256
import com.finanskokpit.data.model.Account
import com.finanskokpit.data.model.AccountType
import com.finanskokpit.data.model.AppData
import com.finanskokpit.data.model.AppSettings
import com.finanskokpit.data.model.BackupBundle
import com.finanskokpit.data.model.BalanceCount
import com.finanskokpit.data.model.Category
import com.finanskokpit.data.model.ChangeAction
import com.finanskokpit.data.model.ChangeLogEntry
import com.finanskokpit.data.model.CoreData
import com.finanskokpit.data.model.CostGroup
import com.finanskokpit.data.model.Entity
import com.finanskokpit.data.model.EntityType
import com.finanskokpit.data.model.ExpenseEntry
import com.finanskokpit.data.model.HistoryData
import com.finanskokpit.data.model.IncomeChannel
import com.finanskokpit.data.model.IncomeEntry
import com.finanskokpit.data.model.RecurringRule
import com.finanskokpit.data.model.SCHEMA_VERSION
import com.finanskokpit.data.model.Supplier
import com.finanskokpit.data.model.Transfer
import com.finanskokpit.data.model.YearData
import com.finanskokpit.data.model.entityType
import com.finanskokpit.data.model.withDeletedAt
import com.finanskokpit.domain.recurring.RecurringGenerator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import java.io.InputStream
import java.io.OutputStream
import java.time.LocalDate
import java.util.UUID

sealed interface Change {
    data class Put(val entity: Entity) : Change
    data class PutSettings(val settings: AppSettings) : Change
}

sealed interface CommitResult {
    data class Success(val groupId: String, val summary: String) : CommitResult
    data class Failure(val message: String) : CommitResult
}

data class RepoStatus(
    val readOnly: Boolean = false,
    val problems: List<StorageProblem> = emptyList(),
    val lastInfo: String? = null,
)

data class BundlePreview(val bundle: BackupBundle, val incomes: Int, val expenses: Int, val years: List<Int>)

fun newId(): String = UUID.randomUUID().toString()

class FinanceRepository(
    private val storage: JsonStorage,
    val backups: BackupManager,
    private val clock: AppClock,
) {
    private val mutex = Mutex()
    private val _data = MutableStateFlow<AppData?>(null)
    val data: StateFlow<AppData?> = _data.asStateFlow()
    private val _status = MutableStateFlow(RepoStatus())
    val status: StateFlow<RepoStatus> = _status.asStateFlow()

    private class Dirty {
        var core = false
        val years = mutableSetOf<Int>()
        var history = false
    }

    // ------------------------------------------------------------ Yükleme

    suspend fun ensureLoaded() {
        if (_data.value != null) return
        mutex.withLock {
            if (_data.value == null) loadLocked()
        }
    }

    suspend fun reload() = mutex.withLock { loadLocked() }

    private suspend fun loadLocked() = withContext(Dispatchers.IO) {
        val outcome = storage.loadAll(backups)
        val now = clock.nowMillis()
        var core = outcome.core
        var needsCoreWrite = false
        if (core == null) {
            core = DefaultData.seed(now, clock.today())
            needsCoreWrite = !outcome.readOnly
        }
        var data = AppData(core, outcome.years, outcome.history)
        val dirty = Dirty()
        if (needsCoreWrite) dirty.core = true

        if (!outcome.readOnly) {
            data = purgeOld(data, now, dirty)
            data = trimHistory(data, now, dirty)
        }
        var info: String? = null
        if (!outcome.readOnly) {
            val gen = RecurringGenerator.generate(
                data.core.rules, data.years.values.flatMap { it.expenses }.map { it.id }.toSet(), clock.today(), now,
            )
            if (!gen.isEmpty) {
                data = applyGenerated(data, gen, now, dirty)
                if (gen.summary.isNotEmpty()) info = "${gen.summary.size} sabit gider oluşturuldu: ${gen.summary.joinToString(", ")}"
            }
        }
        if (!outcome.readOnly && (dirty.core || dirty.years.isNotEmpty() || dirty.history)) {
            persist(data, dirty, now)
        }
        _data.value = data
        _status.value = RepoStatus(outcome.readOnly, outcome.problems, info)
        if (!outcome.readOnly) runCatching { backups.dailyBackupIfNeeded(clock.today(), data.recordCount, now) }
    }

    /** Uygulama ön plana geldiğinde / gün değiştiğinde. */
    suspend fun runDailyTasks(): String? = mutex.withLock {
        val data = _data.value ?: return@withLock null
        if (_status.value.readOnly) return@withLock null
        val now = clock.nowMillis()
        val gen = RecurringGenerator.generate(
            data.core.rules, data.years.values.flatMap { it.expenses }.map { it.id }.toSet(), clock.today(), now,
        )
        var info: String? = null
        if (!gen.isEmpty) {
            val dirty = Dirty()
            val newData = applyGenerated(data, gen, now, dirty)
            withContext(Dispatchers.IO) { persist(newData, dirty, now) }
            _data.value = newData
            if (gen.summary.isNotEmpty()) info = "${gen.summary.size} sabit gider oluşturuldu: ${gen.summary.joinToString(", ")}"
        }
        withContext(Dispatchers.IO) { runCatching { backups.dailyBackupIfNeeded(clock.today(), _data.value!!.recordCount, now) } }
        info
    }

    private fun applyGenerated(data0: AppData, gen: RecurringGenerator.Result, now: Long, dirty: Dirty): AppData {
        var data = data0
        val groupId = newId()
        val entries = mutableListOf<ChangeLogEntry>()
        for (r in gen.updatedRules) {
            data = putEntity(data, r, dirty)
        }
        for (e in gen.newExpenses) {
            data = putEntity(data, e, dirty)
            entries += ChangeLogEntry(
                newId(), now, ChangeAction.RECURRING_GENERATED, EntityType.EXPENSE, e.id, null, encode(e),
                "Sabit gider oluşturuldu: ${e.note ?: ""} — ${Fmt.money(e.amount)} (${TrDate.date(e.date)})", groupId,
            )
        }
        if (entries.isNotEmpty()) {
            data = data.copy(history = data.history.copy(entries = data.history.entries + entries))
            dirty.history = true
        }
        return data
    }

    private fun purgeOld(data0: AppData, now: Long, dirty: Dirty): AppData {
        val limit = now - 30L * 24 * 3600 * 1000
        var data = data0
        val years = data.years.toMutableMap()
        for ((y, yd) in data.years) {
            val n = yd.copy(
                incomes = yd.incomes.filter { (it.deletedAt ?: Long.MAX_VALUE) >= limit },
                expenses = yd.expenses.filter { e ->
                    // Sabit gider örnekleri kimlik olarak kalır ki tekrar üretilmesin
                    (e.deletedAt ?: Long.MAX_VALUE) >= limit || e.recurringRuleId != null
                },
                transfers = yd.transfers.filter { (it.deletedAt ?: Long.MAX_VALUE) >= limit },
                counts = yd.counts.filter { (it.deletedAt ?: Long.MAX_VALUE) >= limit },
            )
            if (n != yd) {
                years[y] = n
                dirty.years += y
            }
        }
        data = data.copy(years = years)
        val c = data.core
        val nc = c.copy(rules = c.rules.filter { (it.deletedAt ?: Long.MAX_VALUE) >= limit })
        if (nc != c) {
            data = data.copy(core = nc)
            dirty.core = true
        }
        return data
    }

    private fun trimHistory(data: AppData, now: Long, dirty: Dirty): AppData {
        val limit = now - 90L * 24 * 3600 * 1000
        val kept = data.history.entries.filter { it.timestamp >= limit }.takeLast(5000)
        if (kept.size == data.history.entries.size) return data
        dirty.history = true
        return data.copy(history = data.history.copy(entries = kept))
    }

    // ------------------------------------------------------------ Yazma

    private fun persist(data: AppData, dirty: Dirty, now: Long) {
        if (dirty.core) storage.writeCore(data.core)
        for (y in dirty.years.sorted()) {
            val yd = data.years[y]
            if (yd == null) storage.deleteYearFile(y) else storage.writeYear(yd)
        }
        if (dirty.history) storage.writeHistory(data.history)
        storage.writeManifest(now)
    }

    private fun encode(e: Entity): JsonElement = when (e) {
        is IncomeEntry -> AppJson.encodeToJsonElement(IncomeEntry.serializer(), e)
        is ExpenseEntry -> AppJson.encodeToJsonElement(ExpenseEntry.serializer(), e)
        is Supplier -> AppJson.encodeToJsonElement(Supplier.serializer(), e)
        is Category -> AppJson.encodeToJsonElement(Category.serializer(), e)
        is RecurringRule -> AppJson.encodeToJsonElement(RecurringRule.serializer(), e)
        is Account -> AppJson.encodeToJsonElement(Account.serializer(), e)
        is Transfer -> AppJson.encodeToJsonElement(Transfer.serializer(), e)
        is BalanceCount -> AppJson.encodeToJsonElement(BalanceCount.serializer(), e)
        else -> error("Bilinmeyen kayıt")
    }

    private fun decode(type: EntityType, el: JsonElement): Entity? = when (type) {
        EntityType.INCOME -> AppJson.decodeFromJsonElement(IncomeEntry.serializer(), el)
        EntityType.EXPENSE -> AppJson.decodeFromJsonElement(ExpenseEntry.serializer(), el)
        EntityType.SUPPLIER -> AppJson.decodeFromJsonElement(Supplier.serializer(), el)
        EntityType.CATEGORY -> AppJson.decodeFromJsonElement(Category.serializer(), el)
        EntityType.RULE -> AppJson.decodeFromJsonElement(RecurringRule.serializer(), el)
        EntityType.ACCOUNT -> AppJson.decodeFromJsonElement(Account.serializer(), el)
        EntityType.TRANSFER -> AppJson.decodeFromJsonElement(Transfer.serializer(), el)
        EntityType.COUNT -> AppJson.decodeFromJsonElement(BalanceCount.serializer(), el)
        EntityType.SETTINGS -> null
    }

    private fun YearData.containsId(id: String) =
        incomes.any { it.id == id } || expenses.any { it.id == id } || transfers.any { it.id == id } || counts.any { it.id == id }

    private fun YearData.removeId(id: String) = copy(
        incomes = incomes.filterNot { it.id == id },
        expenses = expenses.filterNot { it.id == id },
        transfers = transfers.filterNot { it.id == id },
        counts = counts.filterNot { it.id == id },
    )

    private fun yearOf(e: Entity): Int? = when (e) {
        is IncomeEntry -> e.date.year
        is ExpenseEntry -> e.date.year
        is Transfer -> e.date.year
        is BalanceCount -> e.date.year
        else -> null
    }

    private fun <T : Entity> List<T>.upsert(item: T): List<T> {
        val idx = indexOfFirst { it.id == item.id }
        return if (idx < 0) this + item else toMutableList().also { it[idx] = item }
    }

    private fun putEntity(data: AppData, e: Entity, dirty: Dirty): AppData {
        val year = yearOf(e)
        if (year != null) {
            val years = data.years.toMutableMap()
            for ((y, yd) in data.years) if (yd.containsId(e.id)) {
                years[y] = yd.removeId(e.id)
                dirty.years += y
            }
            val target = years[year] ?: YearData(year = year)
            years[year] = when (e) {
                is IncomeEntry -> target.copy(incomes = target.incomes + e)
                is ExpenseEntry -> target.copy(expenses = target.expenses + e)
                is Transfer -> target.copy(transfers = target.transfers + e)
                is BalanceCount -> target.copy(counts = target.counts + e)
                else -> target
            }
            dirty.years += year
            return data.copy(years = years)
        }
        val c = data.core
        val nc = when (e) {
            is Supplier -> c.copy(suppliers = c.suppliers.upsert(e))
            is Category -> c.copy(categories = c.categories.upsert(e))
            is RecurringRule -> c.copy(rules = c.rules.upsert(e))
            is Account -> c.copy(accounts = c.accounts.upsert(e))
            else -> c
        }
        dirty.core = true
        return data.copy(core = nc)
    }

    private fun removeEntity(data: AppData, type: EntityType, id: String, dirty: Dirty): AppData {
        return when (type) {
            EntityType.INCOME, EntityType.EXPENSE, EntityType.TRANSFER, EntityType.COUNT -> {
                val years = data.years.toMutableMap()
                for ((y, yd) in data.years) if (yd.containsId(id)) {
                    years[y] = yd.removeId(id)
                    dirty.years += y
                }
                data.copy(years = years)
            }
            else -> {
                val c = data.core
                dirty.core = true
                data.copy(
                    core = c.copy(
                        suppliers = c.suppliers.filterNot { it.id == id },
                        categories = c.categories.filterNot { it.id == id },
                        rules = c.rules.filterNot { it.id == id },
                        accounts = c.accounts.filterNot { it.id == id },
                    ),
                )
            }
        }
    }

    fun findEntity(data: AppData, type: EntityType, id: String): Entity? = when (type) {
        EntityType.INCOME -> data.years.values.firstNotNullOfOrNull { yd -> yd.incomes.firstOrNull { it.id == id } }
        EntityType.EXPENSE -> data.years.values.firstNotNullOfOrNull { yd -> yd.expenses.firstOrNull { it.id == id } }
        EntityType.TRANSFER -> data.years.values.firstNotNullOfOrNull { yd -> yd.transfers.firstOrNull { it.id == id } }
        EntityType.COUNT -> data.years.values.firstNotNullOfOrNull { yd -> yd.counts.firstOrNull { it.id == id } }
        EntityType.SUPPLIER -> data.core.suppliers.firstOrNull { it.id == id }
        EntityType.CATEGORY -> data.core.categories.firstOrNull { it.id == id }
        EntityType.RULE -> data.core.rules.firstOrNull { it.id == id }
        EntityType.ACCOUNT -> data.core.accounts.firstOrNull { it.id == id }
        EntityType.SETTINGS -> null
    }

    private fun describe(data: AppData, e: Entity): String {
        fun sup(id: String?) = id?.let { sid -> data.core.suppliers.firstOrNull { it.id == sid }?.name }
        fun cat(id: String?) = id?.let { cid -> data.core.categories.firstOrNull { it.id == cid }?.name }
        fun acc(id: String?) = id?.let { aid -> data.core.accounts.firstOrNull { it.id == aid }?.name } ?: "?"
        return when (e) {
            is IncomeEntry -> "Gelir: ${e.channel.label} — ${Fmt.money(e.grossAmount)} (${TrDate.date(e.date)})"
            is ExpenseEntry -> "Gider: ${sup(e.supplierId) ?: cat(e.categoryId) ?: "?"} — ${Fmt.money(e.amount)} (${TrDate.date(e.date)})"
            is Supplier -> "Tedarikçi: ${e.name}"
            is Category -> "Kategori: ${e.name}"
            is RecurringRule -> "Sabit gider kuralı: ${e.title}"
            is Account -> "Hesap: ${e.name}"
            is Transfer -> "Virman: ${acc(e.fromAccountId)} → ${acc(e.toAccountId)} ${Fmt.money(e.amount)}"
            is BalanceCount -> "Sayım: ${acc(e.accountId)} ${Fmt.money(e.countedAmount)} (${TrDate.date(e.date)})"
            else -> "Kayıt"
        }
    }

    private fun actionFor(before: Entity?, after: Entity): ChangeAction = when {
        before == null -> ChangeAction.CREATE
        before.deletedAt == null && after.deletedAt != null -> ChangeAction.DELETE
        before.deletedAt != null && after.deletedAt == null -> ChangeAction.RESTORE
        else -> ChangeAction.UPDATE
    }

    /**
     * Tek yazma kapısı. Tüm değişiklikler tek grupta geçmişe yazılır ve tek adımda geri alınabilir.
     */
    suspend fun commit(
        changes: List<Change>,
        actionOverride: ChangeAction? = null,
        recordHistory: Boolean = true,
        summaryOverride: String? = null,
    ): CommitResult = mutex.withLock {
        val data0 = _data.value ?: return@withLock CommitResult.Failure("Veriler henüz yüklenmedi")
        if (_status.value.readOnly) return@withLock CommitResult.Failure("Salt okunur mod: önce veri sorununu giderin (Ayarlar > Veri Sağlığı)")
        if (changes.isEmpty()) return@withLock CommitResult.Failure("Değişiklik yok")
        val now = clock.nowMillis()
        val groupId = newId()
        val dirty = Dirty()
        var data = data0
        val entries = mutableListOf<ChangeLogEntry>()
        try {
            for (ch in changes) {
                when (ch) {
                    is Change.Put -> {
                        val e = ch.entity
                        val before = findEntity(data, e.entityType(), e.id)
                        data = putEntity(data, e, dirty)
                        if (recordHistory) {
                            val action = actionOverride ?: actionFor(before, e)
                            entries += ChangeLogEntry(
                                newId(), now, action, e.entityType(), e.id,
                                before?.let { encode(it) }, encode(e),
                                "${action.label} — ${describe(data, e)}", groupId,
                            )
                        }
                    }
                    is Change.PutSettings -> {
                        val before = data.core.settings
                        data = data.copy(core = data.core.copy(settings = ch.settings))
                        dirty.core = true
                        if (recordHistory) {
                            entries += ChangeLogEntry(
                                newId(), now, ChangeAction.UPDATE, EntityType.SETTINGS, "settings",
                                AppJson.encodeToJsonElement(AppSettings.serializer(), before),
                                AppJson.encodeToJsonElement(AppSettings.serializer(), ch.settings),
                                "Güncellendi — Ayarlar", groupId,
                            )
                        }
                    }
                }
            }
            if (entries.isNotEmpty()) {
                data = data.copy(history = data.history.copy(entries = (data.history.entries + entries).takeLast(5000)))
                dirty.history = true
            }
            withContext(Dispatchers.IO) { persist(data, dirty, now) }
        } catch (t: Throwable) {
            return@withLock CommitResult.Failure("Kaydedilemedi: ${t.message ?: t.javaClass.simpleName}")
        }
        _data.value = data
        withContext(Dispatchers.IO) { runCatching { backups.dailyBackupIfNeeded(clock.today(), data.recordCount, now) } }
        val summary = summaryOverride ?: entries.firstOrNull()?.summary ?: "Kaydedildi"
        CommitResult.Success(groupId, summary)
    }

    /** Bir grubun tüm değişikliklerini tersine çevirir. */
    suspend fun undoGroup(groupId: String): CommitResult {
        val data = _data.value ?: return CommitResult.Failure("Veri yok")
        val group = data.history.entries.filter { it.groupId == groupId }
        if (group.isEmpty()) return CommitResult.Failure("Geri alınacak işlem bulunamadı")
        return revertEntries(group.reversed(), "Geri alındı")
    }

    /** Geçmişteki tek bir değişikliği öncesine döndürür. */
    suspend fun revertEntry(entryId: String): CommitResult {
        val data = _data.value ?: return CommitResult.Failure("Veri yok")
        val entry = data.history.entries.firstOrNull { it.id == entryId } ?: return CommitResult.Failure("Kayıt bulunamadı")
        return revertEntries(listOf(entry), "Önceki hâline döndürüldü")
    }

    fun hasLaterChanges(entry: ChangeLogEntry): Boolean {
        val data = _data.value ?: return false
        return data.history.entries.any { it.entityId == entry.entityId && it.timestamp > entry.timestamp && it.id != entry.id }
    }

    private suspend fun revertEntries(entries: List<ChangeLogEntry>, label: String): CommitResult {
        val now = clock.nowMillis()
        val data = _data.value ?: return CommitResult.Failure("Veri yok")
        val changes = mutableListOf<Change>()
        for (en in entries) {
            if (en.entityType == EntityType.SETTINGS) {
                val b = en.before ?: continue
                changes += Change.PutSettings(AppJson.decodeFromJsonElement(AppSettings.serializer(), b))
                continue
            }
            val before = en.before?.let { decode(en.entityType, it) }
            if (before != null) {
                changes += Change.Put(before)
            } else {
                val current = findEntity(data, en.entityType, en.entityId) ?: continue
                changes += Change.Put(current.withDeletedAt(now, now))
            }
        }
        if (changes.isEmpty()) return CommitResult.Failure("Geri alınacak değişiklik yok")
        return commit(changes, actionOverride = ChangeAction.UNDO, summaryOverride = label)
    }

    /** Çöp kutusundan kalıcı silme. */
    suspend fun purge(type: EntityType, id: String): CommitResult = mutex.withLock {
        val data0 = _data.value ?: return@withLock CommitResult.Failure("Veri yok")
        if (_status.value.readOnly) return@withLock CommitResult.Failure("Salt okunur mod")
        val now = clock.nowMillis()
        val dirty = Dirty()
        val existing = findEntity(data0, type, id)
        if (existing is ExpenseEntry && existing.recurringRuleId != null) {
            return@withLock CommitResult.Failure("Sabit gider örnekleri tekrar oluşmaması için kalıcı silinemez")
        }
        var data = removeEntity(data0, type, id, dirty)
        val entry = ChangeLogEntry(newId(), now, ChangeAction.PURGE, type, id, existing?.let { encode(it) }, null, "Kalıcı silindi — ${existing?.let { describe(data0, it) } ?: id}", newId())
        data = data.copy(history = data.history.copy(entries = data.history.entries + entry))
        dirty.history = true
        try {
            withContext(Dispatchers.IO) { persist(data, dirty, now) }
        } catch (t: Throwable) {
            return@withLock CommitResult.Failure("Silinemedi: ${t.message}")
        }
        _data.value = data
        CommitResult.Success(entry.groupId!!, entry.summary)
    }

    /** Demo verisini temizler (yalnızca demo- önekli kayıtlar). */
    suspend fun removeWhere(predicate: (Entity) -> Boolean): Int = mutex.withLock {
        val data0 = _data.value ?: return@withLock 0
        if (_status.value.readOnly) return@withLock 0
        val now = clock.nowMillis()
        val dirty = Dirty()
        var removed = 0
        val years = data0.years.mapValues { (y, yd) ->
            val n = yd.copy(
                incomes = yd.incomes.filterNot(predicate),
                expenses = yd.expenses.filterNot(predicate),
                transfers = yd.transfers.filterNot(predicate),
                counts = yd.counts.filterNot(predicate),
            )
            if (n != yd) {
                dirty.years += y
                removed += yd.recordCount - n.recordCount
            }
            n
        }
        val c = data0.core
        val nc = c.copy(
            suppliers = c.suppliers.filterNot(predicate),
            categories = c.categories.filterNot(predicate),
            rules = c.rules.filterNot(predicate),
            accounts = c.accounts.filterNot(predicate),
        )
        if (nc != c) dirty.core = true
        val data = data0.copy(core = nc, years = years)
        withContext(Dispatchers.IO) { persist(data, dirty, now) }
        _data.value = data
        removed
    }

    // ------------------------------------------------------------ Yedekler

    fun listBackups(): List<BackupEntry> = backups.list()

    suspend fun restoreBackup(name: String): CommitResult {
        val r = mutex.withLock {
            withContext(Dispatchers.IO) {
                runCatching { backups.restoreAll(name, _data.value?.recordCount ?: 0, clock.nowMillis()) }
            }
        }
        r.exceptionOrNull()?.let { return CommitResult.Failure(it.message ?: "Geri yüklenemedi") }
        reload()
        return CommitResult.Success(newId(), "Yedek geri yüklendi: $name")
    }

    suspend fun restoreProblemFile(problem: StorageProblem): CommitResult {
        val name = problem.suggestedBackup ?: return CommitResult.Failure("Uygun yedek bulunamadı")
        val r = mutex.withLock { withContext(Dispatchers.IO) { runCatching { backups.restoreFile(name, problem.fileKey) } } }
        r.exceptionOrNull()?.let { return CommitResult.Failure(it.message ?: "Geri yüklenemedi") }
        reload()
        return CommitResult.Success(newId(), "${problem.label} $name yedeğinden geri yüklendi")
    }

    suspend fun exportBundle(out: OutputStream) = withContext(Dispatchers.IO) {
        val data = _data.value ?: error("Veri yok")
        val bundle0 = BackupBundle(
            createdAt = clock.nowMillis(),
            core = data.core,
            years = data.years.mapKeys { it.key.toString() },
            sha256 = "",
        )
        val hash = sha256(AppJson.encodeToString(BackupBundle.serializer(), bundle0).toByteArray(Charsets.UTF_8))
        val text = AppJson.encodeToString(BackupBundle.serializer(), bundle0.copy(sha256 = hash))
        out.write(text.toByteArray(Charsets.UTF_8))
        out.flush()
    }

    suspend fun readBundle(input: InputStream): Result<BundlePreview> = withContext(Dispatchers.IO) {
        runCatching {
            val text = input.readBytes().toString(Charsets.UTF_8)
            val bundle = AppJson.decodeFromString(BackupBundle.serializer(), text)
            require(bundle.format == "finanskokpit-backup") { "Bu dosya bir Finans Kokpiti yedeği değil" }
            require(bundle.schemaVersion <= SCHEMA_VERSION) { "Yedek daha yeni bir uygulama sürümüyle alınmış" }
            val check = sha256(AppJson.encodeToString(BackupBundle.serializer(), bundle.copy(sha256 = "")).toByteArray(Charsets.UTF_8))
            require(check == bundle.sha256) { "Yedek dosyası bozuk (doğrulama tutmadı)" }
            bundle.years.keys.forEach { require(it.matches(Regex("\\d{4}"))) { "Geçersiz yıl: $it" } }
            BundlePreview(
                bundle,
                bundle.years.values.sumOf { y -> y.incomes.count { it.deletedAt == null } },
                bundle.years.values.sumOf { y -> y.expenses.count { it.deletedAt == null } },
                bundle.years.keys.map { it.toInt() }.sorted(),
            )
        }
    }

    suspend fun importBundle(bundle: BackupBundle): CommitResult {
        val r = mutex.withLock {
            withContext(Dispatchers.IO) {
                runCatching {
                    val now = clock.nowMillis()
                    backups.snapshot("pre-restore", _data.value?.recordCount ?: 0, now)
                    storage.yearsDir.listFiles()?.forEach { if (it.isFile) it.delete() }
                    storage.writeCore(bundle.core)
                    for ((k, y) in bundle.years) storage.writeYear(y.copy(year = k.toInt()))
                    storage.writeManifest(now)
                }
            }
        }
        r.exceptionOrNull()?.let { return CommitResult.Failure(it.message ?: "İçe aktarılamadı") }
        reload()
        return CommitResult.Success(newId(), "Yedek içe aktarıldı")
    }

    fun clearInfo() {
        _status.value = _status.value.copy(lastInfo = null)
    }

    // ------------------------------------------------------------ Yardımcılar

    fun supplierByNormalized(name: String): Supplier? {
        val n = TurkishNormalizer.normalize(name)
        return _data.value?.core?.suppliers?.firstOrNull { it.deletedAt == null && !it.isArchived && it.normalizedName == n }
    }
}

object DefaultData {
    const val ACC_KASA = "acc-kasa"
    const val ACC_BANKA = "acc-banka"

    fun seed(now: Long, today: LocalDate): CoreData {
        fun cat(id: String, name: String, fixed: Boolean, group: CostGroup, color: String, parent: String? = null) =
            Category(id, parent, name, fixed, group, color, createdAt = now, updatedAt = now)
        val categories = listOf(
            cat("cat-faturalar", "Faturalar", true, CostGroup.SABIT, "#6366F1"),
            cat("cat-fat-elektrik", "Elektrik", true, CostGroup.SABIT, "#6366F1", "cat-faturalar"),
            cat("cat-fat-su", "Su", true, CostGroup.SABIT, "#6366F1", "cat-faturalar"),
            cat("cat-fat-dogalgaz", "Doğalgaz", true, CostGroup.SABIT, "#6366F1", "cat-faturalar"),
            cat("cat-fat-internet", "İnternet", true, CostGroup.SABIT, "#6366F1", "cat-faturalar"),
            cat("cat-kira", "Kira", true, CostGroup.SABIT, "#8B5CF6"),
            cat("cat-sigorta", "Sigorta", true, CostGroup.SABIT, "#8B5CF6"),
            cat("cat-personel", "Personel", true, CostGroup.PERSONEL, "#F59E0B"),
            cat("cat-sut", "Süt Ürünleri", false, CostGroup.HAMMADDE, "#10B981"),
            cat("cat-cikolata", "Çikolata", false, CostGroup.HAMMADDE, "#10B981"),
            cat("cat-ambalaj", "Ambalaj", false, CostGroup.HAMMADDE, "#10B981"),
            cat("cat-sevkiyat", "Sevkiyat", false, CostGroup.DIGER, "#94A3B8"),
            cat("cat-vergi", "Vergi", false, CostGroup.VERGI, "#F43F5E"),
            cat("cat-vergi-kdv", "KDV", false, CostGroup.VERGI, "#F43F5E", "cat-vergi"),
            cat("cat-vergi-stopaj", "Stopaj", false, CostGroup.VERGI, "#F43F5E", "cat-vergi"),
            cat("cat-vergi-gecici", "Geçici Vergi", false, CostGroup.VERGI, "#F43F5E", "cat-vergi"),
            cat("cat-vergi-damga", "Damga Vergisi", false, CostGroup.VERGI, "#F43F5E", "cat-vergi"),
        )
        val suppliers = listOf(
            Supplier("sup-sutas", "Sütaş", TurkishNormalizer.normalize("Sütaş"), "cat-sut", createdAt = now, updatedAt = now),
        )
        val accounts = listOf(
            Account(ACC_KASA, "Kasa", AccountType.KASA, 0L, today, createdAt = now, updatedAt = now),
            Account(ACC_BANKA, "Banka", AccountType.BANKA, 0L, today, createdAt = now, updatedAt = now),
        )
        val settings = AppSettings(
            defaultIncomeAccounts = mapOf(
                IncomeChannel.NAKIT to ACC_KASA,
                IncomeChannel.VERGI_DISI_NAKIT to ACC_KASA,
                IncomeChannel.POS to ACC_BANKA,
                IncomeChannel.ONLINE to ACC_BANKA,
            ),
            defaultPaymentAccountId = ACC_KASA,
        )
        return CoreData(SCHEMA_VERSION, settings, categories, suppliers, accounts, emptyList())
    }
}

@Suppress("unused")
private val keepHistoryType = HistoryData::class
