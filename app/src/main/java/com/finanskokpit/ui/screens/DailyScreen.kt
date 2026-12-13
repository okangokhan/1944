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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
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
import com.finanskokpit.core.money.NumberParser
import com.finanskokpit.core.money.ParseResult
import com.finanskokpit.core.money.valueOrNull
import com.finanskokpit.core.time.TrDate
import com.finanskokpit.data.model.ExpenseEntry
import com.finanskokpit.data.model.IncomeChannel
import com.finanskokpit.data.model.IncomeEntry
import com.finanskokpit.data.model.MeasureUnit
import com.finanskokpit.data.model.PaymentStatus
import com.finanskokpit.domain.Ledger
import com.finanskokpit.domain.calculator.UnitPricing
import com.finanskokpit.domain.cash.Settlement
import com.finanskokpit.ui.ExpenseDraft
import com.finanskokpit.ui.MainViewModel
import com.finanskokpit.ui.PayMode
import com.finanskokpit.ui.components.AmountField
import com.finanskokpit.ui.components.AmountKind
import com.finanskokpit.ui.components.Badge
import com.finanskokpit.ui.components.AdaptiveGrid
import com.finanskokpit.ui.components.KList
import com.finanskokpit.ui.components.isCompact
import com.finanskokpit.ui.components.screenPadding
import com.finanskokpit.ui.components.BentoCard
import com.finanskokpit.ui.components.ChipRow
import com.finanskokpit.ui.components.DateField
import com.finanskokpit.ui.components.DaySelector
import com.finanskokpit.ui.components.Divider
import com.finanskokpit.ui.components.EmptyText
import com.finanskokpit.ui.components.KChip
import com.finanskokpit.ui.components.KTextField
import com.finanskokpit.ui.components.LabelValue
import com.finanskokpit.ui.theme.K

@Composable
fun DailyScreen(vm: MainViewModel, ledger: Ledger) {
    val day by vm.selectedDay.collectAsStateWithLifecycle()
    val today by vm.today.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(0) }

    if (isCompact()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(screenPadding()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Günlük Akış", style = MaterialTheme.typography.titleLarge)
            Row(verticalAlignment = Alignment.CenterVertically) {
                DaySelector(day) { vm.selectedDay.value = it }
                if (day != today) androidx.compose.material3.TextButton(onClick = { vm.selectedDay.value = today }) { Text("Bugün") }
            }
            ChipRow {
                KChip("Gelir", tab == 0, { tab = 0 }, K.Green)
                KChip("Gider", tab == 1, { tab = 1 }, K.Red)
                KChip("Hareketler", tab == 2, { tab = 2 })
            }
            when (tab) {
                0 -> BentoCard(Modifier.fillMaxWidth()) { IncomeForm(vm, ledger, day) }
                1 -> BentoCard(Modifier.fillMaxWidth()) { ExpenseForm(vm, ledger, day) }
                else -> DayMovements(vm, ledger, day, today, Modifier.fillMaxWidth())
            }
        }
        return
    }
    Column(Modifier.fillMaxSize().padding(24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Günlük Akış", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.width(24.dp))
            DaySelector(day) { vm.selectedDay.value = it }
            if (day != today) {
                Spacer(Modifier.width(8.dp))
                androidx.compose.material3.TextButton(onClick = { vm.selectedDay.value = today }) { Text("Bugün") }
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            BentoCard(Modifier.weight(0.45f).fillMaxHeight()) {
                ChipRow {
                    KChip("Gelir", tab == 0, { tab = 0 }, K.Green)
                    KChip("Gider", tab == 1, { tab = 1 }, K.Red)
                }
                Spacer(Modifier.height(12.dp))
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (tab == 1) ExpenseForm(vm, ledger, day) else IncomeForm(vm, ledger, day)
                }
            }
            DayMovements(vm, ledger, day, today, Modifier.weight(0.55f).fillMaxHeight())
        }
    }
}

@Composable
private fun IncomeForm(vm: MainViewModel, ledger: Ledger, day: java.time.LocalDate) {
    val amounts = remember { mutableStateMapOf<IncomeChannel, String>() }
    val accounts = remember { mutableStateMapOf<IncomeChannel, String>() }
    var note by remember { mutableStateOf("") }
    val s = ledger.settings

    IncomeChannel.entries.forEach { ch ->
        val text = amounts[ch] ?: ""
        val acc = accounts[ch] ?: s.defaultIncomeAccounts[ch] ?: ledger.activeAccounts.firstOrNull()?.id ?: ""
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val parsed = if (text.isBlank()) null else NumberParser.parseMoney(text).valueOrNull()
            val bps = s.commissionBpsFor(ch)
            val hint = if (parsed != null && ch.hasCommission) {
                val com = MoneyMath.commission(parsed, bps)
                "Komisyon ${Fmt.money(com)} (${Fmt.rate(bps)}) · Net ${Fmt.money(parsed - com)} · ${TrDate.dayName(Settlement.date(ch, day, s, ledger.holidays))} ${TrDate.short(Settlement.date(ch, day, s, ledger.holidays))}'de hesapta"
            } else null
            AmountField(text, { amounts[ch] = it }, ch.label, Modifier.weight(1f), hint = hint)
            AccountPicker("Hesap", ledger, acc, { accounts[ch] = it }, Modifier.width(if (isCompact()) 132.dp else 170.dp).padding(top = 6.dp))
        }
    }
    KTextField(note, { note = it }, "Not (isteğe bağlı)", Modifier.fillMaxWidth())
    Spacer(Modifier.height(12.dp))

    val entries = IncomeChannel.entries.mapNotNull { ch ->
        val t = amounts[ch] ?: ""
        if (t.isBlank()) null else Triple(ch, NumberParser.parseMoney(t), accounts[ch] ?: s.defaultIncomeAccounts[ch] ?: ledger.activeAccounts.firstOrNull()?.id ?: "")
    }
    val hasError = entries.any { it.second is ParseResult.Error || it.third.isEmpty() }
    val total = entries.sumOf { it.second.valueOrNull() ?: 0L }
    if (total > 0) LabelValue("Toplam brüt", Fmt.money(total))
    Button(
        enabled = entries.isNotEmpty() && !hasError,
        onClick = {
            vm.addIncomes(day, entries.map { Triple(it.first, it.second.valueOrNull()!!, it.third) }, note)
            amounts.clear()
            note = ""
        },
        modifier = Modifier.fillMaxWidth(),
    ) { Text("Gelirleri Kaydet") }
}

@Composable
private fun ExpenseForm(vm: MainViewModel, ledger: Ledger, day: java.time.LocalDate) {
    var supplier by remember { mutableStateOf(SupplierChoice(null, null)) }
    var cat by remember { mutableStateOf<String?>(null) }
    var sub by remember { mutableStateOf<String?>(null) }
    var amount by remember { mutableStateOf("") }
    var qty by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf<MeasureUnit?>(null) }
    var mode by remember { mutableStateOf(PayMode.PAID) }
    var paidNow by remember { mutableStateOf("") }
    var account by remember { mutableStateOf(ledger.settings.defaultPaymentAccountId ?: ledger.activeAccounts.firstOrNull()?.id ?: "") }
    var due by remember { mutableStateOf<java.time.LocalDate?>(null) }
    var note by remember { mutableStateOf("") }

    val amountK = if (amount.isBlank()) null else NumberParser.parseMoney(amount).valueOrNull()
    val qtyM = if (qty.isBlank()) null else NumberParser.parseQuantityMilli(qty).valueOrNull()
    val paidK = if (paidNow.isBlank()) null else NumberParser.parseMoney(paidNow).valueOrNull()

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SupplierPicker(ledger, supplier, { c, s ->
            supplier = c
            s?.defaultCategoryId?.let { dc -> if (ledger.categoryById[dc]?.let { it.deletedAt == null && !it.isArchived } == true) { cat = dc; sub = null } }
        }, Modifier.fillMaxWidth())
        CategoryPickers(ledger, cat, sub, { c, s -> cat = c; sub = s }, Modifier.fillMaxWidth())
        AmountField(amount, { amount = it }, "Tutar", Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AmountField(qty, { qty = it }, "Miktar (isteğe bağlı)", Modifier.weight(1f), suffix = "", kind = AmountKind.QUANTITY)
            UnitPicker(unit, { unit = it }, Modifier.weight(1f).padding(top = 6.dp))
        }
        UnitPriceHint(ledger, null, day, Long.MAX_VALUE, supplier.supplierId, cat, sub, amountK, qtyM, unit)
        ChipRow {
            PayMode.entries.forEach { m -> KChip(m.label, mode == m, { mode = m }, if (m == PayMode.PAID) K.Green else K.Amber) }
        }
        if (mode == PayMode.PARTIAL) {
            AmountField(paidNow, { paidNow = it }, "Peşin ödenen tutar", Modifier.fillMaxWidth(),
                hint = if (amountK != null && paidK != null && paidK < amountK) "Kalan: ${Fmt.money(amountK - paidK)}" else null)
        }
        if (mode != PayMode.DUE) {
            AccountPicker("Ödeme hesabı", ledger, account, { account = it }, Modifier.fillMaxWidth())
        }
        if (mode != PayMode.PAID) {
            DateField("Vade tarihi", due, { due = it }, Modifier.fillMaxWidth(), isError = due != null && due!! < day)
        }
        KTextField(note, { note = it }, "Not (isteğe bağlı)", Modifier.fillMaxWidth())

        val draft = if (cat != null && amountK != null) ExpenseDraft(
            date = day, categoryId = cat!!, subCategoryId = sub, supplierId = supplier.supplierId, newSupplierName = supplier.newName,
            amount = amountK, quantityMilli = qtyM, unit = if (qtyM == null) null else unit, mode = mode,
            paidNow = paidK ?: 0L, accountId = account, dueDate = due, note = note,
        ) else null
        val qtyErr = (qty.isNotBlank() && qtyM == null) || (qtyM != null && unit == null)
        val error = when {
            cat == null -> "Kategori seçin"
            amountK == null -> "Geçerli bir tutar girin"
            qtyErr -> "Miktar için birim seçin"
            else -> draft?.let { vm.validateDraft(it) }
        }
        if (error != null && (amount.isNotBlank() || cat != null)) Text(error, color = K.Amber, style = MaterialTheme.typography.bodySmall)
        Button(
            enabled = draft != null && error == null,
            onClick = {
                vm.addExpense(draft!!) {
                    supplier = SupplierChoice(null, null); amount = ""; qty = ""; unit = null; paidNow = ""; due = null; note = ""
                    mode = PayMode.PAID
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Gideri Kaydet") }
    }
}

@Composable
private fun DayMovements(vm: MainViewModel, ledger: Ledger, day: java.time.LocalDate, today: java.time.LocalDate, modifier: Modifier) {
    val incomes = remember(ledger, day) { ledger.incomes.filter { it.date == day }.sortedBy { it.createdAt } }
    val expenses = remember(ledger, day) { ledger.expenses.filter { it.date == day }.sortedBy { it.createdAt } }
    var editIncome by remember { mutableStateOf<IncomeEntry?>(null) }
    var editExpense by remember { mutableStateOf<ExpenseEntry?>(null) }
    val gross = incomes.sumOf { it.grossAmount }
    val net = incomes.sumOf { Ledger.net(it) }
    val exp = expenses.sumOf { it.amount }

    BentoCard(modifier, title = "${TrDate.withDay(day)} hareketleri") {
        AdaptiveGrid(listOf<@Composable (Modifier) -> Unit>(
            { m -> Column(m) { Text("Brüt", color = K.Muted, style = MaterialTheme.typography.bodySmall); Text(Fmt.money(gross), style = MaterialTheme.typography.titleMedium) } },
            { m -> Column(m) { Text("Net", color = K.Muted, style = MaterialTheme.typography.bodySmall); Text(Fmt.money(net), style = MaterialTheme.typography.titleMedium, color = K.Green) } },
            { m -> Column(m) { Text("Gider", color = K.Muted, style = MaterialTheme.typography.bodySmall); Text(Fmt.money(exp), style = MaterialTheme.typography.titleMedium, color = K.Red) } },
            { m -> Column(m) { Text("Gün sonucu", color = K.Muted, style = MaterialTheme.typography.bodySmall); Text(Fmt.money(net - exp), style = MaterialTheme.typography.titleMedium, color = if (net - exp >= 0) K.Green else K.Red) } },
        ))
        Spacer(Modifier.height(12.dp))
        Divider()
        if (incomes.isEmpty() && expenses.isEmpty()) EmptyText("Bu güne ait kayıt yok.")
        KList(data = incomes + expenses, key = { it.id }, modifier = Modifier.fillMaxWidth()) { any ->
            if (any is IncomeEntry) {
                val i = any
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Badge(i.channel.label, if (i.channel.hasCommission) K.Indigo else K.Green)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(Fmt.money(i.grossAmount), fontWeight = FontWeight.SemiBold)
                        val sub = buildString {
                            if (i.channel.hasCommission) append("Komisyon ${Fmt.money(Ledger.commission(i))} · Net ${Fmt.money(Ledger.net(i))} · ")
                            append(ledger.accountName(i.accountId))
                            if (ledger.settlementDate(i) != i.date) append(" · ${TrDate.short(ledger.settlementDate(i))} tahsil")
                            i.note?.let { append(" · $it") }
                        }
                        Text(sub, color = K.Muted, style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton(onClick = { editIncome = i }) { Icon(Icons.Outlined.Edit, "Düzenle", tint = K.Muted) }
                    IconButton(onClick = { vm.deleteEntity(i) }) { Icon(Icons.Outlined.Delete, "Sil", tint = K.Red) }
                }
            } else if (any is ExpenseEntry) {
                val e = any
                val up = remember(ledger, e) { UnitPricing.infoFor(ledger, e) }
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    val (label, color) = when {
                        e.isOverdue(today) -> "Vadesi Geçti" to K.Red
                        e.status == PaymentStatus.ODENDI -> "Ödendi" to K.Green
                        e.status == PaymentStatus.KISMI -> "Kısmi" to K.Amber
                        else -> "Vadeli" to K.Amber
                    }
                    Badge(label, color)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${e.supplierId?.let { ledger.supplierName(it) + " · " } ?: ""}${ledger.categoryName(e.categoryId)}${e.subCategoryId?.let { " / " + ledger.categoryName(it) } ?: ""}",
                                fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.width(8.dp))
                            PriceChangeBadge(up?.changeBps)
                        }
                        val sub = buildString {
                            append(Fmt.money(e.amount))
                            if (e.status != PaymentStatus.ODENDI) append(" · Kalan ${Fmt.money(e.remaining)} · Vade ${e.dueDate?.let { TrDate.date(it) } ?: "-"}")
                            if (e.quantityMilli != null && e.unit != null) append(" · ${Fmt.quantity(e.quantityMilli)} ${e.unit.label}")
                            up?.let { append(" · ${Fmt.money(it.unitPrice)}/${it.baseUnit.label}") }
                            e.note?.let { append(" · $it") }
                        }
                        Text(sub, color = K.Muted, style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton(onClick = { editExpense = e }) { Icon(Icons.Outlined.Edit, "Düzenle", tint = K.Muted) }
                    IconButton(onClick = { vm.deleteEntity(e) }) { Icon(Icons.Outlined.Delete, "Sil", tint = K.Red) }
                }
            }
        }
    }
    editIncome?.let { IncomeEditDialog(vm, ledger, it) { editIncome = null } }
    editExpense?.let { ExpenseEditDialog(vm, ledger, it) { editExpense = null } }
}
