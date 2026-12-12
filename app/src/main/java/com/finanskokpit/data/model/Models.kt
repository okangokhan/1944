package com.finanskokpit.data.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonElement
import java.time.LocalDate
import java.time.YearMonth

const val SCHEMA_VERSION = 1

object LocalDateSerializer : KSerializer<LocalDate> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("LocalDate", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: LocalDate) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): LocalDate = LocalDate.parse(decoder.decodeString())
}

object YearMonthSerializer : KSerializer<YearMonth> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("YearMonth", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: YearMonth) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): YearMonth = YearMonth.parse(decoder.decodeString())
}

typealias SDate = @Serializable(with = LocalDateSerializer::class) LocalDate
typealias SYearMonth = @Serializable(with = YearMonthSerializer::class) YearMonth

@Serializable
enum class IncomeChannel(val label: String) {
    NAKIT("Nakit"),
    VERGI_DISI_NAKIT("Vergi Dışı Nakit"),
    POS("POS"),
    ONLINE("Online");

    val hasCommission: Boolean get() = this == POS || this == ONLINE
}

@Serializable
enum class MeasureUnit(val label: String) {
    KG("kg"), GR("gr"), LT("lt"), ML("ml"), ADET("adet"), KOLI("koli"), PAKET("paket")
}

@Serializable
enum class CostGroup(val label: String) {
    HAMMADDE("Hammadde"), PERSONEL("Personel"), SABIT("Sabit"), VERGI("Vergi"), DIGER("Diğer")
}

@Serializable
enum class AccountType(val label: String) { KASA("Kasa"), BANKA("Banka") }

enum class PaymentStatus(val label: String) { ODENDI("Ödendi"), KISMI("Kısmi"), VADELI("Vadeli") }

@Serializable
enum class ChangeAction(val label: String) {
    CREATE("Eklendi"), UPDATE("Güncellendi"), DELETE("Silindi"), RESTORE("Geri yüklendi"),
    MERGE("Birleştirildi"), IMPORT("İçe aktarıldı"), RECURRING_GENERATED("Otomatik oluşturuldu"),
    UNDO("Geri alındı"), PURGE("Kalıcı silindi")
}

@Serializable
enum class EntityType(val label: String) {
    INCOME("Gelir"), EXPENSE("Gider"), SUPPLIER("Tedarikçi"), CATEGORY("Kategori"),
    RULE("Sabit Gider Kuralı"), ACCOUNT("Hesap"), TRANSFER("Virman"), COUNT("Sayım"), SETTINGS("Ayarlar")
}

interface Entity {
    val id: String
    val createdAt: Long
    val deletedAt: Long?
}

@Serializable
data class IncomeEntry(
    override val id: String,
    val date: SDate,
    val channel: IncomeChannel,
    val grossAmount: Long,
    val appliedCommissionBps: Int,
    val accountId: String,
    val note: String? = null,
    override val createdAt: Long,
    val updatedAt: Long,
    override val deletedAt: Long? = null,
) : Entity

@Serializable
data class Payment(
    val id: String,
    val date: SDate,
    val amount: Long,
    val accountId: String,
    val note: String? = null,
    val createdAt: Long,
)

@Serializable
data class ExpenseEntry(
    override val id: String,
    val date: SDate,
    val categoryId: String,
    val subCategoryId: String? = null,
    val supplierId: String? = null,
    val amount: Long,
    val quantityMilli: Long? = null,
    val unit: MeasureUnit? = null,
    val dueDate: SDate? = null,
    val payments: List<Payment> = emptyList(),
    val recurringRuleId: String? = null,
    val note: String? = null,
    override val createdAt: Long,
    val updatedAt: Long,
    override val deletedAt: Long? = null,
) : Entity {
    val paidTotal: Long get() {
        var t = 0L
        for (p in payments) t = Math.addExact(t, p.amount)
        return t
    }
    val remaining: Long get() = amount - paidTotal
    val status: PaymentStatus get() = when {
        remaining <= 0L -> PaymentStatus.ODENDI
        paidTotal > 0L -> PaymentStatus.KISMI
        else -> PaymentStatus.VADELI
    }
    fun isOverdue(today: LocalDate): Boolean = remaining > 0 && (dueDate ?: date) < today
    val lastPaidDate: LocalDate? get() = payments.maxByOrNull { it.date.toEpochDay() }?.date
}

@Serializable
data class Supplier(
    override val id: String,
    val name: String,
    val normalizedName: String,
    val defaultCategoryId: String? = null,
    val isArchived: Boolean = false,
    val note: String? = null,
    override val createdAt: Long,
    val updatedAt: Long,
    override val deletedAt: Long? = null,
) : Entity

@Serializable
data class Category(
    override val id: String,
    val parentId: String? = null,
    val name: String,
    val isFixedCost: Boolean,
    val costGroup: CostGroup,
    val colorHex: String,
    val isSystem: Boolean = false,
    val isArchived: Boolean = false,
    override val createdAt: Long,
    val updatedAt: Long,
    override val deletedAt: Long? = null,
) : Entity

@Serializable
data class Account(
    override val id: String,
    val name: String,
    val type: AccountType,
    val openingBalance: Long,
    val openingDate: SDate,
    val isArchived: Boolean = false,
    override val createdAt: Long,
    val updatedAt: Long,
    override val deletedAt: Long? = null,
) : Entity

@Serializable
data class Transfer(
    override val id: String,
    val date: SDate,
    val fromAccountId: String,
    val toAccountId: String,
    val amount: Long,
    val note: String? = null,
    override val createdAt: Long,
    val updatedAt: Long,
    override val deletedAt: Long? = null,
) : Entity

@Serializable
data class BalanceCount(
    override val id: String,
    val date: SDate,
    val accountId: String,
    val countedAmount: Long,
    val note: String? = null,
    override val createdAt: Long,
    val updatedAt: Long,
    override val deletedAt: Long? = null,
) : Entity

@Serializable
data class RecurringRule(
    override val id: String,
    val title: String,
    val categoryId: String,
    val subCategoryId: String? = null,
    val supplierId: String? = null,
    val defaultAmount: Long,
    val dayOfMonth: Int,
    val startMonth: SYearMonth,
    val endMonth: SYearMonth? = null,
    val isActive: Boolean = true,
    val lastGeneratedMonth: SYearMonth? = null,
    override val createdAt: Long,
    val updatedAt: Long,
    override val deletedAt: Long? = null,
) : Entity

@Serializable
data class AppSettings(
    val posCommissionBps: Int = 250,
    val onlineCommissionBps: Int = 3000,
    val posSettlementDays: Int = 1,
    val posBusinessDaysOnly: Boolean = true,
    val onlineSettlementLagDays: Int = 0,
    val holidays: List<String> = emptyList(),
    val minCashBuffer: Long = 0L,
    val reminderEnabled: Boolean = true,
    val reminderHour: Int = 9,
    val reminderDaysBefore: Int = 1,
    val defaultIncomeAccounts: Map<IncomeChannel, String> = emptyMap(),
    val defaultPaymentAccountId: String? = null,
) {
    fun commissionBpsFor(channel: IncomeChannel): Int = when (channel) {
        IncomeChannel.POS -> posCommissionBps
        IncomeChannel.ONLINE -> onlineCommissionBps
        else -> 0
    }
}

@Serializable
data class CoreData(
    val schemaVersion: Int = SCHEMA_VERSION,
    val settings: AppSettings = AppSettings(),
    val categories: List<Category> = emptyList(),
    val suppliers: List<Supplier> = emptyList(),
    val accounts: List<Account> = emptyList(),
    val rules: List<RecurringRule> = emptyList(),
)

@Serializable
data class YearData(
    val schemaVersion: Int = SCHEMA_VERSION,
    val year: Int,
    val incomes: List<IncomeEntry> = emptyList(),
    val expenses: List<ExpenseEntry> = emptyList(),
    val transfers: List<Transfer> = emptyList(),
    val counts: List<BalanceCount> = emptyList(),
) {
    val recordCount: Int get() = incomes.size + expenses.size + transfers.size + counts.size
}

@Serializable
data class ChangeLogEntry(
    val id: String,
    val timestamp: Long,
    val action: ChangeAction,
    val entityType: EntityType,
    val entityId: String,
    val before: JsonElement? = null,
    val after: JsonElement? = null,
    val summary: String,
    val groupId: String? = null,
)

@Serializable
data class HistoryData(
    val schemaVersion: Int = SCHEMA_VERSION,
    val entries: List<ChangeLogEntry> = emptyList(),
)

@Serializable
data class Manifest(
    val schemaVersion: Int = SCHEMA_VERSION,
    val files: Map<String, String> = emptyMap(),
    val lastWrite: Long = 0L,
)

@Serializable
data class BackupInfo(
    val recordCount: Int,
    val createdAt: Long,
)

@Serializable
data class BackupBundle(
    val format: String = "finanskokpit-backup",
    val schemaVersion: Int = SCHEMA_VERSION,
    val createdAt: Long,
    val core: CoreData,
    val years: Map<String, YearData>,
    val sha256: String = "",
)

data class AppData(
    val core: CoreData,
    val years: Map<Int, YearData>,
    val history: HistoryData,
) {
    val recordCount: Int get() = years.values.sumOf { it.recordCount }
}

fun Entity.entityType(): EntityType = when (this) {
    is IncomeEntry -> EntityType.INCOME
    is ExpenseEntry -> EntityType.EXPENSE
    is Supplier -> EntityType.SUPPLIER
    is Category -> EntityType.CATEGORY
    is RecurringRule -> EntityType.RULE
    is Account -> EntityType.ACCOUNT
    is Transfer -> EntityType.TRANSFER
    is BalanceCount -> EntityType.COUNT
    else -> error("Bilinmeyen kayıt türü")
}

/** Soft delete / restore için deletedAt'i değiştirilmiş kopya. */
fun Entity.withDeletedAt(value: Long?, now: Long): Entity = when (this) {
    is IncomeEntry -> copy(deletedAt = value, updatedAt = now)
    is ExpenseEntry -> copy(deletedAt = value, updatedAt = now)
    is Supplier -> copy(deletedAt = value, updatedAt = now)
    is Category -> copy(deletedAt = value, updatedAt = now)
    is RecurringRule -> copy(deletedAt = value, updatedAt = now)
    is Account -> copy(deletedAt = value, updatedAt = now)
    is Transfer -> copy(deletedAt = value, updatedAt = now)
    is BalanceCount -> copy(deletedAt = value, updatedAt = now)
    else -> error("Bilinmeyen kayıt türü")
}
