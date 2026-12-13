@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.finanskokpit.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.finanskokpit.core.money.NumberParser
import com.finanskokpit.core.money.valueOrNull
import com.finanskokpit.core.time.TrDate
import com.finanskokpit.data.model.Account
import com.finanskokpit.domain.Ledger
import com.finanskokpit.domain.cash.BalanceCalculator
import com.finanskokpit.domain.cash.CashLevel
import com.finanskokpit.domain.cash.CashProjection
import com.finanskokpit.ui.MainViewModel
import com.finanskokpit.ui.components.AmountField
import com.finanskokpit.ui.components.Badge
import com.finanskokpit.ui.components.AdaptiveGrid
import com.finanskokpit.ui.components.KList
import com.finanskokpit.ui.components.isCompact
import com.finanskokpit.ui.components.screenPadding
import com.finanskokpit.ui.components.BentoCard
import com.finanskokpit.ui.components.ChipRow
import com.finanskokpit.ui.components.DateField
import com.finanskokpit.ui.components.Divider
import com.finanskokpit.ui.components.EmptyText
import com.finanskokpit.ui.components.FormDialog
import com.finanskokpit.ui.components.KChip
import com.finanskokpit.ui.components.KTextField
import com.finanskokpit.ui.components.LabelValue
import com.finanskokpit.ui.components.Legend
import com.finanskokpit.ui.components.LineChart
import com.finanskokpit.ui.theme.K
import java.time.LocalDate

@Composable
fun CashScreen(vm: MainViewModel, ledger: Ledger) {
    val today by vm.today.collectAsStateWithLifecycle()
    var horizon by rememberSaveable { mutableStateOf(15) }
    var forecast by rememberSaveable { mutableStateOf(false) }
    var showTransfer by remember { mutableStateOf(false) }
    var showCount by remember { mutableStateOf(false) }
    val compact = isCompact()

    val calc = remember(ledger) { BalanceCalculator(ledger) }
    val balances = remember(ledger, today) { ledger.accounts.filter { !it.isArchived || calc.balance(it, today) != 0L }.map { it to calc.balance(it, today) } }
    val projection = remember(ledger, today, horizon, forecast) { CashProjection.project(ledger, today, horizon, forecast) }
    val receipts = remember(ledger, today) { CashProjection.expectedReceipts(ledger, today) }
    fun mny(v: Long) = if (compact) Fmt.moneyWhole(v) else Fmt.money(v)

    val header: @Composable () -> Unit = {
        if (compact) {
            Text("Kasa & Banka", style = MaterialTheme.typography.titleLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { showCount = true }, modifier = Modifier.weight(1f)) { Text("Sayım Gir", maxLines = 1) }
                Button(onClick = { showTransfer = true }, modifier = Modifier.weight(1f)) { Text("Virman", maxLines = 1) }
            }
        } else Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Kasa & Banka", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.weight(1f))
            OutlinedButton(onClick = { showCount = true }) { Text("Bakiye Sayımı Gir") }
            Spacer(Modifier.width(8.dp))
            Button(onClick = { showTransfer = true }) { Text("Virman Yap") }
        }
    }
    val balanceCards: @Composable () -> Unit = {
        val total = balances.sumOf { it.second }
        val cells = balances.map { (acc, bal) ->
            val cell: @Composable (Modifier) -> Unit = { m ->
                BentoCard(m) {
                    Text("${acc.name} · ${acc.type.label}", color = K.Muted, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                    Spacer(Modifier.height(6.dp))
                    Text(Fmt.money(bal), style = if (compact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall, color = if (bal >= 0) K.Text else K.Red, maxLines = 1)
                }
            }
            cell
        } + listOf<@Composable (Modifier) -> Unit>({ m ->
            BentoCard(m) {
                Text("Toplam", color = K.Muted, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                Text(Fmt.money(total), style = if (compact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall, color = if (total >= 0) K.Green else K.Red, maxLines = 1)
            }
        })
        AdaptiveGrid(cells)
    }
    val projectionCard: @Composable (Modifier) -> Unit = { mod ->
        BentoCard(mod, title = if (compact) "Nakit Projeksiyonu" else "Gün Gün Nakit Projeksiyonu", trailing = {
            ChipRow {
                listOf(7, 15, 30).forEach { h -> KChip(if (compact) "$h" else "$h gün", horizon == h, { horizon = h }) }
            }
        }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(
                    checked = forecast, onCheckedChange = { forecast = it },
                    colors = SwitchDefaults.colors(checkedTrackColor = K.Violet),
                )
                Spacer(Modifier.width(8.dp))
                Text("Tahmini satışları dahil et (son 8 haftanın aynı günü ortalaması)", color = K.Muted, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(8.dp))
            when (projection.level) {
                CashLevel.DANGER -> Badge("Nakit sıkışıklığı: ${TrDate.withDay(projection.firstNegative ?: projection.minDate)} ${Fmt.money(projection.minClosing)}", K.Red)
                CashLevel.WARN -> Badge("En düşük bakiye tamponun altında: ${Fmt.money(projection.minClosing)}", K.Amber)
                CashLevel.OK -> Badge("En düşük: ${TrDate.short(projection.minDate)} ${Fmt.money(projection.minClosing)}", K.Green)
            }
            if (forecast) {
                Spacer(Modifier.height(6.dp))
                Badge("Tahminli en düşük: ${Fmt.money(projection.minWithForecast)}", K.Violet)
            }
            Spacer(Modifier.height(12.dp))
            Legend(listOf("Kesin" to K.Indigo) + if (forecast) listOf("Tahminli" to K.Violet) else emptyList())
            Spacer(Modifier.height(6.dp))
            LineChart(
                projection.days.map { it.closing },
                if (forecast) projection.days.map { it.closingWithForecast } else null,
                height = if (compact) 140.dp else 170.dp,
                threshold = ledger.settings.minCashBuffer,
            )
            Spacer(Modifier.height(12.dp))
            val heads = if (compact) listOf("Gün", "Giriş", "Çıkış", "Kapanış") else listOf("Gün", "Açılış", "Giriş", "Çıkış", "Kapanış")
            Row(Modifier.fillMaxWidth()) {
                heads.forEach { Text(it, color = K.Muted, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f)) }
            }
            Divider()
            val st = if (compact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium
            KList(data = projection.days, key = { it.date.toString() }) { d ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text("${TrDate.short(d.date)} ${TrDate.dayShort(d.date)}", modifier = Modifier.weight(1f), style = st)
                    if (!compact) Text(Fmt.money(d.opening), modifier = Modifier.weight(1f), style = st)
                    val inflow = d.inflow + if (forecast) d.forecastInflow else 0L
                    Text(if (inflow == 0L) "—" else "+" + mny(inflow), color = K.Green, modifier = Modifier.weight(1f), style = st)
                    Text(if (d.outflow == 0L) "—" else "−" + mny(d.outflow), color = K.Red, modifier = Modifier.weight(1f), style = st)
                    val close = if (forecast) d.closingWithForecast else d.closing
                    Text(mny(close), color = if (close < 0) K.Red else K.Text, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f), style = st)
                }
            }
        }
    }
    val receiptsCard: @Composable (Modifier) -> Unit = { mod ->
        BentoCard(mod, title = "Beklenen Tahsilatlar") {
            if (receipts.isEmpty()) EmptyText("Bekleyen POS/Online tahsilatı yok.")
            else {
                Text(Fmt.money(receipts.sumOf { it.net }), color = K.Indigo, style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(8.dp))
            }
            KList(data = receipts, key = { "${it.date}-${it.channel}" }) { r ->
                LabelValue("${TrDate.dayName(r.date)} ${TrDate.short(r.date)} — ${r.channel.label} (${r.count} kayıt)", Fmt.money(r.net), K.Indigo)
            }
        }
    }

    if (compact) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(screenPadding()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            header()
            balanceCards()
            projectionCard(Modifier.fillMaxWidth())
            receiptsCard(Modifier.fillMaxWidth())
            AccountMovements(vm, ledger, today, Modifier.fillMaxWidth())
        }
    } else {
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            header()
            balanceCards()
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                projectionCard(Modifier.weight(0.6f).fillMaxHeight())
                Column(Modifier.weight(0.4f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    receiptsCard(Modifier.fillMaxWidth().weight(1f))
                    AccountMovements(vm, ledger, today, Modifier.fillMaxWidth().weight(1f))
                }
            }
        }
    }
    if (showTransfer) TransferDialog(vm, ledger, today) { showTransfer = false }
    if (showCount) CountDialog(vm, ledger, today) { showCount = false }
}

private sealed interface MoveRow {
    val key: String
    data class Adj(val a: com.finanskokpit.domain.cash.CountAdjustment) : MoveRow { override val key get() = "c-" + a.count.id }
    data class Tr(val t: com.finanskokpit.data.model.Transfer) : MoveRow { override val key get() = "t-" + t.id }
    data class Mv(val i: Int, val m: com.finanskokpit.domain.cash.Movement) : MoveRow { override val key get() = "m-$i" }
}

@Composable
private fun AccountMovements(vm: MainViewModel, ledger: Ledger, today: LocalDate, modifier: Modifier) {
    var accountId by remember { mutableStateOf(ledger.activeAccounts.firstOrNull()?.id) }
    val acc = accountId?.let { ledger.accountById[it] }
    val calc = remember(ledger) { BalanceCalculator(ledger) }
    val rows = remember(ledger, accountId, today) {
        if (acc == null) emptyList() else {
            val adj = calc.adjustments(acc).reversed().map { MoveRow.Adj(it) }
            val tr = ledger.transfers.filter { it.fromAccountId == acc.id || it.toAccountId == acc.id }
                .sortedByDescending { it.date.toEpochDay() }.take(20).map { MoveRow.Tr(it) }
            val mv = calc.movements(acc.id).filter { it.date <= today && it.date >= acc.openingDate }
                .sortedByDescending { it.date.toEpochDay() }.take(100).mapIndexed { i, m -> MoveRow.Mv(i, m) }
            adj + tr + mv
        }
    }
    BentoCard(modifier, title = "Hesap Hareketleri", trailing = {
        ChipRow { ledger.activeAccounts.forEach { a -> KChip(a.name, a.id == accountId, { accountId = a.id }) } }
    }) {
        if (rows.isEmpty()) EmptyText("Hareket yok.")
        KList(data = rows, key = { it.key }) { row ->
            when (row) {
                is MoveRow.Adj -> {
                    val a = row.a
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Sayım ${TrDate.date(a.count.date)}: ${Fmt.money(a.count.countedAmount)}")
                            Text("Hesaplanan ${Fmt.money(a.computedBefore)} → düzeltme ${Fmt.money(a.difference)}", color = K.Muted, style = MaterialTheme.typography.bodySmall)
                        }
                        IconButton(onClick = { vm.deleteEntity(a.count) }) { Icon(Icons.Outlined.Delete, "Sayımı sil", tint = K.Red) }
                    }
                }
                is MoveRow.Tr -> {
                    val t = row.t
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${TrDate.short(t.date)} Virman ${ledger.accountName(t.fromAccountId)} → ${ledger.accountName(t.toAccountId)}", modifier = Modifier.weight(1f))
                        Text(Fmt.money(t.amount))
                        IconButton(onClick = { vm.deleteEntity(t) }) { Icon(Icons.Outlined.Delete, "Virmanı sil", tint = K.Red) }
                    }
                }
                is MoveRow.Mv -> {
                    val m = row.m
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                        Text("${TrDate.short(m.date)}  ${m.label}", modifier = Modifier.weight(1f), color = K.Muted, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                        Text((if (m.amount >= 0) "+" else "") + Fmt.money(m.amount), color = if (m.amount >= 0) K.Green else K.Red, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun TransferDialog(vm: MainViewModel, ledger: Ledger, today: LocalDate, onDismiss: () -> Unit) {
    var date by remember { mutableStateOf(today) }
    var from by remember { mutableStateOf(ledger.activeAccounts.firstOrNull()?.id ?: "") }
    var to by remember { mutableStateOf(ledger.activeAccounts.getOrNull(1)?.id ?: "") }
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    val amountK = NumberParser.parseMoney(amount).valueOrNull()
    FormDialog("Virman (hesaplar arası aktarım)", onDismiss, width = 520.dp, actions = {
        TextButton(onClick = onDismiss) { Text("Vazgeç") }
        Spacer(Modifier.width(8.dp))
        Button(enabled = amountK != null && from.isNotEmpty() && to.isNotEmpty() && from != to, onClick = {
            vm.addTransfer(date, from, to, amountK!!, note); onDismiss()
        }) { Text("Kaydet") }
    }) {
        DateField("Tarih", date, { date = it }, Modifier.fillMaxWidth())
        AccountPicker("Kaynak hesap", ledger, from, { from = it }, Modifier.fillMaxWidth())
        AccountPicker("Hedef hesap", ledger, to, { to = it }, Modifier.fillMaxWidth())
        if (from == to && from.isNotEmpty()) Text("Aynı hesaba virman yapılamaz", color = K.Red)
        AmountField(amount, { amount = it }, "Tutar", Modifier.fillMaxWidth())
        KTextField(note, { note = it }, "Not", Modifier.fillMaxWidth())
    }
}

@Composable
private fun CountDialog(vm: MainViewModel, ledger: Ledger, today: LocalDate, onDismiss: () -> Unit) {
    var date by remember { mutableStateOf(today) }
    var accountId by remember { mutableStateOf(ledger.activeAccounts.firstOrNull()?.id ?: "") }
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    val amountK = NumberParser.parseMoney(amount, allowZero = true, allowNegative = true).valueOrNull()
    val acc: Account? = ledger.accountById[accountId]
    val computed = remember(ledger, accountId, date) { acc?.let { BalanceCalculator(ledger).balance(it, date) } }
    FormDialog("Bakiye Sayımı", onDismiss, width = 520.dp, actions = {
        TextButton(onClick = onDismiss) { Text("Vazgeç") }
        Spacer(Modifier.width(8.dp))
        Button(enabled = amountK != null && acc != null, onClick = { vm.addCount(date, accountId, amountK!!, note); onDismiss() }) { Text("Kaydet") }
    }) {
        Text("Kasayı saydığınızda ya da banka ekstresine baktığınızda gerçek tutarı girin. Fark, bakiye düzeltmesi olarak işlenir.", color = K.Muted, style = MaterialTheme.typography.bodySmall)
        DateField("Tarih", date, { date = it }, Modifier.fillMaxWidth())
        AccountPicker("Hesap", ledger, accountId, { accountId = it }, Modifier.fillMaxWidth())
        AmountField(amount, { amount = it }, "Sayılan tutar", Modifier.fillMaxWidth(), allowZero = true, allowNegative = true)
        computed?.let { c ->
            LabelValue("Hesaplanan bakiye (${TrDate.short(date)} sonu)", Fmt.money(c))
            if (amountK != null) {
                val diff = amountK - c
                LabelValue("Düzeltme", (if (diff > 0) "+" else "") + Fmt.money(diff), if (diff == 0L) K.Green else K.Amber)
            }
        }
        KTextField(note, { note = it }, "Not", Modifier.fillMaxWidth())
    }
}
