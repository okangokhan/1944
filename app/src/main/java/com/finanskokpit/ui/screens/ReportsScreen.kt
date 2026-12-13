@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.finanskokpit.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.finanskokpit.core.money.Fmt
import com.finanskokpit.core.time.TrDate
import com.finanskokpit.data.model.Category
import com.finanskokpit.data.model.PaymentStatus
import com.finanskokpit.data.model.Supplier
import com.finanskokpit.domain.Ledger
import com.finanskokpit.domain.export.KindFilter
import com.finanskokpit.domain.export.ReportFilter
import com.finanskokpit.domain.export.Reports
import com.finanskokpit.domain.export.StatusFilter
import com.finanskokpit.ui.MainViewModel
import com.finanskokpit.ui.components.Badge
import com.finanskokpit.ui.components.AdaptiveColumns
import com.finanskokpit.ui.components.AdaptiveGrid
import com.finanskokpit.ui.components.KList
import com.finanskokpit.ui.components.isCompact
import com.finanskokpit.ui.components.screenPadding
import com.finanskokpit.ui.components.BentoCard
import com.finanskokpit.ui.components.ChipRow
import com.finanskokpit.ui.components.DateField
import com.finanskokpit.ui.components.Divider
import com.finanskokpit.ui.components.Dropdown
import com.finanskokpit.ui.components.EmptyText
import com.finanskokpit.ui.components.KChip
import com.finanskokpit.ui.components.LabelValue
import com.finanskokpit.ui.components.LineChart
import com.finanskokpit.ui.theme.K
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun ReportsScreen(vm: MainViewModel, ledger: Ledger) {
    val today by vm.today.collectAsStateWithLifecycle()
    var from by remember { mutableStateOf(YearMonth.from(today).atDay(1)) }
    var to by remember { mutableStateOf(today) }
    var kind by rememberSaveable { mutableStateOf(KindFilter.ALL) }
    var categoryId by rememberSaveable { mutableStateOf<String?>(null) }
    var supplierId by rememberSaveable { mutableStateOf<String?>(null) }
    var status by rememberSaveable { mutableStateOf(StatusFilter.ALL) }
    var accountId by rememberSaveable { mutableStateOf<String?>(null) }
    var tab by rememberSaveable { mutableStateOf(0) }

    val filter = ReportFilter(if (from > to) to else from, if (from > to) from else to, kind, categoryId, supplierId, status, accountId)
    val incomes = remember(ledger, filter) { Reports.filterIncomes(ledger, filter) }
    val expenses = remember(ledger, filter, today) { Reports.filterExpenses(ledger, filter, today) }

    val stamp = "${filter.from}_${filter.to}"
    val xlsxLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
    ) { uri -> uri?.let { vm.exportXlsx(it, filter) } }
    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri -> uri?.let { vm.exportCsv(it, filter) } }

    val compact = isCompact()
    Column(
        Modifier.fillMaxSize().then(if (compact) Modifier.verticalScroll(rememberScrollState()) else Modifier).padding(screenPadding()),
        verticalArrangement = Arrangement.spacedBy(if (compact) 12.dp else 16.dp),
    ) {
        if (compact) {
            Text("Raporlar", style = MaterialTheme.typography.titleLarge)
            ChipRow {
                KChip("Hareketler", tab == 0, { tab = 0 })
                KChip("Tedarikçi Karnesi", tab == 1, { tab = 1 })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { csvLauncher.launch("FinansKokpit_$stamp.csv") }, modifier = Modifier.weight(1f)) { Text("CSV (;)") }
                Button(onClick = { xlsxLauncher.launch("FinansKokpit_$stamp.xlsx") }, modifier = Modifier.weight(1f)) { Text("Excel'e Aktar", maxLines = 1) }
            }
        } else Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Raporlar", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.width(24.dp))
            ChipRow {
                KChip("Hareket Tablosu", tab == 0, { tab = 0 })
                KChip("Tedarikçi Karnesi", tab == 1, { tab = 1 })
            }
            Spacer(Modifier.weight(1f))
            OutlinedButton(onClick = { csvLauncher.launch("FinansKokpit_$stamp.csv") }) { Text("CSV (;)") }
            Spacer(Modifier.width(8.dp))
            Button(onClick = { xlsxLauncher.launch("FinansKokpit_$stamp.xlsx") }) {
                Icon(Icons.Outlined.Download, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Excel'e Aktar")
            }
        }
        BentoCard(Modifier.fillMaxWidth()) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                DateField("Başlangıç", from, { from = it })
                DateField("Bitiş", to, { to = it })
                ChipRow { KindFilter.entries.forEach { k -> KChip(k.label, kind == k, { kind = k }) } }
                val cats: List<Category?> = listOf<Category?>(null) + ledger.categories.sortedWith(compareBy({ it.parentId ?: it.id }, { it.parentId != null }, { it.name }))
                Dropdown("Kategori", cats, ledger.categoryById[categoryId ?: ""], { c -> c?.let { (if (it.parentId != null) "  └ " else "") + it.name } ?: "Tümü" }, { categoryId = it?.id }, Modifier.width(200.dp), placeholder = "Tümü")
                val sups: List<Supplier?> = listOf<Supplier?>(null) + ledger.suppliers.sortedBy { it.normalizedName }
                Dropdown("Tedarikçi", sups, ledger.supplierById[supplierId ?: ""], { it?.name ?: "Tümü" }, { supplierId = it?.id }, Modifier.width(200.dp), placeholder = "Tümü")
                Dropdown("Ödeme durumu", StatusFilter.entries, status, { it.label }, { status = it }, Modifier.width(170.dp))
                val accs = listOf<com.finanskokpit.data.model.Account?>(null) + ledger.accounts
                Dropdown("Hesap", accs, ledger.accountById[accountId ?: ""], { it?.name ?: "Tümü" }, { accountId = it?.id }, Modifier.width(160.dp), placeholder = "Tümü")
            }
        }
        if (tab == 0) MovementTable(ledger, incomes, expenses, today) else SupplierCards(ledger, filter, today)
    }
}

private data class Row6(val key: String, val date: LocalDate, val created: Long, val type: String, val title: String, val amount: Long, val extra: String, val statusText: String, val statusColor: androidx.compose.ui.graphics.Color)

@Composable
private fun MovementTable(ledger: Ledger, incomes: List<com.finanskokpit.data.model.IncomeEntry>, expenses: List<com.finanskokpit.data.model.ExpenseEntry>, today: LocalDate) {
    val gross = incomes.sumOf { it.grossAmount }
    val com = incomes.sumOf { Ledger.commission(it) }
    val exp = expenses.sumOf { it.amount }
    val paid = expenses.sumOf { it.paidTotal }
    val compact = isCompact()
    AdaptiveGrid(listOf(
        Triple("Brüt gelir", gross, K.Text), Triple("Komisyon", com, K.Violet), Triple("Net gelir", gross - com, K.Green),
        Triple("Gider", exp, K.Red), Triple("Kalan borç", exp - paid, K.Amber), Triple("Net sonuç", gross - com - exp, if (gross - com - exp >= 0) K.Green else K.Red),
    ).map { (l, v, c) ->
        val cell: @Composable (Modifier) -> Unit = { m ->
            BentoCard(m) {
                Text(l, color = K.Muted, style = MaterialTheme.typography.bodySmall)
                Text(Fmt.money(v), color = c, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        cell
    })
    val rows = remember(incomes, expenses, today) {
        val list = mutableListOf<Row6>()
        incomes.forEach { list += Row6(it.id, it.date, it.createdAt, "Gelir", it.channel.label, it.grossAmount, if (it.channel.hasCommission) "Net ${Fmt.money(Ledger.net(it))}" else ledger.accountName(it.accountId), "Gelir", K.Green) }
        expenses.forEach { e ->
            val (st, col) = when {
                e.isOverdue(today) -> "Vadesi Geçti" to K.Red
                e.status == PaymentStatus.ODENDI -> "Ödendi" to K.Green
                e.status == PaymentStatus.KISMI -> "Kısmi" to K.Amber
                else -> "Vadeli" to K.Amber
            }
            list += Row6(e.id, e.date, e.createdAt, "Gider",
                (e.supplierId?.let { ledger.supplierName(it) + " · " } ?: "") + ledger.categoryName(e.categoryId),
                e.amount, if (e.remaining > 0) "Kalan ${Fmt.money(e.remaining)}" else "", st, col)
        }
        list.sortedWith(compareByDescending<Row6> { it.date }.thenByDescending { it.created })
    }
    BentoCard(if (compact) Modifier.fillMaxWidth() else Modifier.fillMaxSize()) {
        if (!compact) {
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Text("Tarih", color = K.Muted, modifier = Modifier.weight(0.12f))
                Text("Tür", color = K.Muted, modifier = Modifier.weight(0.08f))
                Text("Açıklama", color = K.Muted, modifier = Modifier.weight(0.34f))
                Text("Tutar", color = K.Muted, modifier = Modifier.weight(0.16f))
                Text("Ayrıntı", color = K.Muted, modifier = Modifier.weight(0.18f))
                Text("Durum", color = K.Muted, modifier = Modifier.weight(0.12f))
            }
            Divider()
        }
        if (rows.isEmpty()) EmptyText("Filtreye uyan kayıt yok.")
        KList(data = rows, key = { it.key }) { r ->
            if (compact) {
                Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(TrDate.date(r.date), color = K.Muted, style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.width(8.dp))
                        Text(r.type, color = if (r.type == "Gelir") K.Green else K.Red, style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.weight(1f))
                        Badge(r.statusText, r.statusColor)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(r.title, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(Fmt.money(r.amount), fontWeight = FontWeight.SemiBold)
                    }
                    if (r.extra.isNotEmpty()) Text(r.extra, color = K.Muted, style = MaterialTheme.typography.bodySmall)
                }
                Divider()
            } else {
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(TrDate.date(r.date), modifier = Modifier.weight(0.12f))
                    Text(r.type, modifier = Modifier.weight(0.08f), color = if (r.type == "Gelir") K.Green else K.Red)
                    Text(r.title, modifier = Modifier.weight(0.34f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(Fmt.money(r.amount), modifier = Modifier.weight(0.16f), fontWeight = FontWeight.Medium)
                    Text(r.extra, modifier = Modifier.weight(0.18f), color = K.Muted, maxLines = 1)
                    Row(Modifier.weight(0.12f)) { Badge(r.statusText, r.statusColor) }
                }
            }
        }
    }
}

@Composable
private fun SupplierCards(ledger: Ledger, filter: ReportFilter, today: LocalDate) {
    val cards = remember(ledger, filter.from, filter.to, today) { Reports.supplierCards(ledger, filter.from, filter.to, today) }
    if (cards.isEmpty()) {
        BentoCard(Modifier.fillMaxWidth()) { EmptyText("Bu dönemde tedarikçiye bağlı gider yok.") }
        return
    }
    val compact = isCompact()
    KList(data = cards, key = { it.supplierId }, spacing = 12.dp) { c ->
            BentoCard(Modifier.fillMaxWidth()) {
                AdaptiveColumns(0.45f, left = {
                        Text(c.name, style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(8.dp))
                        LabelValue("Toplam alım (${c.count} kayıt)", Fmt.money(c.total))
                        LabelValue("Ödenen", Fmt.money(c.paid), K.Green)
                        LabelValue("Bekleyen borç", Fmt.money(c.remaining), if (c.remaining > 0) K.Amber else K.Muted)
                        LabelValue("Vadesi geçmiş", Fmt.money(c.overdue), if (c.overdue > 0) K.Red else K.Muted)
                }, right = {
                        Text("Birim fiyat geçmişi", color = K.Muted, style = MaterialTheme.typography.bodySmall)
                        if (c.priceHistory.size >= 2) {
                            LineChart(c.priceHistory.map { it.second }, null, height = 90.dp, primaryColor = K.Amber)
                            val first = c.priceHistory.first().second
                            val last = c.priceHistory.last().second
                            val ch = com.finanskokpit.core.money.MoneyMath.changeBps(last, first)
                            Text(
                                "${TrDate.short(c.priceHistory.first().first)}: ${Fmt.money(first)} → ${TrDate.short(c.priceHistory.last().first)}: ${Fmt.money(last)}" +
                                    (ch?.let { "  (${Fmt.percent(it, signed = true)})" } ?: ""),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        } else if (c.priceHistory.size == 1) {
                            Text("${TrDate.short(c.priceHistory.first().first)}: ${Fmt.money(c.priceHistory.first().second)}", style = MaterialTheme.typography.bodySmall)
                        } else {
                            Text("Miktar girilmiş alım yok.", color = K.Muted, style = MaterialTheme.typography.bodySmall)
                        }
                })
            }
    }
}
