package com.finanskokpit.domain.cash

import com.finanskokpit.core.money.MoneyMath
import com.finanskokpit.core.time.DateRules
import com.finanskokpit.data.model.Account
import com.finanskokpit.data.model.AppSettings
import com.finanskokpit.data.model.BalanceCount
import com.finanskokpit.data.model.IncomeChannel
import com.finanskokpit.domain.Ledger
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters

object Settlement {
    /** Gelirin hesaba geçeceği gün. */
    fun date(channel: IncomeChannel, date: LocalDate, s: AppSettings, holidays: Set<LocalDate>): LocalDate = when (channel) {
        IncomeChannel.NAKIT, IncomeChannel.VERGI_DISI_NAKIT -> date
        IncomeChannel.POS ->
            if (s.posBusinessDaysOnly) DateRules.addBusinessDays(date, s.posSettlementDays.coerceAtLeast(0), holidays)
            else date.plusDays(s.posSettlementDays.coerceAtLeast(0).toLong())
        IncomeChannel.ONLINE -> onlinePayDay(date.plusDays(s.onlineSettlementLagDays.coerceAtLeast(0).toLong()), holidays)
    }

    /** Pzt–Çar vadesi dolan -> aynı haftanın Perşembesi; Per–Paz -> sonraki Pazartesi. Tatilse sonraki iş günü. */
    fun onlinePayDay(due: LocalDate, holidays: Set<LocalDate>): LocalDate {
        val pay = when (due.dayOfWeek) {
            DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY -> due.with(TemporalAdjusters.nextOrSame(DayOfWeek.THURSDAY))
            else -> due.with(TemporalAdjusters.next(DayOfWeek.MONDAY))
        }
        return DateRules.nextBusinessDayOnOrAfter(pay, holidays)
    }
}

data class CountAdjustment(val count: BalanceCount, val computedBefore: Long, val difference: Long)

data class Movement(val date: LocalDate, val amount: Long, val label: String, val accountId: String)

class BalanceCalculator(private val ledger: Ledger) {

    fun movements(accountId: String): List<Movement> {
        val list = mutableListOf<Movement>()
        for (i in ledger.incomes) if (i.accountId == accountId) {
            list += Movement(ledger.settlementDate(i), Ledger.net(i), "${i.channel.label} geliri (${com.finanskokpit.core.time.TrDate.short(i.date)})", accountId)
        }
        for (e in ledger.expenses) for (p in e.payments) if (p.accountId == accountId) {
            val who = e.supplierId?.let { ledger.supplierName(it) } ?: ledger.categoryName(e.categoryId)
            list += Movement(p.date, -p.amount, "Ödeme: $who", accountId)
        }
        for (t in ledger.transfers) {
            if (t.fromAccountId == accountId) list += Movement(t.date, -t.amount, "Virman → ${ledger.accountName(t.toAccountId)}", accountId)
            if (t.toAccountId == accountId) list += Movement(t.date, t.amount, "Virman ← ${ledger.accountName(t.fromAccountId)}", accountId)
        }
        return list
    }

    private fun base(account: Account, movements: List<Movement>, until: LocalDate): Long {
        var total = account.openingBalance
        for (m in movements) if (m.date >= account.openingDate && m.date <= until) total = Math.addExact(total, m.amount)
        return total
    }

    fun adjustments(account: Account, movements: List<Movement> = movements(account.id)): List<CountAdjustment> {
        val counts = ledger.counts.filter { it.accountId == account.id && it.date >= account.openingDate }
            .sortedWith(compareBy({ it.date }, { it.createdAt }))
        var running = 0L
        val result = mutableListOf<CountAdjustment>()
        for (c in counts) {
            val computed = base(account, movements, c.date) + running
            val diff = c.countedAmount - computed
            running += diff
            result += CountAdjustment(c, computed, diff)
        }
        return result
    }

    fun balance(account: Account, until: LocalDate): Long {
        val m = movements(account.id)
        val adj = adjustments(account, m)
        return base(account, m, until) + adj.filter { it.count.date <= until }.sumOf { it.difference }
    }

    /** Hesaplanan bakiye (o gün sonu), belirli bir sayım öncesi gösterim için. */
    fun computedBalanceForCount(account: Account, date: LocalDate): Long = balance(account, date)
}

data class ProjectionDay(
    val date: LocalDate,
    val opening: Long,
    val inflow: Long,
    val outflow: Long,
    val closing: Long,
    val forecastInflow: Long,
    val closingWithForecast: Long,
)

enum class CashLevel { OK, WARN, DANGER }

data class Projection(
    val start: Long,
    val days: List<ProjectionDay>,
    val minClosing: Long,
    val minDate: LocalDate,
    val firstNegative: LocalDate?,
    val minWithForecast: Long,
    val level: CashLevel,
)

data class ExpectedReceipt(val date: LocalDate, val channel: IncomeChannel, val net: Long, val count: Int)

object CashProjection {

    fun expectedReceipts(ledger: Ledger, today: LocalDate): List<ExpectedReceipt> =
        ledger.incomes.filter { ledger.settlementDate(it) > today }
            .groupBy { ledger.settlementDate(it) to it.channel }
            .map { (k, v) -> ExpectedReceipt(k.first, k.second, v.sumOf { Ledger.net(it) }, v.size) }
            .sortedWith(compareBy({ it.date }, { it.channel.ordinal }))

    fun project(ledger: Ledger, today: LocalDate, horizon: Int, includeForecast: Boolean): Projection {
        val end = today.plusDays(horizon.toLong())
        val calc = BalanceCalculator(ledger)
        val start = ledger.accounts.sumOf { calc.balance(it, today) }

        val inflow = HashMap<LocalDate, Long>()
        val outflow = HashMap<LocalDate, Long>()
        val forecast = HashMap<LocalDate, Long>()

        for (i in ledger.incomes) {
            val sd = ledger.settlementDate(i)
            if (sd > today && sd <= end) inflow[sd] = (inflow[sd] ?: 0L) + Ledger.net(i)
        }
        for (e in ledger.expenses) {
            val rem = e.remaining
            if (rem <= 0) continue
            val due = e.dueDate ?: e.date
            val day = if (due <= today) today else due
            if (day <= end) outflow[day] = (outflow[day] ?: 0L) + rem
        }
        // Henüz üretilmemiş sabit gider örnekleri (sanal)
        for (r in ledger.rules) {
            if (!r.isActive) continue
            var ym = r.lastGeneratedMonth?.plusMonths(1) ?: r.startMonth
            val lastYm = YearMonth.from(end)
            while (ym <= lastYm) {
                if (r.endMonth != null && ym > r.endMonth) break
                val d = DateRules.clampDay(ym, r.dayOfMonth)
                if (d in today..end) {
                    val day = if (d < today) today else d
                    outflow[day] = (outflow[day] ?: 0L) + r.defaultAmount
                }
                ym = ym.plusMonths(1)
            }
        }
        if (includeForecast) {
            val s = ledger.settings
            val byDateChannel = ledger.incomes.groupBy { it.date to it.channel }
            for (k in 1..horizon) {
                val f = today.plusDays(k.toLong())
                for (ch in IncomeChannel.entries) {
                    val sample = mutableListOf<LocalDate>()
                    var w = 1L
                    while (sample.size < 8 && w < 60) {
                        val g = f.minusWeeks(w)
                        if (g < today) sample += g
                        w++
                    }
                    if (sample.isEmpty()) continue
                    val total = sample.sumOf { d -> byDateChannel[d to ch]?.sumOf { it.grossAmount } ?: 0L }
                    if (total == 0L) continue
                    val avgGross = MoneyMath.mulDivHalfUp(total, 1, sample.size.toLong())
                    val net = avgGross - MoneyMath.commission(avgGross, s.commissionBpsFor(ch))
                    val sd = Settlement.date(ch, f, s, ledger.holidays)
                    if (sd <= end) forecast[sd] = (forecast[sd] ?: 0L) + net
                }
            }
        }

        val days = mutableListOf<ProjectionDay>()
        var bal = start
        var balF = start
        var minClosing = Long.MAX_VALUE
        var minDate = today
        var minF = Long.MAX_VALUE
        var firstNeg: LocalDate? = null
        for (k in 0..horizon) {
            val d = today.plusDays(k.toLong())
            val inc = inflow[d] ?: 0L
            val out = outflow[d] ?: 0L
            val fc = forecast[d] ?: 0L
            val opening = bal
            bal = bal + inc - out
            balF = balF + inc + fc - out
            days += ProjectionDay(d, opening, inc, out, bal, fc, balF)
            if (bal < minClosing) {
                minClosing = bal; minDate = d
            }
            if (balF < minF) minF = balF
            if (bal < 0 && firstNeg == null) firstNeg = d
        }
        val level = when {
            minClosing < 0 -> CashLevel.DANGER
            minClosing < ledger.settings.minCashBuffer -> CashLevel.WARN
            else -> CashLevel.OK
        }
        return Projection(start, days, minClosing, minDate, firstNeg, minF, level)
    }
}
