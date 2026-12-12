package com.finanskokpit.domain.calculator

import com.finanskokpit.core.money.MoneyMath
import com.finanskokpit.data.model.CostGroup
import com.finanskokpit.data.model.ExpenseEntry
import com.finanskokpit.data.model.IncomeChannel
import com.finanskokpit.data.model.IncomeEntry
import com.finanskokpit.data.model.MeasureUnit
import com.finanskokpit.domain.Ledger
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

data class PeriodTotals(val gross: Long, val commission: Long, val expenses: Long) {
    val net: Long get() = gross - commission
    val profit: Long get() = net - expenses
}

fun periodTotals(ledger: Ledger, from: LocalDate, to: LocalDate): PeriodTotals {
    val inc = ledger.incomesBetween(from, to)
    val exp = ledger.expensesBetween(from, to)
    return PeriodTotals(
        gross = MoneyMath.sum(inc.map { it.grossAmount }),
        commission = MoneyMath.sum(inc.map { Ledger.commission(it) }),
        expenses = MoneyMath.sum(exp.map { it.amount }),
    )
}

data class MonthSummary(
    val month: YearMonth,
    val gross: Long,
    val commission: Long,
    val net: Long,
    val expenseTotal: Long,
    val expensePaid: Long,
    val expenseRemaining: Long,
    val netProfit: Long,
    val grossByChannel: Map<IncomeChannel, Long>,
    val commissionByChannel: Map<IncomeChannel, Long>,
    val elapsedDays: Int,
    val dailyAvgGross: Long?,
    val dailyAvgProfit: Long?,
    val compareDays: Int,
    val grossChangeBps: Long?,
    val expenseChangeBps: Long?,
    val profitChangeBps: Long?,
    val previousGross: Long,
    val previousProfit: Long,
)

object Analytics {

    fun elapsedDays(ym: YearMonth, today: LocalDate): Int {
        val cur = YearMonth.from(today)
        return when {
            ym == cur -> today.dayOfMonth
            ym < cur -> ym.lengthOfMonth()
            else -> 0
        }
    }

    fun monthSummary(ledger: Ledger, ym: YearMonth, today: LocalDate): MonthSummary {
        val from = ym.atDay(1)
        val to = ym.atEndOfMonth()
        val inc = ledger.incomesBetween(from, to)
        val exp = ledger.expensesBetween(from, to)
        val grossBy = IncomeChannel.entries.associateWith { ch -> MoneyMath.sum(inc.filter { it.channel == ch }.map { it.grossAmount }) }
        val comBy = IncomeChannel.entries.associateWith { ch -> MoneyMath.sum(inc.filter { it.channel == ch }.map { Ledger.commission(it) }) }
        val gross = MoneyMath.sum(grossBy.values)
        val commission = MoneyMath.sum(comBy.values)
        val net = gross - commission
        val expTotal = MoneyMath.sum(exp.map { it.amount })
        val paid = MoneyMath.sum(exp.map { minOf(it.paidTotal, it.amount) })
        val profit = net - expTotal
        val elapsed = elapsedDays(ym, today)

        var gChange: Long? = null
        var eChange: Long? = null
        var pChange: Long? = null
        var prevGross = 0L
        var prevProfit = 0L
        if (elapsed > 0) {
            val cur = periodTotals(ledger, from, ym.atDay(elapsed))
            val prevYm = ym.minusMonths(1)
            val prevN = minOf(elapsed, prevYm.lengthOfMonth())
            val prev = periodTotals(ledger, prevYm.atDay(1), prevYm.atDay(prevN))
            prevGross = prev.gross
            prevProfit = prev.profit
            gChange = MoneyMath.changeBps(cur.gross, prev.gross)
            eChange = MoneyMath.changeBps(cur.expenses, prev.expenses)
            pChange = MoneyMath.changeBps(cur.profit, prev.profit)
        }
        return MonthSummary(
            month = ym, gross = gross, commission = commission, net = net,
            expenseTotal = expTotal, expensePaid = paid, expenseRemaining = expTotal - paid,
            netProfit = profit, grossByChannel = grossBy, commissionByChannel = comBy,
            elapsedDays = elapsed,
            dailyAvgGross = if (elapsed > 0) MoneyMath.mulDivHalfUp(gross, 1, elapsed.toLong()) else null,
            dailyAvgProfit = if (elapsed > 0) MoneyMath.mulDivHalfUp(profit, 1, elapsed.toLong()) else null,
            compareDays = elapsed,
            grossChangeBps = gChange, expenseChangeBps = eChange, profitChangeBps = pChange,
            previousGross = prevGross, previousProfit = prevProfit,
        )
    }
}

// ---------------- Başabaş ----------------

enum class BreakEvenState { NO_FIXED, NEGATIVE, BELOW, PASSED }

data class BreakEven(
    val fixed: Long,
    val variable: Long,
    val netIncome: Long,
    val contribution: Long,
    val ratioBps: Long?,
    val state: BreakEvenState,
    val remainingContribution: Long,
)

object BreakEvenCalculator {
    /** Başabaş = (Net Gelir − Değişken Giderler) / Sabit Giderler */
    fun calculate(netIncome: Long, expenses: List<ExpenseEntry>, isFixed: (ExpenseEntry) -> Boolean): BreakEven {
        val fixed = MoneyMath.sum(expenses.filter(isFixed).map { it.amount })
        val variable = MoneyMath.sum(expenses.filterNot(isFixed).map { it.amount })
        val contribution = netIncome - variable
        val state = when {
            fixed == 0L -> BreakEvenState.NO_FIXED
            contribution <= 0L -> BreakEvenState.NEGATIVE
            contribution >= fixed -> BreakEvenState.PASSED
            else -> BreakEvenState.BELOW
        }
        return BreakEven(
            fixed, variable, netIncome, contribution,
            MoneyMath.ratioBps(contribution, fixed), state,
            maxOf(0L, fixed - contribution),
        )
    }

    fun forMonth(ledger: Ledger, ym: YearMonth, netIncome: Long): BreakEven {
        val exp = ledger.expensesBetween(ym.atDay(1), ym.atEndOfMonth())
        return calculate(netIncome, exp) { ledger.categoryOf(it)?.isFixedCost == true }
    }
}

// ---------------- Birim fiyat ----------------

data class UnitPriceInfo(
    val unitPrice: Long,
    val baseUnit: MeasureUnit,
    val previousUnitPrice: Long?,
    val previousDate: LocalDate?,
    val changeBps: Long?,
)

object UnitPricing {
    fun baseUnit(u: MeasureUnit): MeasureUnit = when (u) {
        MeasureUnit.GR -> MeasureUnit.KG
        MeasureUnit.ML -> MeasureUnit.LT
        else -> u
    }

    private fun factor(u: MeasureUnit): Long = if (u == MeasureUnit.GR || u == MeasureUnit.ML) 1000L else 1L

    /** Temel birim başına kuruş. */
    fun unitPrice(amount: Long, quantityMilli: Long, unit: MeasureUnit): Long =
        MoneyMath.mulDivHalfUp(amount, 1000L * factor(unit), quantityMilli)

    fun info(
        ledger: Ledger,
        selfId: String?,
        date: LocalDate,
        createdAt: Long,
        supplierId: String?,
        categoryId: String,
        subCategoryId: String?,
        amount: Long,
        quantityMilli: Long?,
        unit: MeasureUnit?,
    ): UnitPriceInfo? {
        if (quantityMilli == null || quantityMilli <= 0 || unit == null || amount <= 0) return null
        val base = baseUnit(unit)
        val price = unitPrice(amount, quantityMilli, unit)
        val previous = ledger.expenses.asSequence()
            .filter { it.id != selfId && it.quantityMilli != null && it.unit != null && it.quantityMilli > 0 }
            .filter { it.supplierId == supplierId && it.categoryId == categoryId && it.subCategoryId == subCategoryId }
            .filter { baseUnit(it.unit!!) == base }
            .filter { it.date < date || (it.date == date && it.createdAt < createdAt) }
            .maxWithOrNull(compareBy<ExpenseEntry>({ it.date }, { it.createdAt }))
        val prevPrice = previous?.let { unitPrice(it.amount, it.quantityMilli!!, it.unit!!) }
        return UnitPriceInfo(price, base, prevPrice, previous?.date, prevPrice?.let { MoneyMath.changeBps(price, it) })
    }

    fun infoFor(ledger: Ledger, e: ExpenseEntry): UnitPriceInfo? =
        info(ledger, e.id, e.date, e.createdAt, e.supplierId, e.categoryId, e.subCategoryId, e.amount, e.quantityMilli, e.unit)
}

// ---------------- Kanal, haftagünü, maliyet, yıllık ----------------

data class ChannelShare(val channel: IncomeChannel, val gross: Long, val net: Long, val grossShareBps: Long, val netShareBps: Long)

data class WeekdayStat(val day: DayOfWeek, val avgGross: Long, val avgProfit: Long, val occurrences: Int)

data class CostRatio(val raw: Long, val personnel: Long, val commission: Long, val gross: Long) {
    val rawBps: Long? get() = MoneyMath.ratioBps(raw, gross)
    val personnelBps: Long? get() = MoneyMath.ratioBps(personnel, gross)
    val commissionBps: Long? get() = MoneyMath.ratioBps(commission, gross)
    val totalBps: Long? get() = MoneyMath.ratioBps(raw + personnel + commission, gross)
}

data class MonthPoint(val month: YearMonth, val gross: Long, val expenses: Long, val commission: Long, val profit: Long)

data class WhatIfResult(val baselineProfit: Long, val simulatedProfit: Long, val projectedGross: Long)

object Insights {
    fun channelShares(s: MonthSummary): List<ChannelShare> {
        val totalNet = s.gross - s.commission
        return IncomeChannel.entries.map { ch ->
            val g = s.grossByChannel[ch] ?: 0L
            val n = g - (s.commissionByChannel[ch] ?: 0L)
            ChannelShare(ch, g, n, MoneyMath.ratioBps(g, s.gross) ?: 0L, MoneyMath.ratioBps(n, totalNet) ?: 0L)
        }
    }

    fun weekdays(ledger: Ledger, ym: YearMonth, today: LocalDate): List<WeekdayStat> {
        val from = ym.atDay(1)
        val elapsed = Analytics.elapsedDays(ym, today)
        if (elapsed == 0) return DayOfWeek.values().toList().map { WeekdayStat(it, 0, 0, 0) }
        val to = ym.atDay(elapsed)
        val inc = ledger.incomesBetween(from, to).groupBy { it.date }
        val exp = ledger.expensesBetween(from, to).groupBy { it.date }
        val gross = HashMap<DayOfWeek, Long>()
        val profit = HashMap<DayOfWeek, Long>()
        val occ = HashMap<DayOfWeek, Int>()
        var d = from
        while (d <= to) {
            val dow = d.dayOfWeek
            val dayInc: List<IncomeEntry> = inc[d] ?: emptyList()
            val g = dayInc.sumOf { it.grossAmount }
            val n = dayInc.sumOf { Ledger.net(it) }
            val e = (exp[d] ?: emptyList()).sumOf { it.amount }
            gross[dow] = (gross[dow] ?: 0L) + g
            profit[dow] = (profit[dow] ?: 0L) + n - e
            occ[dow] = (occ[dow] ?: 0) + 1
            d = d.plusDays(1)
        }
        return DayOfWeek.values().toList().map { dow ->
            val o = occ[dow] ?: 0
            WeekdayStat(
                dow,
                if (o == 0) 0 else MoneyMath.mulDivHalfUp(gross[dow] ?: 0L, 1, o.toLong()),
                if (o == 0) 0 else MoneyMath.mulDivHalfUp(profit[dow] ?: 0L, 1, o.toLong()),
                o,
            )
        }
    }

    fun costRatio(ledger: Ledger, ym: YearMonth, s: MonthSummary): CostRatio {
        val exp = ledger.expensesBetween(ym.atDay(1), ym.atEndOfMonth())
        val raw = exp.filter { ledger.categoryOf(it)?.costGroup == CostGroup.HAMMADDE }.sumOf { it.amount }
        val per = exp.filter { ledger.categoryOf(it)?.costGroup == CostGroup.PERSONEL }.sumOf { it.amount }
        return CostRatio(raw, per, s.commission, s.gross)
    }

    fun year(ledger: Ledger, year: Int): List<MonthPoint> = (1..12).map { m ->
        val ym = YearMonth.of(year, m)
        val t = periodTotals(ledger, ym.atDay(1), ym.atEndOfMonth())
        MonthPoint(ym, t.gross, t.expenses, t.commission, t.profit)
    }

    /**
     * Ay sonu net kâr tahmini. Gerçekleşen değerler kalan günlere ölçeklenir; sabit giderler ölçeklenmez.
     * dailyDelta brüt ciroya kanal paylarına göre dağıtılır.
     */
    fun whatIf(ledger: Ledger, ym: YearMonth, today: LocalDate, s: MonthSummary, dailyDelta: Long, onlineBps: Int): WhatIfResult {
        val len = ym.lengthOfMonth().toLong()
        val elapsed = s.elapsedDays.toLong().let { if (it == 0L) len else it }
        val exp = ledger.expensesBetween(ym.atDay(1), ym.atEndOfMonth())
        val fixed = exp.filter { ledger.categoryOf(it)?.isFixedCost == true }.sumOf { it.amount }
        val variable = exp.filter { ledger.categoryOf(it)?.isFixedCost != true }.sumOf { it.amount }
        val projVariable = MoneyMath.mulDivHalfUp(variable, len, elapsed)
        val projGross = IncomeChannel.entries.associateWith { MoneyMath.mulDivHalfUp(s.grossByChannel[it] ?: 0L, len, elapsed) }
        val totalProj = MoneyMath.sum(projGross.values)
        val settings = ledger.settings

        fun profit(delta: Long, online: Int): Long {
            val totalDelta = Math.multiplyExact(delta, len)
            var gross = 0L
            var commission = 0L
            for (ch in IncomeChannel.entries) {
                val base = projGross[ch] ?: 0L
                val share = if (totalProj == 0L) (if (ch == IncomeChannel.NAKIT) totalDelta else 0L)
                else MoneyMath.mulDivHalfUp(totalDelta, base, totalProj)
                val g = maxOf(0L, base + share)
                val bps = when (ch) {
                    IncomeChannel.POS -> settings.posCommissionBps
                    IncomeChannel.ONLINE -> online
                    else -> 0
                }
                gross += g
                commission += MoneyMath.commission(g, bps)
            }
            return gross - commission - fixed - projVariable
        }
        return WhatIfResult(
            baselineProfit = profit(0, settings.onlineCommissionBps),
            simulatedProfit = profit(dailyDelta, onlineBps),
            projectedGross = totalProj,
        )
    }
}
