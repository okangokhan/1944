@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.finanskokpit.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.finanskokpit.core.money.Fmt
import com.finanskokpit.core.time.TrDate
import com.finanskokpit.data.model.ExpenseEntry
import com.finanskokpit.data.model.PaymentStatus
import com.finanskokpit.domain.Ledger
import com.finanskokpit.ui.MainViewModel
import com.finanskokpit.ui.components.BentoCard
import com.finanskokpit.ui.components.KList
import com.finanskokpit.ui.components.isCompact
import com.finanskokpit.ui.components.screenPadding
import com.finanskokpit.ui.components.Divider
import com.finanskokpit.ui.components.EmptyText
import com.finanskokpit.ui.components.LabelValue
import com.finanskokpit.ui.components.MonthSelector
import com.finanskokpit.ui.components.ProgressBar
import com.finanskokpit.ui.theme.K
import java.time.LocalDate

@Composable
fun CalendarScreen(vm: MainViewModel, ledger: Ledger) {
    val month by vm.selectedMonth.collectAsStateWithLifecycle()
    val today by vm.today.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf(today) }

    // Takvimde gösterilecek gün: kalanı olanlar vade gününde, tamamen ödenenler son ödeme gününde
    val byDay = remember(ledger, month) {
        val from = month.atDay(1)
        val to = month.atEndOfMonth()
        ledger.expenses.mapNotNull { e ->
            val d = if (e.remaining > 0) (e.dueDate ?: e.date) else (if (e.dueDate != null) e.dueDate else null)
            if (d != null && d in from..to) d to e else null
        }.groupBy({ it.first }, { it.second })
    }
    val overdue = remember(ledger, today) { ledger.expenses.filter { it.isOverdue(today) }.sortedBy { (it.dueDate ?: it.date).toEpochDay() } }

    val compact = isCompact()
    val gridCard: @Composable (Modifier) -> Unit = { mod ->
        BentoCard(mod) {
            if (compact) {
                Text("Ödeme Takvimi", style = MaterialTheme.typography.titleLarge)
                MonthSelector(month, { vm.selectedMonth.value = it })
                Row {
                    Legend(K.Amber, "Bekleyen"); Spacer(Modifier.width(10.dp))
                    Legend(K.Red, "Gecikmiş"); Spacer(Modifier.width(10.dp))
                    Legend(K.Green, "Ödendi")
                }
            } else Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Ödeme Takvimi", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.width(16.dp))
                MonthSelector(month, { vm.selectedMonth.value = it })
                Spacer(Modifier.weight(1f))
                Legend(K.Amber, "Bekleyen"); Spacer(Modifier.width(10.dp))
                Legend(K.Red, "Vadesi geçmiş"); Spacer(Modifier.width(12.dp))
                Legend(K.Green, "Ödendi")
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth()) {
                TrDate.DAYS_SHORT.forEach { Text(it, color = K.Muted, modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelMedium) }
            }
            Spacer(Modifier.height(6.dp))
            val first = month.atDay(1)
            val offset = first.dayOfWeek.value - 1
            val cells = offset + month.lengthOfMonth()
            val rows = (cells + 6) / 7
            val gap = if (compact) 4.dp else 6.dp
            Column(if (compact) Modifier else Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(gap)) {
                for (r in 0 until rows) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                        for (c in 0 until 7) {
                            val idx = r * 7 + c
                            val dayNum = idx - offset + 1
                            if (dayNum < 1 || dayNum > month.lengthOfMonth()) {
                                Spacer(Modifier.weight(1f))
                            } else {
                                val d = month.atDay(dayNum)
                                DayCell(d, byDay[d] ?: emptyList(), today, d == selected, Modifier.weight(1f)) { selected = d }
                            }
                        }
                    }
                }
            }
        }
    }
    val overdueCard: @Composable (Modifier) -> Unit = { mod ->
        BentoCard(mod, title = "Vadesi Geçmiş Ödemeler") {
            if (overdue.isEmpty()) {
                EmptyText("Vadesi geçmiş ödeme yok.")
            } else {
                Text(Fmt.money(overdue.sumOf { it.remaining }), color = K.Red, style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(8.dp))
                KList(data = overdue, key = { it.id }) { e ->
                    Row(Modifier.fillMaxWidth().clickable { selected = e.dueDate ?: e.date }.padding(vertical = 6.dp)) {
                        Text(title(ledger, e), modifier = Modifier.weight(1f), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        Text("${TrDate.short(e.dueDate ?: e.date)} · ${Fmt.money(e.remaining)}", color = K.Red)
                    }
                }
            }
        }
    }

    if (compact) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(screenPadding()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            gridCard(Modifier.fillMaxWidth())
            DayPayments(vm, ledger, selected, today, byDay[selected] ?: emptyList(), Modifier.fillMaxWidth())
            overdueCard(Modifier.fillMaxWidth())
        }
        return
    }

    Row(Modifier.fillMaxSize().padding(24.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        gridCard(Modifier.weight(0.65f).fillMaxHeight())
        Column(Modifier.weight(0.35f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            overdueCard(Modifier.fillMaxWidth().heightIn(max = 300.dp))
            DayPayments(vm, ledger, selected, today, byDay[selected] ?: emptyList(), Modifier.fillMaxWidth().weight(1f))
        }
    }
}

private fun title(ledger: Ledger, e: ExpenseEntry): String =
    (e.supplierId?.let { ledger.supplierName(it) + " · " } ?: "") + (e.note?.takeIf { e.recurringRuleId != null } ?: ledger.categoryName(e.categoryId))

@Composable
private fun Legend(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(10.dp).height(10.dp).background(color, RoundedCornerShape(3.dp)))
        Spacer(Modifier.width(6.dp))
        Text(text, color = K.Muted, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun DayCell(d: LocalDate, list: List<ExpenseEntry>, today: LocalDate, isSelected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val remaining = list.sumOf { it.remaining }
    val paidOnly = list.isNotEmpty() && remaining == 0L
    val color = when {
        list.isEmpty() -> K.Muted
        remaining > 0 && d < today -> K.Red
        remaining > 0 -> K.Amber
        else -> K.Green
    }
    val compact = isCompact()
    Column(
        modifier
            .aspectRatio(if (compact) 0.78f else 1.35f)
            .background(if (list.isNotEmpty()) K.tint(color) else K.Raised, RoundedCornerShape(12.dp))
            .border(BorderStroke(if (isSelected) 2.dp else 1.dp, if (isSelected) K.Indigo else K.Border), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(if (compact) 4.dp else 8.dp),
    ) {
        Text(
            d.dayOfMonth.toString(),
            color = if (d == today) K.Indigo else K.Text,
            fontWeight = if (d == today) FontWeight.Bold else FontWeight.Normal,
        )
        Spacer(Modifier.weight(1f))
        if (list.isNotEmpty()) {
            val amt = if (paidOnly) list.sumOf { it.amount } else remaining
            Text(
                if (compact) Fmt.moneyCompact(amt) else Fmt.moneyWhole(amt),
                color = color, style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium, maxLines = 1,
            )
            if (!compact) Text("${list.size} kalem", color = K.Muted, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun DayPayments(vm: MainViewModel, ledger: Ledger, day: LocalDate, today: LocalDate, list: List<ExpenseEntry>, modifier: Modifier) {
    var payFull by remember { mutableStateOf<ExpenseEntry?>(null) }
    var payPartial by remember { mutableStateOf<ExpenseEntry?>(null) }
    var edit by remember { mutableStateOf<ExpenseEntry?>(null) }
    var expanded by remember { mutableStateOf<String?>(null) }
    BentoCard(modifier, title = TrDate.withDay(day)) {
        if (list.isEmpty()) EmptyText("Bu güne ait ödeme yok.")
        KList(data = list.sortedBy { it.status.ordinal }, key = { it.id }, spacing = 10.dp) { e ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .border(1.dp, K.Border, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(title(ledger, e), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        IconButton(onClick = { edit = e }) { Icon(Icons.Outlined.Edit, "Düzenle", tint = K.Muted) }
                    }
                    LabelValue("Tutar", Fmt.money(e.amount))
                    LabelValue("Ödenen", Fmt.money(e.paidTotal), K.Green)
                    LabelValue("Kalan", Fmt.money(e.remaining), if (e.remaining == 0L) K.Muted else if (e.isOverdue(today)) K.Red else K.Amber)
                    Spacer(Modifier.height(4.dp))
                    ProgressBar(if (e.amount == 0L) 0f else e.paidTotal.toFloat() / e.amount.toFloat(), K.Green)
                    Spacer(Modifier.height(8.dp))
                    if (e.status != PaymentStatus.ODENDI) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { payFull = e }, colors = ButtonDefaults.buttonColors(containerColor = K.Green)) { Text("Tamamını Öde") }
                            OutlinedButton(onClick = { payPartial = e }) { Text("Kısmi Öde") }
                        }
                    }
                    if (e.payments.isNotEmpty()) {
                        TextButton(onClick = { expanded = if (expanded == e.id) null else e.id }) {
                            Text(if (expanded == e.id) "Ödeme geçmişini gizle" else "Ödeme geçmişi (${e.payments.size})")
                        }
                        if (expanded == e.id) {
                            e.payments.sortedBy { it.date.toEpochDay() }.forEach { p ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("${TrDate.date(p.date)} · ${ledger.accountName(p.accountId)}", color = K.Muted, modifier = Modifier.weight(1f))
                                    Text(Fmt.money(p.amount))
                                    IconButton(onClick = { vm.deletePayment(e, p.id) }) { Icon(Icons.Outlined.Delete, "Ödemeyi sil", tint = K.Red) }
                                }
                            }
                            Divider()
                        }
                    }
                }
            }
        }
    payFull?.let { PaymentDialog(vm, ledger, it, today, full = true) { payFull = null } }
    payPartial?.let { PaymentDialog(vm, ledger, it, today, full = false) { payPartial = null } }
    edit?.let { ExpenseEditDialog(vm, ledger, it) { edit = null } }
}
