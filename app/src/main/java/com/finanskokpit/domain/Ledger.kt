package com.finanskokpit.domain

import com.finanskokpit.core.money.MoneyMath
import com.finanskokpit.core.time.DateRules
import com.finanskokpit.data.model.Account
import com.finanskokpit.data.model.AppData
import com.finanskokpit.data.model.BalanceCount
import com.finanskokpit.data.model.Category
import com.finanskokpit.data.model.ExpenseEntry
import com.finanskokpit.data.model.IncomeEntry
import com.finanskokpit.data.model.RecurringRule
import com.finanskokpit.data.model.Supplier
import com.finanskokpit.data.model.Transfer
import com.finanskokpit.domain.cash.Settlement
import java.time.LocalDate

/** Belleğe yüklenmiş verinin, silinmiş kayıtlar ayıklanmış salt okunur görünümü. */
class Ledger(val data: AppData) {
    val settings get() = data.core.settings
    val holidays: Set<LocalDate> = DateRules.parseHolidays(data.core.settings.holidays)

    val incomes: List<IncomeEntry> = data.years.values.flatMap { it.incomes }.filter { it.deletedAt == null }
    val expenses: List<ExpenseEntry> = data.years.values.flatMap { it.expenses }.filter { it.deletedAt == null }
    val transfers: List<Transfer> = data.years.values.flatMap { it.transfers }.filter { it.deletedAt == null }
    val counts: List<BalanceCount> = data.years.values.flatMap { it.counts }.filter { it.deletedAt == null }

    val categories: List<Category> = data.core.categories.filter { it.deletedAt == null }
    val activeCategories: List<Category> = categories.filter { !it.isArchived }
    val categoryById: Map<String, Category> = data.core.categories.associateBy { it.id }
    val suppliers: List<Supplier> = data.core.suppliers.filter { it.deletedAt == null }
    val activeSuppliers: List<Supplier> = suppliers.filter { !it.isArchived }.sortedBy { it.normalizedName }
    val supplierById: Map<String, Supplier> = data.core.suppliers.associateBy { it.id }
    val accounts: List<Account> = data.core.accounts.filter { it.deletedAt == null }
    val activeAccounts: List<Account> = accounts.filter { !it.isArchived }
    val accountById: Map<String, Account> = data.core.accounts.associateBy { it.id }
    val rules: List<RecurringRule> = data.core.rules.filter { it.deletedAt == null }

    val settlementDates: Map<String, LocalDate> by lazy {
        incomes.associate { it.id to Settlement.date(it.channel, it.date, settings, holidays) }
    }

    fun settlementDate(income: IncomeEntry): LocalDate =
        settlementDates[income.id] ?: Settlement.date(income.channel, income.date, settings, holidays)

    /** Silinmişler dahil tüm kayıt kimlikleri (sabit gider tekrarını önlemek için). */
    val allExpenseIdsIncludingDeleted: Set<String> by lazy {
        data.years.values.flatMap { it.expenses }.map { it.id }.toSet()
    }

    fun categoryName(id: String?): String = id?.let { categoryById[it]?.name } ?: "—"
    fun supplierName(id: String?): String = id?.let { supplierById[it]?.name } ?: "—"
    fun accountName(id: String?): String = id?.let { accountById[it]?.name } ?: "—"

    fun mainCategories(): List<Category> = activeCategories.filter { it.parentId == null }.sortedBy { it.name }
    fun subCategories(parentId: String): List<Category> = activeCategories.filter { it.parentId == parentId }.sortedBy { it.name }

    fun incomesBetween(from: LocalDate, to: LocalDate) = incomes.filter { it.date in from..to }
    fun expensesBetween(from: LocalDate, to: LocalDate) = expenses.filter { it.date in from..to }

    fun categoryOf(expense: ExpenseEntry): Category? = categoryById[expense.categoryId]

    companion object {
        fun commission(income: IncomeEntry): Long = MoneyMath.commission(income.grossAmount, income.appliedCommissionBps)
        fun net(income: IncomeEntry): Long = income.grossAmount - commission(income)
    }
}
