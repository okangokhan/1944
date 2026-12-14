@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.finanskokpit.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.finanskokpit.core.money.Fmt
import com.finanskokpit.core.time.TrDate
import com.finanskokpit.domain.Ledger
import com.finanskokpit.domain.calculator.Analytics
import com.finanskokpit.domain.cash.BalanceCalculator
import com.finanskokpit.domain.cash.CashLevel
import com.finanskokpit.domain.cash.CashProjection
import com.finanskokpit.ui.MainViewModel
import com.finanskokpit.ui.Screen
import com.finanskokpit.ui.components.AdaptiveGrid
import com.finanskokpit.ui.components.BentoCard
import com.finanskokpit.ui.components.ChangeBadge
import com.finanskokpit.ui.components.Divider
import com.finanskokpit.ui.components.EmptyText
import com.finanskokpit.ui.components.MonthSelector
import com.finanskokpit.ui.components.isCompact
import com.finanskokpit.ui.components.screenPadding
import com.finanskokpit.ui.theme.K

/** Sade ana ekran: 4 ana rakam, uyarılar ve yaklaşan ödemeler. */
@Composable
fun CockpitScreen(vm: MainViewModel, ledger: Ledger) {
    val month by vm.selectedMonth.collectAsStateWithLifecycle()
    val today by vm.today.collectAsStateWithLifecycle()
    val s = remember(ledger, month, today) { Analytics.monthSummary(ledger, month, today) }
    val projection = remember(ledger, today) { CashProjection.project(ledger, today, 15, false) }
    val balance = remember(ledger, today) { BalanceCalculator(ledger).let { c -> ledger.accounts.sumOf { c.balance(it, today) } } }
    val overdue = remember(ledger, today) { ledger.expenses.filter { it.isOverdue(today) } }
    val upcoming = remember(ledger, today) {
        ledger.expenses.filter { it.remaining > 0 && (it.dueDate ?: it.date) in today..today.plusDays(7) }
            .sortedBy { (it.dueDate ?: it.date).toEpochDay() }
    }
    val compact = isCompact()

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(screenPadding()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.widthIn(max = 1000.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            MonthSelector(month, { vm.selectedMonth.value = it })

            // Uyarılar: yalnızca dikkat gerektiren bir durum varsa görünür
            if (projection.level != CashLevel.OK) {
                AlertCard(
                    color = if (projection.level == CashLevel.DANGER) K.Red else K.Amber,
                    title = if (projection.level == CashLevel.DANGER) "Nakit sıkışıklığı" else "Nakit tamponu altında",
                    text = "${TrDate.withDay(projection.firstNegative ?: projection.minDate)} bakiye ${Fmt.money(projection.minClosing)} olacak",
                ) { vm.navigate(Screen.CASH) }
            }
            if (overdue.isNotEmpty()) {
                AlertCard(
                    color = K.Red,
                    title = "${overdue.size} ödemenin vadesi geçti",
                    text = "Toplam ${Fmt.money(overdue.sumOf { it.remaining })}",
                ) { vm.navigate(Screen.CALENDAR) }
            }

            AdaptiveGrid(
                listOf<@Composable (Modifier) -> Unit>(
                    { m -> BigNumber(m, "Ciro", s.gross, K.Text) { ChangeBadge(s.grossChangeBps, previousIsZero = s.previousGross == 0L && s.gross > 0) } },
                    { m -> BigNumber(m, "Gider", s.expenseTotal, K.Red, null) },
                    { m -> BigNumber(m, "Net Kâr", s.netProfit, if (s.netProfit >= 0) K.Green else K.Red) { ChangeBadge(s.profitChangeBps, previousIsZero = s.previousProfit == 0L && s.netProfit != 0L) } },
                    { m -> BigNumber(m, "Kasa + Banka", balance, if (balance >= 0) K.Indigo else K.Red, null) },
                ),
            )

            BentoCard(Modifier.fillMaxWidth(), title = "Yaklaşan ödemeler (7 gün)", trailing = {
                TextButton(onClick = { vm.navigate(Screen.CALENDAR) }) { Text("Tümü") }
            }) {
                if (upcoming.isEmpty()) {
                    EmptyText("Önümüzdeki 7 günde ödeme yok.")
                } else {
                    upcoming.take(5).forEachIndexed { i, e ->
                        if (i > 0) Divider()
                        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    e.supplierId?.let { ledger.supplierName(it) } ?: (e.note?.takeIf { e.recurringRuleId != null } ?: ledger.categoryName(e.categoryId)),
                                    style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                                val d = e.dueDate ?: e.date
                                Text(if (d == today) "Bugün" else TrDate.withDay(d), color = K.Muted, style = MaterialTheme.typography.bodyMedium)
                            }
                            Text(Fmt.money(e.remaining), style = MaterialTheme.typography.titleMedium, color = K.Amber)
                        }
                    }
                    if (upcoming.size > 5) Text("+${upcoming.size - 5} ödeme daha", color = K.Muted, style = MaterialTheme.typography.bodyMedium)
                }
            }

            OutlinedButton(onClick = { vm.navigate(Screen.ANALYSIS) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Outlined.Insights, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Detaylı analiz (başabaş, kanallar, simülatör)")
            }
            if (!compact) Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun BigNumber(modifier: Modifier, title: String, value: Long, color: Color, badge: (@Composable () -> Unit)?) {
    BentoCard(modifier) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = K.Muted)
        Spacer(Modifier.height(6.dp))
        Text(
            Fmt.money(value), style = MaterialTheme.typography.titleLarge, color = color,
            fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (badge != null) {
            Spacer(Modifier.height(6.dp))
            badge()
        }
    }
}

@Composable
private fun AlertCard(color: Color, title: String, text: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(K.tint(color), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = color)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = color, style = MaterialTheme.typography.titleMedium)
            Text(text, color = K.Text, style = MaterialTheme.typography.bodyMedium)
        }
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = color)
    }
}

/** "Daha fazla" menüsü. */
@Composable
fun MoreScreen(vm: MainViewModel) {
    val items = listOf(
        MoreItem(Screen.CASH, Icons.Outlined.AccountBalanceWallet, "Kasa & Banka", "Bakiyeler, beklenen tahsilatlar, nakit projeksiyonu, virman"),
        MoreItem(Screen.ANALYSIS, Icons.Outlined.Insights, "Analiz", "Başabaş, kanal kârlılığı, maliyet oranı, haftanın günleri, simülatör"),
        MoreItem(Screen.REPORTS, Icons.Outlined.Assessment, "Raporlar", "Filtreleme, Excel/CSV'ye aktarma, tedarikçi karnesi"),
        MoreItem(Screen.SETTINGS, Icons.Outlined.Settings, "Ayarlar", "Oranlar, kategoriler, tedarikçiler, yedekleme, geçmiş"),
    )
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(screenPadding()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Daha fazla", style = MaterialTheme.typography.titleLarge)
        Column(Modifier.widthIn(max = 720.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items.forEach { item ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(K.Surface, RoundedCornerShape(20.dp))
                        .clickable { vm.navigate(item.screen) }
                        .padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        item.icon, contentDescription = null, tint = K.Indigo,
                        modifier = Modifier.background(K.tint(K.Indigo), RoundedCornerShape(12.dp)).padding(10.dp).size(24.dp),
                    )
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(item.title, style = MaterialTheme.typography.titleMedium)
                        Text(item.subtitle, color = K.Muted, style = MaterialTheme.typography.bodyMedium)
                    }
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = K.Muted)
                }
            }
        }
    }
}

private data class MoreItem(val screen: Screen, val icon: ImageVector, val title: String, val subtitle: String)
