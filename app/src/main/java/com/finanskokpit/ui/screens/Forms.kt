@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.finanskokpit.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.finanskokpit.core.money.Fmt
import com.finanskokpit.core.money.NumberParser
import com.finanskokpit.core.money.valueOrNull
import com.finanskokpit.core.text.TurkishNormalizer
import com.finanskokpit.core.time.TrDate
import com.finanskokpit.data.model.Account
import com.finanskokpit.data.model.Category
import com.finanskokpit.data.model.ExpenseEntry
import com.finanskokpit.data.model.IncomeChannel
import com.finanskokpit.data.model.IncomeEntry
import com.finanskokpit.data.model.MeasureUnit
import com.finanskokpit.data.model.Supplier
import com.finanskokpit.domain.Ledger
import com.finanskokpit.domain.calculator.UnitPricing
import com.finanskokpit.domain.cash.Settlement
import com.finanskokpit.ui.MainViewModel
import com.finanskokpit.ui.components.AmountField
import com.finanskokpit.ui.components.AmountKind
import com.finanskokpit.ui.components.Badge
import com.finanskokpit.ui.components.isCompact
import com.finanskokpit.ui.components.DateField
import com.finanskokpit.ui.components.Dropdown
import com.finanskokpit.ui.components.FormDialog
import com.finanskokpit.ui.components.KTextField
import com.finanskokpit.ui.components.LabelValue
import com.finanskokpit.ui.theme.K
import java.time.LocalDate

/** Tedarikçi seçimi: normalize edilmiş adla eşleşme, yoksa yeni oluşturma önerisi. */
data class SupplierChoice(val supplierId: String?, val newName: String?)

@Composable
fun SupplierPicker(
    ledger: Ledger,
    choice: SupplierChoice,
    onChange: (SupplierChoice, Supplier?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by remember { mutableStateOf("") }
    Column(modifier) {
        val selected = choice.supplierId?.let { ledger.supplierById[it] }
        when {
            selected != null -> SelectedChip("Tedarikçi: ${selected.name}") { onChange(SupplierChoice(null, null), null) }
            choice.newName != null -> SelectedChip("Yeni tedarikçi: ${choice.newName}") { onChange(SupplierChoice(null, null), null) }
            else -> {
                KTextField(query, { query = it }, "Tedarikçi (isteğe bağlı)", Modifier.fillMaxWidth())
                val norm = TurkishNormalizer.normalize(query)
                if (norm.isNotEmpty()) {
                    val matches = ledger.activeSuppliers.filter { it.normalizedName.contains(norm) }.take(5)
                    val exact = ledger.activeSuppliers.firstOrNull { it.normalizedName == norm }
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                            .background(K.Raised, RoundedCornerShape(12.dp)),
                    ) {
                        matches.forEach { s ->
                            Text(
                                s.name,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onChange(SupplierChoice(s.id, null), s)
                                        query = ""
                                    }
                                    .padding(12.dp),
                            )
                        }
                        if (exact == null) {
                            Text(
                                "+ \"${query.trim()}\" adında yeni tedarikçi oluştur",
                                color = K.Indigo,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onChange(SupplierChoice(null, query.trim()), null)
                                        query = ""
                                    }
                                    .padding(12.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectedChip(text: String, onClear: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(K.tint(K.Indigo), RoundedCornerShape(12.dp))
            .padding(start = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = K.Indigo, modifier = Modifier.weight(1f))
        IconButton(onClick = onClear) { Icon(Icons.Outlined.Close, contentDescription = "Temizle", tint = K.Indigo) }
    }
}

@Composable
fun CategoryPickers(
    ledger: Ledger,
    categoryId: String?,
    subCategoryId: String?,
    onChange: (String, String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val mains = ledger.mainCategories()
    val subs = categoryId?.let { ledger.subCategories(it) } ?: emptyList()
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Dropdown("Kategori", mains, mains.firstOrNull { it.id == categoryId }, { it.name }, { onChange(it.id, null) }, Modifier.weight(1f))
        if (subs.isNotEmpty()) {
            val opts: List<Category?> = listOf<Category?>(null) + subs
            Dropdown("Alt kategori", opts, subs.firstOrNull { it.id == subCategoryId }, { it?.name ?: "— Yok —" }, { onChange(categoryId!!, it?.id) }, Modifier.weight(1f))
        }
    }
}

@Composable
fun AccountPicker(label: String, ledger: Ledger, accountId: String?, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val opts: List<Account> = ledger.activeAccounts
    val compact = isCompact()
    Dropdown(label, opts, opts.firstOrNull { it.id == accountId } ?: ledger.accountById[accountId ?: ""], { if (compact) it.name else "${it.name} (${it.type.label})" }, { onChange(it.id) }, modifier)
}

@Composable
fun UnitPicker(unit: MeasureUnit?, onChange: (MeasureUnit?) -> Unit, modifier: Modifier = Modifier) {
    val opts: List<MeasureUnit?> = listOf<MeasureUnit?>(null) + MeasureUnit.entries
    Dropdown("Birim", opts, unit, { it?.label ?: "— Yok —" }, onChange, modifier, placeholder = "— Yok —")
}

@Composable
fun UnitPriceHint(ledger: Ledger, selfId: String?, date: LocalDate, createdAt: Long, supplierId: String?, categoryId: String?, subId: String?, amount: Long?, qty: Long?, unit: MeasureUnit?) {
    if (categoryId == null || amount == null || qty == null || unit == null) return
    val info = UnitPricing.info(ledger, selfId, date, createdAt, supplierId, categoryId, subId, amount, qty, unit) ?: return
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Birim fiyat: ${Fmt.money(info.unitPrice)} / ${info.baseUnit.label}", color = K.Muted, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.width(8.dp))
        PriceChangeBadge(info.changeBps)
        info.previousUnitPrice?.let {
            Spacer(Modifier.width(8.dp))
            Text("Önceki: ${Fmt.money(it)} (${info.previousDate?.let { d -> TrDate.short(d) } ?: ""})", color = K.Muted, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
fun PriceChangeBadge(bps: Long?) {
    if (bps == null) return
    when {
        bps >= 100 -> Badge("↑ ${Fmt.percent(bps)} Zam", K.Amber)
        bps <= -100 -> Badge("↓ ${Fmt.percent(-bps)}", K.Green)
    }
}

// ---------------------------------------------------------------- Düzenleme diyalogları

@Composable
fun IncomeEditDialog(vm: MainViewModel, ledger: Ledger, income: IncomeEntry, onDismiss: () -> Unit) {
    var date by remember { mutableStateOf(income.date) }
    var channel by remember { mutableStateOf(income.channel) }
    var amount by remember { mutableStateOf(Fmt.moneyInput(income.grossAmount)) }
    var rate by remember { mutableStateOf(Fmt.rateInput(income.appliedCommissionBps)) }
    var account by remember { mutableStateOf(income.accountId) }
    var note by remember { mutableStateOf(income.note ?: "") }
    val amountK = NumberParser.parseMoney(amount).valueOrNull()
    val rateBps = if (channel.hasCommission) NumberParser.parseRateBps(rate).valueOrNull()?.toInt() else 0
    FormDialog("Geliri düzenle", onDismiss, actions = {
        TextButton(onClick = onDismiss) { Text("Vazgeç") }
        Spacer(Modifier.width(8.dp))
        Button(
            enabled = amountK != null && rateBps != null,
            onClick = {
                vm.updateIncome(income.copy(date = date, channel = channel, grossAmount = amountK!!, appliedCommissionBps = rateBps!!, accountId = account, note = note.ifBlank { null }))
                onDismiss()
            },
        ) { Text("Kaydet") }
    }) {
        DateField("Tarih", date, { date = it }, Modifier.fillMaxWidth())
        Dropdown("Kanal", IncomeChannel.entries, channel, { it.label }, {
            channel = it
            rate = Fmt.rateInput(ledger.settings.commissionBpsFor(it))
        }, Modifier.fillMaxWidth())
        AmountField(amount, { amount = it }, "Brüt tutar", Modifier.fillMaxWidth())
        if (channel.hasCommission) {
            AmountField(rate, { rate = it }, "Komisyon oranı (bu kayıt için)", Modifier.fillMaxWidth(), suffix = "%", kind = AmountKind.RATE, allowZero = true)
        }
        AccountPicker("Hesap", ledger, account, { account = it }, Modifier.fillMaxWidth())
        KTextField(note, { note = it }, "Not", Modifier.fillMaxWidth())
        if (amountK != null && rateBps != null) {
            val com = com.finanskokpit.core.money.MoneyMath.commission(amountK, rateBps)
            LabelValue("Komisyon", Fmt.money(com), K.Violet)
            LabelValue("Net", Fmt.money(amountK - com), K.Green)
            LabelValue("Hesaba geçiş", TrDate.withDay(Settlement.date(channel, date, ledger.settings, ledger.holidays)))
        }
    }
}

@Composable
fun ExpenseEditDialog(vm: MainViewModel, ledger: Ledger, expense: ExpenseEntry, onDismiss: () -> Unit) {
    var date by remember { mutableStateOf(expense.date) }
    var cat by remember { mutableStateOf(expense.categoryId) }
    var sub by remember { mutableStateOf(expense.subCategoryId) }
    var supplier by remember { mutableStateOf(SupplierChoice(expense.supplierId, null)) }
    var amount by remember { mutableStateOf(Fmt.moneyInput(expense.amount)) }
    var qty by remember { mutableStateOf(expense.quantityMilli?.let { Fmt.quantityInput(it) } ?: "") }
    var unit by remember { mutableStateOf(expense.unit) }
    var due by remember { mutableStateOf(expense.dueDate) }
    var note by remember { mutableStateOf(expense.note ?: "") }
    val amountK = NumberParser.parseMoney(amount).valueOrNull()
    val qtyM = if (qty.isBlank()) null else NumberParser.parseQuantityMilli(qty).valueOrNull()
    val qtyInvalid = qty.isNotBlank() && qtyM == null
    FormDialog("Gideri düzenle", onDismiss, actions = {
        TextButton(onClick = onDismiss) { Text("Vazgeç") }
        Spacer(Modifier.width(8.dp))
        Button(
            enabled = amountK != null && !qtyInvalid,
            onClick = {
                vm.updateExpense(
                    expense.copy(
                        date = date, categoryId = cat, subCategoryId = sub, supplierId = supplier.supplierId,
                        amount = amountK!!, quantityMilli = qtyM, unit = if (qtyM == null) null else unit,
                        dueDate = due, note = note.ifBlank { null },
                    ),
                    supplier.newName,
                )
                onDismiss()
            },
        ) { Text("Kaydet") }
    }) {
        DateField("İşlem tarihi", date, { date = it }, Modifier.fillMaxWidth())
        SupplierPicker(ledger, supplier, { c, s ->
            supplier = c
            s?.defaultCategoryId?.let { dc -> if (ledger.categoryById[dc] != null) { cat = dc; sub = null } }
        }, Modifier.fillMaxWidth())
        CategoryPickers(ledger, cat, sub, { c, s -> cat = c; sub = s }, Modifier.fillMaxWidth())
        AmountField(amount, { amount = it }, "Tutar", Modifier.fillMaxWidth(),
            hint = if (expense.paidTotal > 0) "Ödenen: ${Fmt.money(expense.paidTotal)}" else null)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AmountField(qty, { qty = it }, "Miktar", Modifier.weight(1f), suffix = "", kind = AmountKind.QUANTITY)
            UnitPicker(unit, { unit = it }, Modifier.weight(1f))
        }
        UnitPriceHint(ledger, expense.id, date, expense.createdAt, supplier.supplierId, cat, sub, amountK, qtyM, unit)
        DateField("Vade tarihi", due, { due = it }, Modifier.fillMaxWidth(), placeholder = "Vade yok")
        if (due != null) TextButton(onClick = { due = null }) { Text("Vadeyi kaldır") }
        KTextField(note, { note = it }, "Not", Modifier.fillMaxWidth())
    }
}

@Composable
fun PaymentDialog(vm: MainViewModel, ledger: Ledger, expense: ExpenseEntry, today: LocalDate, full: Boolean, onDismiss: () -> Unit) {
    var date by remember { mutableStateOf(if (today > expense.date) today else expense.date) }
    var amount by remember { mutableStateOf(Fmt.moneyInput(expense.remaining)) }
    var account by remember { mutableStateOf(ledger.settings.defaultPaymentAccountId ?: ledger.activeAccounts.firstOrNull()?.id ?: "") }
    var note by remember { mutableStateOf("") }
    val amountK = NumberParser.parseMoney(amount).valueOrNull()
    val over = amountK != null && amountK > expense.remaining
    val title = (expense.supplierId?.let { ledger.supplierName(it) } ?: ledger.categoryName(expense.categoryId))
    FormDialog(if (full) "Tamamını öde — $title" else "Kısmi ödeme — $title", onDismiss, width = 520.dp, actions = {
        TextButton(onClick = onDismiss) { Text("Vazgeç") }
        Spacer(Modifier.width(8.dp))
        Button(
            enabled = amountK != null && !over && account.isNotEmpty(),
            colors = ButtonDefaults.buttonColors(containerColor = K.Green),
            onClick = {
                vm.addPayment(expense, date, amountK!!, account, note)
                onDismiss()
            },
        ) { Text("Ödendi olarak kaydet") }
    }) {
        LabelValue("Tutar", Fmt.money(expense.amount))
        LabelValue("Ödenen", Fmt.money(expense.paidTotal), K.Green)
        LabelValue("Kalan", Fmt.money(expense.remaining), K.Amber)
        DateField("Ödeme tarihi", date, { date = it }, Modifier.fillMaxWidth(), isError = date < expense.date)
        if (!full) AmountField(amount, { amount = it }, "Ödenen tutar", Modifier.fillMaxWidth(),
            hint = if (over) "Kalan borç ${Fmt.money(expense.remaining)}; daha fazla ödenemez" else null)
        AccountPicker("Ödeme hesabı", ledger, account, { account = it }, Modifier.fillMaxWidth())
        KTextField(note, { note = it }, "Not", Modifier.fillMaxWidth())
    }
}
