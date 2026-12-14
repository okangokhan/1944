package com.finanskokpit.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.finanskokpit.AppContainer
import com.finanskokpit.FinansKokpitApplication
import com.finanskokpit.core.money.Fmt
import com.finanskokpit.core.text.TurkishNormalizer
import com.finanskokpit.data.local.BackupEntry
import com.finanskokpit.data.local.StorageProblem
import com.finanskokpit.data.model.Account
import com.finanskokpit.data.model.AccountType
import com.finanskokpit.data.model.AppData
import com.finanskokpit.data.model.AppSettings
import com.finanskokpit.data.model.BalanceCount
import com.finanskokpit.data.model.Category
import com.finanskokpit.data.model.ChangeAction
import com.finanskokpit.data.model.ChangeLogEntry
import com.finanskokpit.data.model.CostGroup
import com.finanskokpit.data.model.Entity
import com.finanskokpit.data.model.EntityType
import com.finanskokpit.data.model.ExpenseEntry
import com.finanskokpit.data.model.IncomeChannel
import com.finanskokpit.data.model.IncomeEntry
import com.finanskokpit.data.model.MeasureUnit
import com.finanskokpit.data.model.Payment
import com.finanskokpit.data.model.RecurringRule
import com.finanskokpit.data.model.Supplier
import com.finanskokpit.data.model.Transfer
import com.finanskokpit.data.model.withDeletedAt
import com.finanskokpit.data.repository.BundlePreview
import com.finanskokpit.data.repository.Change
import com.finanskokpit.data.repository.CommitResult
import com.finanskokpit.data.repository.RepoStatus
import com.finanskokpit.data.repository.newId
import com.finanskokpit.domain.DemoData
import com.finanskokpit.domain.Ledger
import com.finanskokpit.domain.export.CsvWriter
import com.finanskokpit.domain.export.ReportFilter
import com.finanskokpit.domain.export.Reports
import com.finanskokpit.domain.export.XlsxWriter
import com.finanskokpit.notification.ReminderScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth

enum class Screen(val route: String, val label: String) {
    COCKPIT("cockpit", "Kokpit"),
    DAILY("daily", "Ekle"),
    CALENDAR("calendar", "Ödemeler"),
    MORE("more", "Daha fazla"),
    CASH("cash", "Kasa & Banka"),
    ANALYSIS("analysis", "Analiz"),
    REPORTS("reports", "Raporlar"),
    SETTINGS("settings", "Ayarlar");

    /** Alt menüde hangi sekmenin seçili görüneceği. */
    val tab: Screen get() = if (this in SUB) MORE else this

    companion object {
        val TABS = listOf(COCKPIT, DAILY, CALENDAR, MORE)
        val SUB = setOf(CASH, ANALYSIS, REPORTS, SETTINGS)
    }
}

sealed interface UiEvent {
    data class Message(val text: String, val undoGroupId: String? = null) : UiEvent
    data class Error(val text: String) : UiEvent
}

/** Yeni gider formu verisi. */
data class ExpenseDraft(
    val date: LocalDate,
    val categoryId: String,
    val subCategoryId: String?,
    val supplierId: String?,
    val newSupplierName: String?,
    val amount: Long,
    val quantityMilli: Long?,
    val unit: MeasureUnit?,
    val mode: PayMode,
    val paidNow: Long,
    val accountId: String,
    val dueDate: LocalDate?,
    val note: String?,
)

enum class PayMode(val label: String) { PAID("Ödendi"), DUE("Vadeli"), PARTIAL("Kısmi Ödendi") }

class MainViewModel(private val c: AppContainer) : ViewModel() {
    private val repo = c.repository

    val data: StateFlow<AppData?> = repo.data
    val status: StateFlow<RepoStatus> = repo.status
    val ledger: StateFlow<Ledger?> = repo.data.map { d -> d?.let { Ledger(it) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val isReady: StateFlow<Boolean> = repo.data.map { it != null }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _today = MutableStateFlow(c.clock.today())
    val today: StateFlow<LocalDate> = _today.asStateFlow()
    val selectedMonth = MutableStateFlow(YearMonth.from(c.clock.today()))
    val selectedDay = MutableStateFlow(c.clock.today())
    private val _screen = MutableStateFlow(Screen.COCKPIT)
    val screen: StateFlow<Screen> = _screen.asStateFlow()

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    private val _backups = MutableStateFlow<List<BackupEntry>>(emptyList())
    val backups: StateFlow<List<BackupEntry>> = _backups.asStateFlow()

    init {
        viewModelScope.launch {
            repo.ensureLoaded()
            repo.status.value.lastInfo?.let { _events.emit(UiEvent.Message(it)); repo.clearInfo() }
            refreshBackups()
        }
    }

    fun navigate(s: Screen) {
        _screen.value = s
    }

    fun onResume() {
        val t = c.clock.today()
        val changed = t != _today.value
        _today.value = t
        if (changed) {
            selectedDay.value = t
            selectedMonth.value = YearMonth.from(t)
        }
        viewModelScope.launch {
            repo.ensureLoaded()
            repo.runDailyTasks()?.let { _events.emit(UiEvent.Message(it)) }
        }
    }

    private fun now() = c.clock.nowMillis()

    private fun emitError(msg: String) {
        _events.tryEmit(UiEvent.Error(msg))
    }

    private fun launchCommit(changes: List<Change>, message: String? = null, undoable: Boolean = true, after: (() -> Unit)? = null) {
        viewModelScope.launch {
            when (val r = repo.commit(changes)) {
                is CommitResult.Success -> {
                    _events.emit(UiEvent.Message(message ?: r.summary, if (undoable) r.groupId else null))
                    after?.invoke()
                }
                is CommitResult.Failure -> _events.emit(UiEvent.Error(r.message))
            }
        }
    }

    private fun handle(r: CommitResult, undoable: Boolean = false) {
        when (r) {
            is CommitResult.Success -> _events.tryEmit(UiEvent.Message(r.summary, if (undoable) r.groupId else null))
            is CommitResult.Failure -> _events.tryEmit(UiEvent.Error(r.message))
        }
    }

    // ---------------------------------------------------------------- Gelir

    fun addIncomes(date: LocalDate, items: List<Triple<IncomeChannel, Long, String>>, note: String?) {
        val l = ledger.value ?: return
        if (items.isEmpty()) return emitError("En az bir tutar girin")
        val n = now()
        val changes = items.mapIndexed { idx, (ch, amount, acc) ->
            Change.Put(
                IncomeEntry(
                    id = newId(), date = date, channel = ch, grossAmount = amount,
                    appliedCommissionBps = l.settings.commissionBpsFor(ch), accountId = acc,
                    note = note?.takeIf { it.isNotBlank() }, createdAt = n + idx, updatedAt = n + idx,
                ),
            )
        }
        val total = items.sumOf { it.second }
        launchCommit(changes, "${items.size} gelir kaydedildi — ${Fmt.money(total)}")
    }

    fun updateIncome(e: IncomeEntry) {
        if (e.grossAmount <= 0) return emitError("Tutar sıfırdan büyük olmalı")
        if (e.appliedCommissionBps !in 0..10_000) return emitError("Oran %0 ile %100 arasında olmalı")
        launchCommit(listOf(Change.Put(e.copy(updatedAt = now()))))
    }

    fun deleteEntity(e: Entity) {
        launchCommit(listOf(Change.Put(e.withDeletedAt(now(), now()))))
    }

    fun restoreEntity(e: Entity) {
        launchCommit(listOf(Change.Put(e.withDeletedAt(null, now()))))
    }

    // ---------------------------------------------------------------- Gider

    fun validateDraft(d: ExpenseDraft): String? {
        if (d.amount <= 0) return "Geçerli bir tutar girin"
        if ((d.quantityMilli == null) != (d.unit == null)) return "Miktar ve birim birlikte girilmeli"
        if (d.mode != PayMode.PAID && d.dueDate == null) return "Vade tarihi seçin"
        if (d.dueDate != null && d.dueDate < d.date) return "Vade tarihi işlem tarihinden önce olamaz"
        if (d.mode == PayMode.PARTIAL && (d.paidNow <= 0 || d.paidNow >= d.amount)) return "Peşin ödenen tutar 0'dan büyük, toplamdan küçük olmalı"
        if (d.newSupplierName != null && d.newSupplierName.isBlank()) return "Tedarikçi adı boş olamaz"
        return null
    }

    fun addExpense(d: ExpenseDraft, onSaved: () -> Unit) {
        validateDraft(d)?.let { return emitError(it) }
        val n = now()
        val changes = mutableListOf<Change>()
        var supplierId = d.supplierId
        if (supplierId == null && !d.newSupplierName.isNullOrBlank()) {
            val existing = repo.supplierByNormalized(d.newSupplierName)
            if (existing != null) {
                supplierId = existing.id
            } else {
                val s = Supplier(newId(), d.newSupplierName.trim(), TurkishNormalizer.normalize(d.newSupplierName), d.categoryId, createdAt = n, updatedAt = n)
                changes += Change.Put(s)
                supplierId = s.id
            }
        }
        val payments = when (d.mode) {
            PayMode.PAID -> listOf(Payment(newId(), d.date, d.amount, d.accountId, createdAt = n))
            PayMode.PARTIAL -> listOf(Payment(newId(), d.date, d.paidNow, d.accountId, createdAt = n))
            PayMode.DUE -> emptyList()
        }
        changes += Change.Put(
            ExpenseEntry(
                id = newId(), date = d.date, categoryId = d.categoryId, subCategoryId = d.subCategoryId,
                supplierId = supplierId, amount = d.amount, quantityMilli = d.quantityMilli, unit = d.unit,
                dueDate = if (d.mode == PayMode.PAID) null else d.dueDate, payments = payments,
                note = d.note?.takeIf { it.isNotBlank() }, createdAt = n, updatedAt = n,
            ),
        )
        launchCommit(changes, after = onSaved)
    }

    fun updateExpense(e: ExpenseEntry, newSupplierName: String?) {
        if (e.amount <= 0) return emitError("Geçerli bir tutar girin")
        if (e.amount < e.paidTotal) return emitError("Bu giderin ${Fmt.money(e.paidTotal)} tutarı ödendi; tutar bunun altına inemez")
        if ((e.quantityMilli == null) != (e.unit == null)) return emitError("Miktar ve birim birlikte girilmeli")
        if (e.remaining > 0 && e.dueDate == null) return emitError("Tamamı ödenmemiş gider için vade tarihi gerekli")
        if (e.dueDate != null && e.dueDate < e.date) return emitError("Vade tarihi işlem tarihinden önce olamaz")
        if (e.payments.any { it.date < e.date }) return emitError("Ödeme tarihleri işlem tarihinden önce olamaz")
        val n = now()
        val changes = mutableListOf<Change>()
        var entry = e.copy(updatedAt = n)
        if (!newSupplierName.isNullOrBlank()) {
            val existing = repo.supplierByNormalized(newSupplierName)
            val sid = existing?.id ?: newId().also {
                changes += Change.Put(Supplier(it, newSupplierName.trim(), TurkishNormalizer.normalize(newSupplierName), e.categoryId, createdAt = n, updatedAt = n))
            }
            entry = entry.copy(supplierId = sid)
        }
        changes += Change.Put(entry)
        launchCommit(changes)
    }

    fun addPayment(expense: ExpenseEntry, date: LocalDate, amount: Long, accountId: String, note: String?) {
        val fresh = ledger.value?.expenses?.firstOrNull { it.id == expense.id } ?: return emitError("Gider bulunamadı")
        if (amount <= 0) return emitError("Geçerli bir tutar girin")
        if (amount > fresh.remaining) return emitError("Kalan borç ${Fmt.money(fresh.remaining)}; daha fazla ödenemez")
        if (date < fresh.date) return emitError("Ödeme tarihi işlem tarihinden önce olamaz")
        val n = now()
        val updated = fresh.copy(
            payments = fresh.payments + Payment(newId(), date, amount, accountId, note?.takeIf { it.isNotBlank() }, n),
            updatedAt = n,
        )
        val msg = if (updated.remaining == 0L) "Ödendi: ${Fmt.money(amount)}" else "Kısmi ödeme: ${Fmt.money(amount)} · Kalan ${Fmt.money(updated.remaining)}"
        launchCommit(listOf(Change.Put(updated)), msg)
    }

    fun deletePayment(expense: ExpenseEntry, paymentId: String) {
        val fresh = ledger.value?.expenses?.firstOrNull { it.id == expense.id } ?: return
        val n = now()
        val updated = fresh.copy(payments = fresh.payments.filterNot { it.id == paymentId }, updatedAt = n)
        val withDue = if (updated.remaining > 0 && updated.dueDate == null) updated.copy(dueDate = if (today.value > updated.date) today.value else updated.date) else updated
        launchCommit(listOf(Change.Put(withDue)), "Ödeme silindi")
    }

    // ---------------------------------------------------------------- Tedarikçi / kategori / hesap / kural

    fun saveSupplier(s: Supplier?, name: String, defaultCategoryId: String?, note: String?) {
        val l = ledger.value ?: return
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return emitError("Tedarikçi adı boş olamaz")
        val norm = TurkishNormalizer.normalize(trimmed)
        val clash = l.suppliers.firstOrNull { !it.isArchived && it.normalizedName == norm && it.id != s?.id }
        if (clash != null) return emitError("'${clash.name}' zaten kayıtlı")
        val n = now()
        val entity = s?.copy(name = trimmed, normalizedName = norm, defaultCategoryId = defaultCategoryId, note = note, updatedAt = n)
            ?: Supplier(newId(), trimmed, norm, defaultCategoryId, note = note, createdAt = n, updatedAt = n)
        launchCommit(listOf(Change.Put(entity)))
    }

    fun setSupplierArchived(s: Supplier, archived: Boolean) {
        val l = ledger.value ?: return
        if (!archived && l.suppliers.any { !it.isArchived && it.normalizedName == s.normalizedName && it.id != s.id }) {
            return emitError("Aynı adlı aktif tedarikçi var; önce birleştirin")
        }
        launchCommit(listOf(Change.Put(s.copy(isArchived = archived, updatedAt = now()))))
    }

    fun mergeSuppliers(source: Supplier, target: Supplier) {
        val l = ledger.value ?: return
        if (source.id == target.id) return emitError("Aynı tedarikçi seçildi")
        val n = now()
        val changes = mutableListOf<Change>()
        l.data.years.values.flatMap { it.expenses }.filter { it.supplierId == source.id }.forEach {
            changes += Change.Put(it.copy(supplierId = target.id, updatedAt = n))
        }
        l.rules.filter { it.supplierId == source.id }.forEach { changes += Change.Put(it.copy(supplierId = target.id, updatedAt = n)) }
        changes += Change.Put(source.copy(isArchived = true, updatedAt = n))
        launchCommit(changes, "${source.name} → ${target.name} birleştirildi (${changes.size - 1} kayıt)")
    }

    fun saveCategory(cat: Category?, name: String, parentId: String?, fixed: Boolean, group: CostGroup) {
        val l = ledger.value ?: return
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return emitError("Kategori adı boş olamaz")
        val norm = TurkishNormalizer.normalize(trimmed)
        if (l.categories.any { !it.isArchived && it.parentId == parentId && it.id != cat?.id && TurkishNormalizer.normalize(it.name) == norm }) {
            return emitError("Bu adla kategori var")
        }
        if (cat != null && parentId == cat.id) return emitError("Kategori kendi alt kategorisi olamaz")
        val n = now()
        val color = cat?.colorHex ?: parentId?.let { l.categoryById[it]?.colorHex } ?: "#94A3B8"
        val e = cat?.copy(name = trimmed, parentId = parentId, isFixedCost = fixed, costGroup = group, updatedAt = n)
            ?: Category(newId(), parentId, trimmed, fixed, group, color, createdAt = n, updatedAt = n)
        launchCommit(listOf(Change.Put(e)))
    }

    fun setCategoryArchived(cat: Category, archived: Boolean) {
        launchCommit(listOf(Change.Put(cat.copy(isArchived = archived, updatedAt = now()))))
    }

    fun saveAccount(a: Account?, name: String, type: AccountType, opening: Long, openingDate: LocalDate) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return emitError("Hesap adı boş olamaz")
        val n = now()
        val e = a?.copy(name = trimmed, type = type, openingBalance = opening, openingDate = openingDate, updatedAt = n)
            ?: Account(newId(), trimmed, type, opening, openingDate, createdAt = n, updatedAt = n)
        launchCommit(listOf(Change.Put(e)))
    }

    fun setAccountArchived(a: Account, archived: Boolean) {
        val l = ledger.value ?: return
        if (archived && l.activeAccounts.size <= 1) return emitError("En az bir aktif hesap olmalı")
        launchCommit(listOf(Change.Put(a.copy(isArchived = archived, updatedAt = now()))))
    }

    fun saveRule(r: RecurringRule?, title: String, categoryId: String, subCategoryId: String?, supplierId: String?, amount: Long, day: Int, start: YearMonth, end: YearMonth?, active: Boolean) {
        if (title.isBlank()) return emitError("Başlık girin")
        if (amount <= 0) return emitError("Geçerli bir tutar girin")
        if (day !in 1..31) return emitError("Gün 1 ile 31 arasında olmalı")
        if (end != null && end < start) return emitError("Bitiş ayı başlangıçtan önce olamaz")
        val n = now()
        val current = YearMonth.from(today.value)
        val e = if (r == null) {
            RecurringRule(newId(), title.trim(), categoryId, subCategoryId, supplierId, amount, day, start, end, active, null, n, n)
        } else {
            var last = r.lastGeneratedMonth
            if (!r.isActive && active) {
                // Yeniden etkinleştirilince pasif kalınan aylar geriye dönük üretilmez
                val prev = current.minusMonths(1)
                if (last == null || last < prev) last = maxOf(prev, start.minusMonths(1))
            }
            r.copy(title = title.trim(), categoryId = categoryId, subCategoryId = subCategoryId, supplierId = supplierId, defaultAmount = amount, dayOfMonth = day,
                startMonth = start, endMonth = end, isActive = active, lastGeneratedMonth = last, updatedAt = n)
        }
        viewModelScope.launch {
            when (val res = repo.commit(listOf(Change.Put(e)))) {
                is CommitResult.Success -> {
                    _events.emit(UiEvent.Message(res.summary, res.groupId))
                    repo.runDailyTasks()?.let { _events.emit(UiEvent.Message(it)) }
                }
                is CommitResult.Failure -> _events.emit(UiEvent.Error(res.message))
            }
        }
    }

    fun addTransfer(date: LocalDate, from: String, to: String, amount: Long, note: String?) {
        if (from == to) return emitError("Aynı hesaba virman yapılamaz")
        if (amount <= 0) return emitError("Geçerli bir tutar girin")
        val n = now()
        launchCommit(listOf(Change.Put(Transfer(newId(), date, from, to, amount, note?.takeIf { it.isNotBlank() }, n, n))))
    }

    fun addCount(date: LocalDate, accountId: String, counted: Long, note: String?) {
        val n = now()
        launchCommit(listOf(Change.Put(BalanceCount(newId(), date, accountId, counted, note?.takeIf { it.isNotBlank() }, n, n))))
    }

    fun updateSettings(s: AppSettings, rescheduleReminder: Boolean = false) {
        if (s.posCommissionBps !in 0..10_000 || s.onlineCommissionBps !in 0..10_000) return emitError("Oran %0 ile %100 arasında olmalı")
        if (s.posSettlementDays !in 0..30 || s.onlineSettlementLagDays !in 0..30) return emitError("Gün sayısı 0–30 arasında olmalı")
        viewModelScope.launch {
            when (val r = repo.commit(listOf(Change.PutSettings(s)))) {
                is CommitResult.Success -> {
                    _events.emit(UiEvent.Message("Ayarlar kaydedildi", r.groupId))
                    if (rescheduleReminder) {
                        if (s.reminderEnabled) ReminderScheduler.schedule(c.appContext, s.reminderHour, replace = true)
                        else ReminderScheduler.cancel(c.appContext)
                    }
                }
                is CommitResult.Failure -> _events.emit(UiEvent.Error(r.message))
            }
        }
    }

    // ---------------------------------------------------------------- Geri al / geçmiş / çöp

    fun undo(groupId: String) = viewModelScope.launch { handle(repo.undoGroup(groupId)) }

    fun revertHistory(entry: ChangeLogEntry) = viewModelScope.launch { handle(repo.revertEntry(entry.id), undoable = true) }

    fun hasLaterChanges(entry: ChangeLogEntry) = repo.hasLaterChanges(entry)

    fun purge(type: EntityType, id: String) = viewModelScope.launch { handle(repo.purge(type, id)) }

    // ---------------------------------------------------------------- Yedekleme

    fun refreshBackups() {
        viewModelScope.launch { _backups.value = withContext(Dispatchers.IO) { repo.listBackups() } }
    }

    fun restoreBackup(name: String) = viewModelScope.launch {
        handle(repo.restoreBackup(name))
        refreshBackups()
    }

    fun restoreProblem(p: StorageProblem) = viewModelScope.launch { handle(repo.restoreProblemFile(p)) }

    fun exportBackup(uri: Uri) = viewModelScope.launch {
        val r = runCatching {
            withContext(Dispatchers.IO) {
                c.appContext.contentResolver.openOutputStream(uri, "wt")?.use { repo.exportBundle(it) } ?: error("Dosya açılamadı")
            }
        }
        r.fold({ _events.emit(UiEvent.Message("Yedek dışa aktarıldı")) }, { _events.emit(UiEvent.Error("Dışa aktarılamadı: ${it.message}")) })
    }

    private val _pendingImport = MutableStateFlow<BundlePreview?>(null)
    val pendingImport: StateFlow<BundlePreview?> = _pendingImport.asStateFlow()

    fun readImport(uri: Uri) = viewModelScope.launch {
        val r = withContext(Dispatchers.IO) {
            c.appContext.contentResolver.openInputStream(uri)?.use { repo.readBundle(it) } ?: Result.failure(IllegalStateException("Dosya açılamadı"))
        }
        r.fold({ _pendingImport.value = it }, { _events.emit(UiEvent.Error(it.message ?: "Yedek okunamadı")) })
    }

    fun confirmImport() = viewModelScope.launch {
        val p = _pendingImport.value ?: return@launch
        _pendingImport.value = null
        handle(repo.importBundle(p.bundle))
        refreshBackups()
    }

    fun cancelImport() {
        _pendingImport.value = null
    }

    // ---------------------------------------------------------------- Dışa aktarım

    fun exportXlsx(uri: Uri, f: ReportFilter) = viewModelScope.launch {
        val l = ledger.value ?: return@launch
        val t = today.value
        val r = runCatching {
            withContext(Dispatchers.IO) {
                val inc = Reports.filterIncomes(l, f)
                val exp = Reports.filterExpenses(l, f, t)
                val sheets = listOf(
                    Reports.summarySheet(inc, exp, f),
                    Reports.incomeSheet(l, inc),
                    Reports.expenseSheet(l, exp, t),
                    Reports.paymentSheet(l, exp),
                )
                c.appContext.contentResolver.openOutputStream(uri, "wt")?.use { XlsxWriter.write(it, sheets) } ?: error("Dosya açılamadı")
            }
        }
        r.fold({ _events.emit(UiEvent.Message("Excel dosyası oluşturuldu")) }, { _events.emit(UiEvent.Error("Excel oluşturulamadı: ${it.message}")) })
    }

    fun exportCsv(uri: Uri, f: ReportFilter) = viewModelScope.launch {
        val l = ledger.value ?: return@launch
        val t = today.value
        val r = runCatching {
            withContext(Dispatchers.IO) {
                val sheet = Reports.movementSheet(l, Reports.filterIncomes(l, f), Reports.filterExpenses(l, f, t), t)
                c.appContext.contentResolver.openOutputStream(uri, "wt")?.use { CsvWriter.write(it, sheet) } ?: error("Dosya açılamadı")
            }
        }
        r.fold({ _events.emit(UiEvent.Message("CSV dosyası oluşturuldu")) }, { _events.emit(UiEvent.Error("CSV oluşturulamadı: ${it.message}")) })
    }

    // ---------------------------------------------------------------- Demo

    fun loadDemo(silentIfPresent: Boolean = false) = viewModelScope.launch {
        repo.ensureLoaded()
        val l = ledger.value ?: Ledger(repo.data.value ?: return@launch)
        if (l.incomes.any { DemoData.isDemo(it.id) }) {
            if (!silentIfPresent) _events.emit(UiEvent.Error("Demo verisi zaten yüklü"))
            return@launch
        }
        val n = now()
        withContext(Dispatchers.IO) { runCatching { repo.backups.snapshot("pre-demo", l.data.recordCount, n) } }
        val (inc, exp, rest) = DemoData.generate(today.value, n, l.settings.posCommissionBps, l.settings.onlineCommissionBps)
        val changes = mutableListOf<Change>()
        rest.first.forEach { changes += Change.Put(it) }
        rest.second.forEach { changes += Change.Put(it) }
        inc.forEach { changes += Change.Put(it) }
        exp.forEach { changes += Change.Put(it) }
        when (val r = repo.commit(changes, recordHistory = false, summaryOverride = "Demo verisi yüklendi")) {
            is CommitResult.Success -> {
                repo.runDailyTasks()
                _events.emit(UiEvent.Message("Demo verisi yüklendi (${inc.size + exp.size} kayıt)"))
            }
            is CommitResult.Failure -> _events.emit(UiEvent.Error(r.message))
        }
    }

    fun clearDemo() = viewModelScope.launch {
        val removed = repo.removeWhere { e ->
            DemoData.isDemo(e.id) || (e is ExpenseEntry && e.recurringRuleId?.startsWith("demo-") == true)
        }
        _events.emit(UiEvent.Message("Demo verisi temizlendi ($removed kayıt)"))
    }

    @Suppress("unused")
    private val keep = ChangeAction.CREATE

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as FinansKokpitApplication
                MainViewModel(app.container)
            }
        }
    }
}
