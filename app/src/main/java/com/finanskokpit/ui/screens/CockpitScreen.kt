@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.finanskokpit.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.finanskokpit.core.money.Fmt
import com.finanskokpit.core.money.MoneyMath
import com.finanskokpit.core.time.TrDate
import com.finanskokpit.domain.Ledger
import com.finanskokpit.domain.calculator.Analytics
import com.finanskokpit.domain.calculator.BreakEvenCalculator
import com.finanskokpit.domain.calculator.BreakEvenState
import com.finanskokpit.domain.calculator.Insights
import com.finanskokpit.domain.cash.CashLevel
import com.finanskokpit.domain.cash.CashProjection
import com.finanskokpit.ui.MainViewModel
import com.finanskokpit.ui.Screen
import com.finanskokpit.ui.components.Badge
import com.finanskokpit.ui.components.AdaptiveColumns
import com.finanskokpit.ui.components.AdaptiveGrid
import com.finanskokpit.ui.components.isCompact
import com.finanskokpit.ui.components.screenPadding
import com.finanskokpit.ui.components.BarSeries
import com.finanskokpit.ui.components.BentoCard
import com.finanskokpit.ui.components.ChangeBadge
import com.finanskokpit.ui.components.ChipRow
import com.finanskokpit.ui.components.GroupedBarChart
import com.finanskokpit.ui.components.HBar
import com.finanskokpit.ui.components.KChip
import com.finanskokpit.ui.components.KpiCard
import com.finanskokpit.ui.components.LabelValue
import com.finanskokpit.ui.components.LineChart
import com.finanskokpit.ui.components.MonthSelector
import com.finanskokpit.ui.components.ProgressBar
import com.finanskokpit.ui.theme.K
import kotlin.math.roundToLong

@Composable
fun CockpitScreen(vm: MainViewModel, ledger: Ledger) {
    val month by vm.selectedMonth.collectAsStateWithLifecycle()
    val today by vm.today.collectAsStateWithLifecycle()
    var yearly by rememberSaveable { mutableStateOf(false) }

    val summary = remember(ledger, month, today) { Analytics.monthSummary(ledger, month, today) }
    val projection = remember(ledger, today) { CashProjection.project(ledger, today, 15, false) }
    val overdue = remember(ledger, today) { ledger.expenses.filter { it.isOverdue(today) } }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(screenPadding()),
        verticalArrangement = Arrangement.spacedBy(if (isCompact()) 12.dp else 16.dp),
    ) {
        val alerts: @Composable () -> Unit = {
            if (projection.level != CashLevel.OK) {
                TextButton(onClick = { vm.navigate(Screen.CASH) }) {
                    Badge(
                        if (projection.level == CashLevel.DANGER) "Nakit sıkışıklığı: ${TrDate.short(projection.minDate)}" else "Nakit tamponu altında",
                        if (projection.level == CashLevel.DANGER) K.Red else K.Amber,
                    )
                }
            }
            if (overdue.isNotEmpty()) {
                TextButton(onClick = { vm.navigate(Screen.CALENDAR) }) {
                    Badge("Vadesi geçmiş: ${overdue.size} · ${Fmt.moneyWhole(overdue.sumOf { it.remaining })}", K.Red)
                }
            }
        }
        // Üst bar
        if (isCompact()) {
            MonthSelector(month, { vm.selectedMonth.value = it }, if (yearly) "" else ": 1–${month.lengthOfMonth()}")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                KChip("Aylık", !yearly, { yearly = false })
                KChip("Yıllık", yearly, { yearly = true })
                alerts()
            }
        } else Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            if (yearly) {
                MonthSelector(month, { vm.selectedMonth.value = it })
                Text("  ·  ${month.year} yılı", color = K.Muted)
            } else {
                MonthSelector(month, { vm.selectedMonth.value = it }, ": 1–${month.lengthOfMonth()}")
            }
            Spacer(Modifier.width(16.dp))
            ChipRow {
                KChip("Aylık 1–31", !yearly, { yearly = false })
                KChip("Yıllık 12 Ay", yearly, { yearly = true })
            }
            Spacer(Modifier.weight(1f))
            alerts()
        }

        if (yearly) {
            YearlyView(ledger, month.year)
        } else {
            MonthlyView(vm, ledger, summary, month, today, projection)
        }
    }
}

@Composable
private fun MonthlyView(
    vm: MainViewModel,
    ledger: Ledger,
    s: com.finanskokpit.domain.calculator.MonthSummary,
    month: java.time.YearMonth,
    today: java.time.LocalDate,
    projection: com.finanskokpit.domain.cash.Projection,
) {
    val compareText = if (s.compareDays > 0) (if (isCompact()) "geçen aya göre" else "Geçen ay 1–${minOf(s.compareDays, month.minusMonths(1).lengthOfMonth())}. gün") else ""
    AdaptiveGrid(listOf<@Composable (Modifier) -> Unit>(
        { m -> KpiCard("Brüt Gelir (Ciro)", s.gross, m) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ChangeBadge(s.grossChangeBps, previousIsZero = s.previousGross == 0L && s.gross > 0)
                Spacer(Modifier.width(8.dp)); Text(compareText, color = K.Muted, style = MaterialTheme.typography.bodySmall)
            }
        } },
        { m -> KpiCard("Net Gelir", s.net, m, K.Green) {
            Text("Komisyon: ${Fmt.money(s.commission)}", color = K.Violet, style = MaterialTheme.typography.bodySmall)
        } },
        { m -> KpiCard("Toplam Gider", s.expenseTotal, m, K.Red) {
            Text("Ödenen ${Fmt.moneyWhole(s.expensePaid)} · Kalan ${Fmt.moneyWhole(s.expenseRemaining)}", color = K.Muted, style = MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = Alignment.CenterVertically) {
                ChangeBadge(s.expenseChangeBps, positiveIsGood = false)
            }
        } },
        { m -> KpiCard("Net Kâr", s.netProfit, m, if (s.netProfit >= 0) K.Green else K.Red) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ChangeBadge(s.profitChangeBps, previousIsZero = s.previousProfit == 0L && s.netProfit != 0L)
                Spacer(Modifier.width(8.dp)); Text(compareText, color = K.Muted, style = MaterialTheme.typography.bodySmall)
            }
        } },
    ))

    val be = remember(ledger, month, s) { BreakEvenCalculator.forMonth(ledger, month, s.net) }
    val shares = remember(s) { Insights.channelShares(s) }
    val cost = remember(ledger, month, s) { Insights.costRatio(ledger, month, s) }

    AdaptiveColumns(0.6f, left = {
            BentoCard(Modifier.fillMaxWidth(), title = "Günlük Ortalama & Başabaş") {
                Row {
                    Column(Modifier.weight(1f)) {
                        Text("Günlük ort. ciro", color = K.Muted, style = MaterialTheme.typography.bodySmall)
                        Text(s.dailyAvgGross?.let { Fmt.money(it) } ?: "—", style = MaterialTheme.typography.titleLarge)
                    }
                    Column(Modifier.weight(1f)) {
                        Text("Günlük ort. net kâr", color = K.Muted, style = MaterialTheme.typography.bodySmall)
                        Text(s.dailyAvgProfit?.let { Fmt.money(it) } ?: "—", style = MaterialTheme.typography.titleLarge,
                            color = if ((s.dailyAvgProfit ?: 0L) >= 0L) K.Green else K.Red)
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text("Başabaş = (Net Gelir − Değişken Gider) / Sabit Gider", color = K.Muted, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
                when (be.state) {
                    BreakEvenState.NO_FIXED -> Text("Sabit gider tanımlı değil", color = K.Muted)
                    else -> {
                        val ratio = be.ratioBps ?: 0L
                        val color = when (be.state) {
                            BreakEvenState.PASSED -> K.Green
                            BreakEvenState.NEGATIVE -> K.Red
                            else -> K.Amber
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(Fmt.percent(maxOf(0L, ratio)), style = MaterialTheme.typography.titleLarge, color = color)
                            Spacer(Modifier.width(12.dp))
                            when (be.state) {
                                BreakEvenState.PASSED -> Badge("Başabaş geçildi — Net kârdasınız", K.Green)
                                BreakEvenState.NEGATIVE -> Badge("Satışlar değişken giderleri bile karşılamıyor", K.Red)
                                else -> Badge("Başabaşa kalan katkı: ${Fmt.moneyWhole(be.remainingContribution)}", K.Amber)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        ProgressBar(if (ratio <= 0) 0f else (ratio.toFloat() / 10_000f), color)
                    }
                }
                Spacer(Modifier.height(8.dp))
                LabelValue("Katkı payı (Net gelir − değişken)", Fmt.money(be.contribution), if (be.contribution >= 0) K.Text else K.Red)
                LabelValue("Değişken giderler", Fmt.money(be.variable))
                LabelValue("Sabit giderler", Fmt.money(be.fixed))
            }
            BentoCard(Modifier.fillMaxWidth(), title = "Kanal Kârlılık Kıyaslaması") {
                GroupedBarChart(
                    labels = shares.map { it.channel.label },
                    series = listOf(
                        BarSeries("Brüt pay %", K.Indigo, shares.map { it.grossShareBps }),
                        BarSeries("Net pay %", K.Green, shares.map { it.netShareBps }),
                    ),
                    height = 150.dp,
                )
                Spacer(Modifier.height(8.dp))
                shares.forEach {
                    LabelValue(it.channel.label, "Brüt ${Fmt.percent(it.grossShareBps)} · Net ${Fmt.percent(it.netShareBps)} · ${Fmt.moneyWhole(it.net)}")
                }
            }
    }, right = {
            BentoCard(Modifier.fillMaxWidth(), title = "Nakit Projeksiyonu (15 gün)", trailing = {
                TextButton(onClick = { vm.navigate(Screen.CASH) }) { Text("Detay") }
            }) {
                LabelValue("Güncel bakiye", Fmt.money(projection.start), if (projection.start >= 0) K.Text else K.Red)
                LabelValue(
                    "En düşük (${TrDate.short(projection.minDate)})", Fmt.money(projection.minClosing),
                    when (projection.level) { CashLevel.DANGER -> K.Red; CashLevel.WARN -> K.Amber; else -> K.Green },
                )
                projection.firstNegative?.let { LabelValue("İlk eksi gün", TrDate.withDay(it), K.Red) }
                Spacer(Modifier.height(8.dp))
                LineChart(projection.days.map { it.closing }, null, height = 110.dp, threshold = ledger.settings.minCashBuffer)
            }
            BentoCard(Modifier.fillMaxWidth(), title = "Maliyet Oranı (Gider / Ciro)") {
                HBar("Hammadde", cost.rawBps?.let { Fmt.percent(it) } ?: "—", (cost.rawBps ?: 0L) / 10_000f, K.Green)
                HBar("Personel", cost.personnelBps?.let { Fmt.percent(it) } ?: "—", (cost.personnelBps ?: 0L) / 10_000f, K.Amber)
                HBar("POS & Online komisyon", cost.commissionBps?.let { Fmt.percent(it) } ?: "—", (cost.commissionBps ?: 0L) / 10_000f, K.Violet)
                Spacer(Modifier.height(4.dp))
                LabelValue("Toplam", cost.totalBps?.let { Fmt.percent(it) } ?: "—")
            }
            WhatIfCard(ledger, s, month, today)
    })

    val weekdays = remember(ledger, month, today) { Insights.weekdays(ledger, month, today) }
    BentoCard(Modifier.fillMaxWidth(), title = "Haftanın Günleri Performansı (ortalama)") {
        GroupedBarChart(
            labels = TrDate.DAYS_SHORT,
            series = listOf(
                BarSeries("Ort. ciro", K.Indigo, weekdays.map { it.avgGross }),
                BarSeries("Ort. net kâr", K.Green, weekdays.map { it.avgProfit }),
            ),
            height = 170.dp,
        )
        if (!isCompact()) Spacer(Modifier.height(8.dp))
        if (!isCompact()) Row(Modifier.fillMaxWidth()) {
            weekdays.forEach {
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(Fmt.moneyWhole(it.avgGross), style = MaterialTheme.typography.labelSmall, color = K.Text)
                }
            }
        }
    }
}

@Composable
private fun WhatIfCard(ledger: Ledger, s: com.finanskokpit.domain.calculator.MonthSummary, month: java.time.YearMonth, today: java.time.LocalDate) {
    var delta by remember { mutableFloatStateOf(0f) }
    var online by remember(ledger.settings.onlineCommissionBps) { mutableFloatStateOf(ledger.settings.onlineCommissionBps / 100f) }
    val deltaKurus = (delta / 100f).roundToLong() * 100L * 100L
    val onlineBps = ((online * 2f).roundToLong() * 50L).toInt().coerceIn(0, 10_000)
    val r = remember(ledger, s, deltaKurus, onlineBps) { Insights.whatIf(ledger, month, today, s, deltaKurus, onlineBps) }
    BentoCard(Modifier.fillMaxWidth(), title = "\"Ne Olursa?\" Simülatörü") {
        Text("Günlük ciro değişimi: ${if (deltaKurus > 0) "+" else ""}${Fmt.moneyWhole(deltaKurus)}", style = MaterialTheme.typography.bodyMedium)
        Slider(
            value = delta, onValueChange = { delta = it }, valueRange = -5000f..10000f,
            colors = SliderDefaults.colors(thumbColor = K.Indigo, activeTrackColor = K.Indigo, inactiveTrackColor = K.Raised),
        )
        Text("Online komisyon: ${Fmt.rate(onlineBps)}", style = MaterialTheme.typography.bodyMedium)
        Slider(
            value = online, onValueChange = { online = it }, valueRange = 15f..35f,
            colors = SliderDefaults.colors(thumbColor = K.Violet, activeTrackColor = K.Violet, inactiveTrackColor = K.Raised),
        )
        LabelValue("Ay sonu tahmini net kâr (mevcut)", Fmt.money(r.baselineProfit))
        val diff = r.simulatedProfit - r.baselineProfit
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Simülasyon", color = K.Muted, modifier = Modifier.weight(1f))
            Text(Fmt.money(r.simulatedProfit), fontWeight = FontWeight.SemiBold, color = if (r.simulatedProfit >= 0) K.Green else K.Red)
            Spacer(Modifier.width(8.dp))
            Badge((if (diff >= 0) "+" else "") + Fmt.moneyWhole(diff), if (diff >= 0) K.Green else K.Red)
        }
        Text("Gerçek verileri değiştirmez.", color = K.Muted, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun YearlyView(ledger: Ledger, year: Int) {
    val points = remember(ledger, year) { Insights.year(ledger, year) }
    BentoCard(Modifier.fillMaxWidth(), title = "$year — Aylık Trend") {
        GroupedBarChart(
            labels = com.finanskokpit.core.time.TrDate.MONTHS_SHORT,
            series = listOf(
                BarSeries("Ciro", K.Indigo, points.map { it.gross }),
                BarSeries("Gider", K.Red, points.map { it.expenses }),
                BarSeries("Komisyon", K.Violet, points.map { it.commission }),
                BarSeries("Net kâr", K.Green, points.map { it.profit }),
            ),
            height = 260.dp,
        )
    }
    val compact = isCompact()
    fun m(v: Long) = if (compact) Fmt.moneyWhole(v) else Fmt.money(v)
    BentoCard(Modifier.fillMaxWidth(), title = "Aylık Tablo") {
        val heads = if (compact) listOf("Ay", "Ciro", "Gider", "Net Kâr") else listOf("Ay", "Ciro", "Gider", "Komisyon", "Net Kâr", "Kâr Marjı")
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            heads.forEachIndexed { i, h ->
                Text(h, color = K.Muted, modifier = Modifier.weight(if (compact && i == 0) 0.6f else 1f), style = MaterialTheme.typography.labelMedium)
            }
        }
        val tot = points.fold(LongArray(4)) { acc, p -> acc[0] += p.gross; acc[1] += p.expenses; acc[2] += p.commission; acc[3] += p.profit; acc }
        val rows = points.map { p -> Triple(com.finanskokpit.core.time.TrDate.MONTHS[p.month.monthValue - 1], longArrayOf(p.gross, p.expenses, p.commission, p.profit), false) } +
            listOf(Triple("Toplam", tot, true))
        rows.forEach { (name, v, bold) ->
            val fw = if (bold) FontWeight.Bold else FontWeight.Normal
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Text(if (compact) name.take(3) else name, modifier = Modifier.weight(if (compact) 0.6f else 1f), fontWeight = fw, style = MaterialTheme.typography.bodySmall)
                Text(m(v[0]), modifier = Modifier.weight(1f), fontWeight = fw, style = MaterialTheme.typography.bodySmall)
                Text(m(v[1]), modifier = Modifier.weight(1f), fontWeight = fw, color = K.Red, style = MaterialTheme.typography.bodySmall)
                if (!compact) Text(m(v[2]), modifier = Modifier.weight(1f), fontWeight = fw, color = K.Violet, style = MaterialTheme.typography.bodySmall)
                Text(m(v[3]), modifier = Modifier.weight(1f), fontWeight = fw, color = if (v[3] >= 0) K.Green else K.Red, style = MaterialTheme.typography.bodySmall)
                if (!compact) Text(MoneyMath.ratioBps(v[3], v[0])?.let { Fmt.percent(it) } ?: "—", modifier = Modifier.weight(1f), fontWeight = fw, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
