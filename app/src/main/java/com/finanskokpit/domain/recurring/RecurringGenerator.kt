package com.finanskokpit.domain.recurring

import com.finanskokpit.core.time.DateRules
import com.finanskokpit.data.model.ExpenseEntry
import com.finanskokpit.data.model.RecurringRule
import java.time.LocalDate
import java.time.YearMonth

object RecurringGenerator {

    data class Result(
        val newExpenses: List<ExpenseEntry>,
        val updatedRules: List<RecurringRule>,
        val summary: List<String>,
    ) {
        val isEmpty: Boolean get() = newExpenses.isEmpty() && updatedRules.isEmpty()
    }

    fun instanceId(ruleId: String, ym: YearMonth): String = "rec-$ruleId-$ym"

    /**
     * Kaçan aylar dahil, bugüne kadar oluşturulmamış tüm ayları üretir.
     * @param existingIds silinmiş olanlar dahil tüm gider kimlikleri (silinen örnek tekrar üretilmez)
     */
    fun generate(rules: List<RecurringRule>, existingIds: Set<String>, today: LocalDate, now: Long): Result {
        val newExpenses = mutableListOf<ExpenseEntry>()
        val updatedRules = mutableListOf<RecurringRule>()
        val summary = mutableListOf<String>()
        val currentYm = YearMonth.from(today)
        for (rule in rules) {
            if (rule.deletedAt != null || !rule.isActive) continue
            val first = rule.lastGeneratedMonth?.plusMonths(1) ?: rule.startMonth
            val endLimit = rule.endMonth
            val last = if (endLimit != null && endLimit < currentYm) endLimit else currentYm
            if (first > last) continue
            var ym = first
            while (ym <= last) {
                val id = instanceId(rule.id, ym)
                if (id !in existingIds) {
                    val date = DateRules.clampDay(ym, rule.dayOfMonth)
                    newExpenses += ExpenseEntry(
                        id = id,
                        date = date,
                        categoryId = rule.categoryId,
                        subCategoryId = rule.subCategoryId,
                        supplierId = rule.supplierId,
                        amount = rule.defaultAmount,
                        dueDate = date,
                        recurringRuleId = rule.id,
                        note = rule.title,
                        createdAt = now,
                        updatedAt = now,
                    )
                    summary += "${rule.title} (${ym.monthValue}/${ym.year})"
                }
                ym = ym.plusMonths(1)
            }
            updatedRules += rule.copy(lastGeneratedMonth = last, updatedAt = now)
        }
        return Result(newExpenses, updatedRules, summary)
    }
}
