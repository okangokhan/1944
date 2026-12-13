@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.finanskokpit.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.finanskokpit.BuildConfig
import com.finanskokpit.core.money.Fmt
import com.finanskokpit.core.money.NumberParser
import com.finanskokpit.core.money.valueOrNull
import com.finanskokpit.core.time.TrDate
import com.finanskokpit.data.local.AppJson
import com.finanskokpit.data.model.Account
import com.finanskokpit.data.model.AccountType
import com.finanskokpit.data.model.BalanceCount
import com.finanskokpit.data.model.Category
import com.finanskokpit.data.model.ChangeLogEntry
import com.finanskokpit.data.model.CostGroup
import com.finanskokpit.data.model.Entity
import com.finanskokpit.data.model.EntityType
import com.finanskokpit.data.model.ExpenseEntry
import com.finanskokpit.data.model.IncomeEntry
import com.finanskokpit.data.model.RecurringRule
import com.finanskokpit.data.model.Supplier
import com.finanskokpit.data.model.Transfer
import com.finanskokpit.domain.DemoData
import com.finanskokpit.domain.IntegrityChecker
import com.finanskokpit.domain.Ledger
import com.finanskokpit.notification.Notifications
import com.finanskokpit.ui.MainViewModel
import com.finanskokpit.ui.components.AmountField
import com.finanskokpit.ui.components.AmountKind
import com.finanskokpit.ui.components.Badge
import com.finanskokpit.ui.components.isCompact
import com.finanskokpit.ui.components.screenPadding
import com.finanskokpit.ui.components.BentoCard
import com.finanskokpit.ui.components.ChipRow
import com.finanskokpit.ui.components.ConfirmDialog
import com.finanskokpit.ui.components.DateField
import com.finanskokpit.ui.components.Divider
import com.finanskokpit.ui.components.Dropdown
import com.finanskokpit.ui.components.EmptyText
import com.finanskokpit.ui.components.FormDialog
import com.finanskokpit.ui.components.KChip
import com.finanskokpit.ui.components.KTextField
import com.finanskokpit.ui.components.LabelValue
import com.finanskokpit.ui.theme.K
import java.time.LocalDate
import java.time.YearMonth

private enum class Section(val label: String) {
    RATES("Oranlar & Tahsilat"),
    ACCOUNTS("Hesaplar"),
    CATEGORIES("Kategoriler"),
    SUPPLIERS("Tedarikçiler"),
    RULES("Sabit Gider Kuralları"),
    NOTIFICATIONS("Bildirimler"),
    BACKUP("Yedekleme"),
    HISTORY("Değişiklik Geçmişi"),
    TRASH("Çöp Kutusu"),
    HEALTH("Veri Sağlığı"),
    DEMO("Demo Verisi"),
}

@Composable
fun SettingsScreen(vm: MainViewModel, ledger: Ledger) {
    val status by vm.status.collectAsStateWithLifecycle()
    var section by rememberSaveable { mutableStateOf(if (status.readOnly) Section.HEALTH else Section.RATES) }
    var compactSection by rememberSaveable { mutableStateOf<Section?>(if (status.readOnly) Section.HEALTH else null) }
    if (isCompact()) {
        BackHandler(enabled = compactSection != null) { compactSection = null }
        val opened = compactSection
        Column(Modifier.fillMaxSize().padding(screenPadding()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (opened == null) {
                Text("Ayarlar", style = MaterialTheme.typography.titleLarge)
                BentoCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Section.entries.forEach { s ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { compactSection = s }
                                    .padding(horizontal = 8.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(s.label, modifier = Modifier.weight(1f))
                                if (s == Section.HEALTH && (status.problems.isNotEmpty() || status.readOnly)) Badge("!", K.Red)
                                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = K.Muted)
                            }
                            Divider()
                        }
                        Spacer(Modifier.height(12.dp))
                        Text("Sürüm ${BuildConfig.VERSION_NAME}", color = K.Muted, style = MaterialTheme.typography.bodySmall)
                    }
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { compactSection = null }) {
                        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = "Geri", tint = K.Text)
                    }
                    Text(opened.label, style = MaterialTheme.typography.titleLarge)
                }
                Column(Modifier.fillMaxWidth().weight(1f)) { SectionContent(opened, vm, ledger) }
            }
        }
        return
    }
    Row(Modifier.fillMaxSize().padding(24.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        BentoCard(Modifier.width(260.dp).fillMaxHeight()) {
            Text("Ayarlar", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(12.dp))
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Section.entries.forEach { s ->
                    val sel = s == section
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(if (sel) K.tint(K.Indigo) else K.Surface, RoundedCornerShape(12.dp))
                            .clickable { section = s }
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(s.label, color = if (sel) K.Indigo else K.Text, modifier = Modifier.weight(1f))
                        if (s == Section.HEALTH && (status.problems.isNotEmpty() || status.readOnly)) Badge("!", K.Red)
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text("Sürüm ${BuildConfig.VERSION_NAME}", color = K.Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
        Column(Modifier.weight(1f).fillMaxHeight()) { SectionContent(section, vm, ledger) }
    }
}

@Composable
private fun SectionContent(section: Section, vm: MainViewModel, ledger: Ledger) {
    when (section) {
        Section.RATES -> RatesSection(vm, ledger)
        Section.ACCOUNTS -> AccountsSection(vm, ledger)
        Section.CATEGORIES -> CategoriesSection(vm, ledger)
        Section.SUPPLIERS -> SuppliersSection(vm, ledger)
        Section.RULES -> RulesSection(vm, ledger)
        Section.NOTIFICATIONS -> NotificationsSection(vm, ledger)
        Section.BACKUP -> BackupSection(vm)
        Section.HISTORY -> HistorySection(vm, ledger)
        Section.TRASH -> TrashSection(vm, ledger)
        Section.HEALTH -> HealthSection(vm, ledger)
        Section.DEMO -> DemoSection(vm)
    }
}

// ---------------------------------------------------------------- Oranlar

@Composable
private fun RatesSection(vm: MainViewModel, ledger: Ledger) {
    val s = ledger.settings
    var pos by remember(s) { mutableStateOf(Fmt.rateInput(s.posCommissionBps)) }
    var online by remember(s) { mutableStateOf(Fmt.rateInput(s.onlineCommissionBps)) }
    var posDays by remember(s) { mutableStateOf(s.posSettlementDays.toString()) }
    var posBiz by remember(s) { mutableStateOf(s.posBusinessDaysOnly) }
    var lag by remember(s) { mutableStateOf(s.onlineSettlementLagDays.toString()) }
    var buffer by remember(s) { mutableStateOf(Fmt.moneyInput(s.minCashBuffer)) }
    var holidays by remember(s) { mutableStateOf(s.holidays.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.sortedBy { it.toEpochDay() }) }
    var newHoliday by remember { mutableStateOf<LocalDate?>(null) }
    var defaultPay by remember(s) { mutableStateOf(s.defaultPaymentAccountId) }
    var incomeAcc by remember(s) { mutableStateOf(s.defaultIncomeAccounts) }

    val posBps = NumberParser.parseRateBps(pos).valueOrNull()?.toInt()
    val onlineBps = NumberParser.parseRateBps(online).valueOrNull()?.toInt()
    val posD = posDays.toIntOrNull()?.takeIf { it in 0..30 }
    val lagD = lag.toIntOrNull()?.takeIf { it in 0..30 }
    val bufK = if (buffer.isBlank()) 0L else NumberParser.parseMoney(buffer, allowZero = true).valueOrNull()
    val valid = posBps != null && onlineBps != null && posD != null && lagD != null && bufK != null

    BentoCard(Modifier.fillMaxSize(), title = "Oranlar & Tahsilat") {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Oran değişikliği yalnızca yeni kayıtlara uygulanır; geçmiş kayıtların komisyonu değişmez.", color = K.Muted, style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AmountField(pos, { pos = it }, "POS komisyon oranı", Modifier.weight(1f), suffix = "%", kind = AmountKind.RATE, allowZero = true)
                AmountField(online, { online = it }, "Online komisyon oranı", Modifier.weight(1f), suffix = "%", kind = AmountKind.RATE, allowZero = true)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                AmountField(posDays, { posDays = it.filter { c -> c.isDigit() } }, "POS hesaba geçiş (gün)", Modifier.weight(1f), suffix = "gün", kind = AmountKind.INTEGER)
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Switch(posBiz, { posBiz = it })
                    Spacer(Modifier.width(8.dp))
                    Text("Yalnızca iş günü say (hafta sonu ve tatil atlanır)")
                }
            }
            AmountField(lag, { lag = it.filter { c -> c.isDigit() } }, "Online vadesi dolma gecikmesi (gün)", Modifier.fillMaxWidth(), suffix = "gün", kind = AmountKind.INTEGER,
                hint = "Pzt–Çar vadesi dolan → Perşembe, Per–Paz → Pazartesi ödenir")
            AmountField(buffer, { buffer = it }, "Minimum nakit tamponu (uyarı eşiği)", Modifier.fillMaxWidth(), allowZero = true)
            Divider()
            Text("Varsayılan hesaplar", style = MaterialTheme.typography.titleMedium)
            com.finanskokpit.data.model.IncomeChannel.entries.forEach { ch ->
                AccountPicker("${ch.label} gelirleri", ledger, incomeAcc[ch], { incomeAcc = incomeAcc + (ch to it) }, Modifier.fillMaxWidth())
            }
            AccountPicker("Gider ödemeleri", ledger, defaultPay, { defaultPay = it }, Modifier.fillMaxWidth())
            Divider()
            Text("Resmî tatiller (tahsilatlar sonraki iş gününe kayar)", style = MaterialTheme.typography.titleMedium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                DateField(null, newHoliday, { newHoliday = it }, placeholder = "Tatil günü seçin")
                Spacer(Modifier.width(8.dp))
                OutlinedButton(enabled = newHoliday != null, onClick = {
                    newHoliday?.let { if (it !in holidays) holidays = (holidays + it).sortedBy { d -> d.toEpochDay() } }
                    newHoliday = null
                }) { Text("Ekle") }
            }
            holidays.forEach { h ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(TrDate.withDay(h), modifier = Modifier.weight(1f))
                    IconButton(onClick = { holidays = holidays - h }) { Icon(Icons.Outlined.Delete, "Kaldır", tint = K.Red) }
                }
            }
            Button(enabled = valid, onClick = {
                vm.updateSettings(
                    s.copy(
                        posCommissionBps = posBps!!, onlineCommissionBps = onlineBps!!, posSettlementDays = posD!!,
                        posBusinessDaysOnly = posBiz, onlineSettlementLagDays = lagD!!, minCashBuffer = bufK!!,
                        holidays = holidays.map { it.toString() }, defaultPaymentAccountId = defaultPay, defaultIncomeAccounts = incomeAcc,
                    ),
                )
            }) { Text("Kaydet") }
        }
    }
}

// ---------------------------------------------------------------- Hesaplar

@Composable
private fun AccountsSection(vm: MainViewModel, ledger: Ledger) {
    var editing by remember { mutableStateOf<Account?>(null) }
    var creating by remember { mutableStateOf(false) }
    BentoCard(Modifier.fillMaxSize(), title = "Hesaplar (Kasa & Banka)", trailing = { Button(onClick = { creating = true }) { Text("Yeni hesap") } }) {
        LazyColumn {
            items(ledger.accounts, key = { it.id }) { a ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(a.name + if (a.isArchived) " (arşivde)" else "", fontWeight = FontWeight.SemiBold)
                        Text("${a.type.label} · Açılış ${Fmt.money(a.openingBalance)} (${TrDate.date(a.openingDate)})", color = K.Muted, style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton(onClick = { editing = a }) { Icon(Icons.Outlined.Edit, "Düzenle", tint = K.Muted) }
                    IconButton(onClick = { vm.setAccountArchived(a, !a.isArchived) }) {
                        Icon(if (a.isArchived) Icons.Outlined.Unarchive else Icons.Outlined.Archive, "Arşiv", tint = K.Muted)
                    }
                }
                Divider()
            }
        }
    }
    if (creating || editing != null) AccountDialog(vm, editing) { creating = false; editing = null }
}

@Composable
private fun AccountDialog(vm: MainViewModel, a: Account?, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(a?.name ?: "") }
    var type by remember { mutableStateOf(a?.type ?: AccountType.BANKA) }
    var opening by remember { mutableStateOf(a?.let { Fmt.moneyInput(it.openingBalance) } ?: "0") }
    var date by remember { mutableStateOf(a?.openingDate ?: LocalDate.now()) }
    val openingK = NumberParser.parseMoney(opening, allowZero = true, allowNegative = true).valueOrNull()
    FormDialog(if (a == null) "Yeni hesap" else "Hesabı düzenle", onDismiss, width = 520.dp, actions = {
        TextButton(onClick = onDismiss) { Text("Vazgeç") }
        Button(enabled = name.isNotBlank() && openingK != null, onClick = { vm.saveAccount(a, name, type, openingK!!, date); onDismiss() }) { Text("Kaydet") }
    }) {
        KTextField(name, { name = it }, "Hesap adı", Modifier.fillMaxWidth())
        Dropdown("Tür", AccountType.entries, type, { it.label }, { type = it }, Modifier.fillMaxWidth())
        AmountField(opening, { opening = it }, "Açılış bakiyesi", Modifier.fillMaxWidth(), allowZero = true, allowNegative = true)
        DateField("Açılış tarihi", date, { date = it }, Modifier.fillMaxWidth())
        Text("Açılış tarihinden önceki hareketler bu hesabın bakiyesine dahil edilmez.", color = K.Muted, style = MaterialTheme.typography.bodySmall)
    }
}

// ---------------------------------------------------------------- Kategoriler

@Composable
private fun CategoriesSection(vm: MainViewModel, ledger: Ledger) {
    var editing by remember { mutableStateOf<Category?>(null) }
    var creatingParent by remember { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }
    val mains = ledger.categories.filter { it.parentId == null }.sortedBy { it.name }
    BentoCard(Modifier.fillMaxSize(), title = "Kategoriler", trailing = { Button(onClick = { creatingParent = null; creating = true }) { Text("Yeni ana kategori") } }) {
        LazyColumn {
            mains.forEach { m ->
                item(key = m.id) {
                    CategoryRow(vm, m, false, { editing = m }) { creatingParent = m.id; creating = true }
                }
                ledger.categories.filter { it.parentId == m.id }.sortedBy { it.name }.forEach { sc ->
                    item(key = sc.id) { CategoryRow(vm, sc, true, { editing = sc }, null) }
                }
            }
        }
    }
    if (creating || editing != null) CategoryDialog(vm, ledger, editing, if (editing == null) creatingParent else editing?.parentId) {
        creating = false; editing = null
    }
}

@Composable
private fun CategoryRow(vm: MainViewModel, c: Category, isSub: Boolean, onEdit: () -> Unit, onAddSub: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().padding(start = if (isSub) 32.dp else 0.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text((if (isSub) "└ " else "") + c.name + if (c.isArchived) " (arşivde)" else "", fontWeight = if (isSub) FontWeight.Normal else FontWeight.SemiBold)
            Text("${c.costGroup.label} · ${if (c.isFixedCost) "Sabit gider" else "Değişken gider"}", color = K.Muted, style = MaterialTheme.typography.bodySmall)
        }
        if (onAddSub != null) TextButton(onClick = onAddSub) { Text("+ Alt kategori") }
        IconButton(onClick = onEdit) { Icon(Icons.Outlined.Edit, "Düzenle", tint = K.Muted) }
        IconButton(onClick = { vm.setCategoryArchived(c, !c.isArchived) }) {
            Icon(if (c.isArchived) Icons.Outlined.Unarchive else Icons.Outlined.Archive, "Arşiv", tint = K.Muted)
        }
    }
}

@Composable
private fun CategoryDialog(vm: MainViewModel, ledger: Ledger, c: Category?, parentId: String?, onDismiss: () -> Unit) {
    val parent = parentId?.let { ledger.categoryById[it] }
    var name by remember { mutableStateOf(c?.name ?: "") }
    var fixed by remember { mutableStateOf(c?.isFixedCost ?: parent?.isFixedCost ?: false) }
    var group by remember { mutableStateOf(c?.costGroup ?: parent?.costGroup ?: CostGroup.DIGER) }
    FormDialog(if (c == null) (if (parent != null) "${parent.name} altına alt kategori" else "Yeni kategori") else "Kategoriyi düzenle", onDismiss, width = 520.dp, actions = {
        TextButton(onClick = onDismiss) { Text("Vazgeç") }
        Button(enabled = name.isNotBlank(), onClick = { vm.saveCategory(c, name, parentId, fixed, group); onDismiss() }) { Text("Kaydet") }
    }) {
        KTextField(name, { name = it }, "Ad", Modifier.fillMaxWidth())
        Dropdown("Maliyet grubu", CostGroup.entries, group, { it.label }, { group = it }, Modifier.fillMaxWidth())
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(fixed, { fixed = it })
            Spacer(Modifier.width(8.dp))
            Text(if (fixed) "Sabit gider (başabaş hesabında sabit)" else "Değişken gider (başabaş hesabında değişken)")
        }
    }
}

// ---------------------------------------------------------------- Tedarikçiler

@Composable
private fun SuppliersSection(vm: MainViewModel, ledger: Ledger) {
    var editing by remember { mutableStateOf<Supplier?>(null) }
    var creating by remember { mutableStateOf(false) }
    var merging by remember { mutableStateOf<Supplier?>(null) }
    val counts = remember(ledger) { ledger.expenses.groupingBy { it.supplierId }.eachCount() }
    BentoCard(Modifier.fillMaxSize(), title = "Tedarikçiler", trailing = { Button(onClick = { creating = true }) { Text("Yeni tedarikçi") } }) {
        Text("Adlar Türkçe karakter ve büyük/küçük harf farkı gözetmeden karşılaştırılır: \"Sütaş\" ile \"sutas\" aynı tedarikçidir.", color = K.Muted, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(8.dp))
        LazyColumn {
            items(ledger.suppliers.sortedWith(compareBy({ it.isArchived }, { it.normalizedName })), key = { it.id }) { s ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.name + if (s.isArchived) " (arşivde)" else "", fontWeight = FontWeight.SemiBold)
                        Text("${counts[s.id] ?: 0} gider · Varsayılan kategori: ${ledger.categoryName(s.defaultCategoryId)}", color = K.Muted, style = MaterialTheme.typography.bodySmall)
                    }
                    if (!s.isArchived) TextButton(onClick = { merging = s }) { Text("Birleştir") }
                    IconButton(onClick = { editing = s }) { Icon(Icons.Outlined.Edit, "Düzenle", tint = K.Muted) }
                    IconButton(onClick = { vm.setSupplierArchived(s, !s.isArchived) }) {
                        Icon(if (s.isArchived) Icons.Outlined.Unarchive else Icons.Outlined.Archive, "Arşiv", tint = K.Muted)
                    }
                }
                Divider()
            }
        }
    }
    if (creating || editing != null) SupplierDialog(vm, ledger, editing) { creating = false; editing = null }
    merging?.let { src -> MergeDialog(vm, ledger, src) { merging = null } }
}

@Composable
private fun SupplierDialog(vm: MainViewModel, ledger: Ledger, s: Supplier?, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(s?.name ?: "") }
    var cat by remember { mutableStateOf(s?.defaultCategoryId) }
    var note by remember { mutableStateOf(s?.note ?: "") }
    val norm = com.finanskokpit.core.text.TurkishNormalizer.normalize(name)
    val clash = ledger.suppliers.firstOrNull { !it.isArchived && it.normalizedName == norm && it.id != s?.id && norm.isNotEmpty() }
    FormDialog(if (s == null) "Yeni tedarikçi" else "Tedarikçiyi düzenle", onDismiss, width = 520.dp, actions = {
        TextButton(onClick = onDismiss) { Text("Vazgeç") }
        Button(enabled = name.isNotBlank() && clash == null, onClick = { vm.saveSupplier(s, name, cat, note.ifBlank { null }); onDismiss() }) { Text("Kaydet") }
    }) {
        KTextField(name, { name = it }, "Ad", Modifier.fillMaxWidth())
        if (clash != null) Text("'${clash.name}' zaten kayıtlı", color = K.Red)
        val cats: List<Category?> = listOf<Category?>(null) + ledger.mainCategories()
        Dropdown("Varsayılan kategori", cats, cat?.let { ledger.categoryById[it] }, { it?.name ?: "— Yok —" }, { cat = it?.id }, Modifier.fillMaxWidth(), placeholder = "— Yok —")
        KTextField(note, { note = it }, "Not", Modifier.fillMaxWidth())
    }
}

@Composable
private fun MergeDialog(vm: MainViewModel, ledger: Ledger, source: Supplier, onDismiss: () -> Unit) {
    var target by remember { mutableStateOf<Supplier?>(null) }
    FormDialog("${source.name} → birleştir", onDismiss, width = 520.dp, actions = {
        TextButton(onClick = onDismiss) { Text("Vazgeç") }
        Button(enabled = target != null, onClick = { vm.mergeSuppliers(source, target!!); onDismiss() }) { Text("Birleştir") }
    }) {
        Text("${source.name} tedarikçisinin tüm giderleri ve kuralları seçilen tedarikçiye taşınır, ${source.name} arşivlenir. İşlem geri alınabilir.", color = K.Muted)
        Dropdown("Hedef tedarikçi", ledger.activeSuppliers.filter { it.id != source.id }, target, { it.name }, { target = it }, Modifier.fillMaxWidth())
    }
}

// ---------------------------------------------------------------- Sabit gider kuralları

@Composable
private fun RulesSection(vm: MainViewModel, ledger: Ledger) {
    var editing by remember { mutableStateOf<RecurringRule?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<RecurringRule?>(null) }
    BentoCard(Modifier.fillMaxSize(), title = "Sabit Gider Kuralları", trailing = { Button(onClick = { creating = true }) { Text("Yeni kural") } }) {
        Text("Kurallar her ay ilgili güne vadeli gider oluşturur. Ayın 29–31'i seçilirse o günü olmayan aylarda ayın son günü kullanılır. Uygulama açılmadığı aylar da sonradan oluşturulur.",
            color = K.Muted, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(8.dp))
        if (ledger.rules.isEmpty()) EmptyText("Henüz kural yok.")
        LazyColumn {
            items(ledger.rules.sortedBy { it.title }, key = { it.id }) { r ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(r.title, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.width(8.dp))
                            if (!r.isActive) Badge("Pasif", K.Muted)
                        }
                        Text(
                            "${Fmt.money(r.defaultAmount)} · Her ayın ${r.dayOfMonth}. günü · ${ledger.categoryName(r.categoryId)}" +
                                (r.supplierId?.let { " · ${ledger.supplierName(it)}" } ?: "") +
                                " · Son oluşturulan: ${r.lastGeneratedMonth?.let { TrDate.month(it) } ?: "—"}",
                            color = K.Muted, style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    IconButton(onClick = { editing = r }) { Icon(Icons.Outlined.Edit, "Düzenle", tint = K.Muted) }
                    IconButton(onClick = { deleting = r }) { Icon(Icons.Outlined.Delete, "Sil", tint = K.Red) }
                }
                Divider()
            }
        }
    }
    if (creating || editing != null) RuleDialog(vm, ledger, editing) { creating = false; editing = null }
    deleting?.let { r ->
        ConfirmDialog("Kuralı sil", "\"${r.title}\" kuralı silinsin mi? Daha önce oluşturulan giderler silinmez.", "Sil", danger = true,
            onConfirm = { vm.deleteEntity(r) }, onDismiss = { deleting = null })
    }
}

@Composable
private fun RuleDialog(vm: MainViewModel, ledger: Ledger, r: RecurringRule?, onDismiss: () -> Unit) {
    val current = YearMonth.now()
    var title by remember { mutableStateOf(r?.title ?: "") }
    var cat by remember { mutableStateOf(r?.categoryId ?: ledger.mainCategories().firstOrNull()?.id) }
    var sub by remember { mutableStateOf<String?>(r?.subCategoryId) }
    var supplier by remember { mutableStateOf(SupplierChoice(r?.supplierId, null)) }
    var amount by remember { mutableStateOf(r?.let { Fmt.moneyInput(it.defaultAmount) } ?: "") }
    var day by remember { mutableStateOf(r?.dayOfMonth?.toString() ?: "1") }
    var start by remember { mutableStateOf(r?.startMonth ?: current) }
    var end by remember { mutableStateOf(r?.endMonth) }
    var active by remember { mutableStateOf(r?.isActive ?: true) }
    val amountK = NumberParser.parseMoney(amount).valueOrNull()
    val dayN = day.toIntOrNull()?.takeIf { it in 1..31 }
    val months = (-24..36).map { current.plusMonths(it.toLong()) }
    FormDialog(if (r == null) "Yeni sabit gider kuralı" else "Kuralı düzenle", onDismiss, actions = {
        TextButton(onClick = onDismiss) { Text("Vazgeç") }
        Button(
            enabled = title.isNotBlank() && amountK != null && dayN != null && cat != null && supplier.newName == null,
            onClick = {
                vm.saveRule(r, title, cat!!, sub, supplier.supplierId, amountK!!, dayN!!, start, end, active)
                onDismiss()
            },
        ) { Text("Kaydet") }
    }) {
        KTextField(title, { title = it }, "Başlık (ör. Dükkan Kirası)", Modifier.fillMaxWidth())
        CategoryPickers(ledger, cat, sub, { c, s -> cat = c; sub = s }, Modifier.fillMaxWidth())
        SupplierPicker(ledger, supplier, { c, _ -> supplier = c }, Modifier.fillMaxWidth())
        if (supplier.newName != null) Text("Yeni tedarikçiyi önce Tedarikçiler bölümünden ekleyin.", color = K.Amber, style = MaterialTheme.typography.bodySmall)
        AmountField(amount, { amount = it }, "Tutar", Modifier.fillMaxWidth())
        AmountField(day, { day = it.filter { c -> c.isDigit() } }, "Ayın günü (1–31)", Modifier.fillMaxWidth(), suffix = "", kind = AmountKind.INTEGER,
            hint = if ((dayN ?: 0) >= 29) "O günü olmayan aylarda ayın son günü kullanılır" else null)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Dropdown("Başlangıç ayı", months, start, { TrDate.month(it) }, { start = it }, Modifier.weight(1f))
            val endOpts: List<YearMonth?> = listOf<YearMonth?>(null) + months
            Dropdown("Bitiş ayı", endOpts, end, { it?.let { m -> TrDate.month(m) } ?: "Süresiz" }, { end = it }, Modifier.weight(1f), placeholder = "Süresiz")
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(active, { active = it })
            Spacer(Modifier.width(8.dp))
            Text(if (active) "Etkin" else "Pasif")
        }
        if (r == null && start < current) Text("Başlangıç geçmişte: ${TrDate.month(start)} ayından bu yana tüm aylar oluşturulacak.", color = K.Amber, style = MaterialTheme.typography.bodySmall)
    }
}

// ---------------------------------------------------------------- Bildirimler

@Composable
private fun NotificationsSection(vm: MainViewModel, ledger: Ledger) {
    val s = ledger.settings
    val context = LocalContext.current
    var granted by remember { mutableStateOf(Notifications.hasPermission(context)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { granted = Notifications.hasPermission(context) }
    BentoCard(Modifier.fillMaxSize(), title = "Vade Hatırlatma Bildirimi") {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Bildirimler tamamen cihaz üzerinde hazırlanır, internet gerekmez.", color = K.Muted, style = MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(s.reminderEnabled, { vm.updateSettings(s.copy(reminderEnabled = it), rescheduleReminder = true) })
                Spacer(Modifier.width(8.dp))
                Text(if (s.reminderEnabled) "Hatırlatma açık" else "Hatırlatma kapalı")
            }
            Dropdown("Bildirim saati", (6..22).toList(), s.reminderHour, { "%02d:00".format(it) }, {
                vm.updateSettings(s.copy(reminderHour = it), rescheduleReminder = true)
            }, Modifier.width(240.dp))
            Text("Kaç gün önceden haber verilsin?", style = MaterialTheme.typography.titleSmall)
            ChipRow {
                listOf(0 to "Yalnız vade günü", 1 to "1 gün", 3 to "3 gün", 7 to "7 gün").forEach { (d, l) ->
                    KChip(l, s.reminderDaysBefore == d, { vm.updateSettings(s.copy(reminderDaysBefore = d)) })
                }
            }
            Divider()
            if (granted) {
                Badge("Bildirim izni verildi", K.Green)
            } else {
                Text("Bildirim izni kapalı. Uygulama içi uyarılar çalışmaya devam eder.", color = K.Amber)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (android.os.Build.VERSION.SDK_INT >= 33) {
                        Button(onClick = { launcher.launch(android.Manifest.permission.POST_NOTIFICATIONS) }) { Text("İzin iste") }
                    }
                    OutlinedButton(onClick = {
                        val i = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        runCatching { context.startActivity(i) }
                    }) { Text("Ayarları aç") }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Yedekleme

@Composable
private fun BackupSection(vm: MainViewModel) {
    val backups by vm.backups.collectAsStateWithLifecycle()
    val pending by vm.pendingImport.collectAsStateWithLifecycle()
    var restoring by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { vm.refreshBackups() }
    val stamp = java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmm"))
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? -> uri?.let { vm.exportBackup(it) } }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? -> uri?.let { vm.readImport(it) } }
    BentoCard(Modifier.fillMaxSize(), title = "Yedekleme") {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { exportLauncher.launch("FinansKokpit_Yedek_$stamp.json") }) { Text("Yedeği Dışa Aktar (JSON)") }
                OutlinedButton(onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) { Text("Yedekten Geri Yükle (JSON)") }
            }
            Text("Otomatik yedekler (son 7 gün, cihaz içinde)", style = MaterialTheme.typography.titleMedium)
            if (backups.isEmpty()) EmptyText("Henüz otomatik yedek yok.")
            LazyColumn {
                items(backups, key = { it.name }) { b ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            val label = when (b.name) {
                                "pre-restore" -> "Geri yükleme öncesi durum"
                                "pre-demo" -> "Demo verisi öncesi durum"
                                else -> runCatching { TrDate.withDay(LocalDate.parse(b.name)) }.getOrDefault(b.name)
                            }
                            Text(label, fontWeight = FontWeight.SemiBold)
                            Text("${b.info?.recordCount ?: "?"} kayıt · ${b.sizeBytes / 1024} KB" + (b.info?.let { " · ${TrDate.dateTime(it.createdAt)}" } ?: ""),
                                color = K.Muted, style = MaterialTheme.typography.bodySmall)
                        }
                        OutlinedButton(onClick = { restoring = b.name }) {
                            Icon(Icons.Outlined.Restore, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Bu yedeğe dön")
                        }
                    }
                    Divider()
                }
            }
        }
    }
    restoring?.let { name ->
        ConfirmDialog("Yedeğe dön", "Tüm veriler $name yedeğiyle değiştirilecek. Mevcut durum önce \"Geri yükleme öncesi durum\" olarak saklanır.", "Geri yükle",
            danger = true, onConfirm = { vm.restoreBackup(name) }, onDismiss = { restoring = null })
    }
    pending?.let { p ->
        ConfirmDialog(
            "Yedekten geri yükle",
            "${TrDate.dateTime(p.bundle.createdAt)} tarihli yedek: ${p.incomes} gelir, ${p.expenses} gider (${p.years.joinToString("–")}).\n" +
                "Mevcut veriler bu yedekle değiştirilecek; önce otomatik olarak saklanır.",
            "Geri yükle", danger = true, onConfirm = { vm.confirmImport() }, onDismiss = { vm.cancelImport() },
        )
    }
}

// ---------------------------------------------------------------- Geçmiş

@Composable
private fun HistorySection(vm: MainViewModel, ledger: Ledger) {
    var filter by rememberSaveable { mutableStateOf<EntityType?>(null) }
    var selected by remember { mutableStateOf<ChangeLogEntry?>(null) }
    val entries = remember(ledger, filter) {
        ledger.data.history.entries.asReversed().filter { filter == null || it.entityType == filter }.take(500)
    }
    BentoCard(Modifier.fillMaxSize(), title = "Değişiklik Geçmişi (son 90 gün)") {
        ChipRow {
            KChip("Tümü", filter == null, { filter = null })
            listOf(EntityType.INCOME, EntityType.EXPENSE, EntityType.SUPPLIER, EntityType.RULE, EntityType.SETTINGS).forEach { t ->
                KChip(t.label, filter == t, { filter = t })
            }
        }
        Spacer(Modifier.height(8.dp))
        if (entries.isEmpty()) EmptyText("Kayıt yok.")
        LazyColumn {
            items(entries, key = { it.id }) { e ->
                Row(Modifier.fillMaxWidth().clickable { selected = e }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(TrDate.dateTime(e.timestamp), color = K.Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(if (isCompact()) 96.dp else 130.dp))
                    Badge(e.action.label, when (e.action.name) { "DELETE", "PURGE" -> K.Red; "CREATE" -> K.Green; "UNDO", "RESTORE" -> K.Indigo; else -> K.Amber })
                    Spacer(Modifier.width(12.dp))
                    Text(e.summary, modifier = Modifier.weight(1f), maxLines = 1)
                }
                Divider()
            }
        }
    }
    selected?.let { e ->
        val later = vm.hasLaterChanges(e)
        val canRevert = e.action.name != "PURGE" && (e.before != null || e.entityType != EntityType.SETTINGS)
        FormDialog("Değişiklik ayrıntısı", { selected = null }, actions = {
            TextButton(onClick = { selected = null }) { Text("Kapat") }
            if (canRevert) {
                Button(onClick = { vm.revertHistory(e); selected = null }, colors = ButtonDefaults.buttonColors(containerColor = K.Amber)) {
                    Text(if (e.before == null) "Bu kaydı sil (eklenmeden önceki hâl)" else "Önceki hâline döndür")
                }
            }
        }) {
            Text(e.summary, fontWeight = FontWeight.SemiBold)
            Text("${TrDate.dateTime(e.timestamp)} · ${e.entityType.label}", color = K.Muted)
            if (later) Text("Bu kayıt sonrasında tekrar değiştirildi. Döndürürseniz sonraki değişiklikler de geri alınır.", color = K.Amber)
            DiffView(e)
        }
    }
}

@Composable
private fun DiffView(e: ChangeLogEntry) {
    val before = e.before as? kotlinx.serialization.json.JsonObject
    val after = e.after as? kotlinx.serialization.json.JsonObject
    val keys = ((before?.keys ?: emptySet()) + (after?.keys ?: emptySet())).filter { it !in setOf("createdAt", "updatedAt") }
    keys.forEach { k ->
        val b = before?.get(k)?.toString()
        val a = after?.get(k)?.toString()
        if (b != a) {
            Column {
                Text(k, color = K.Muted, style = MaterialTheme.typography.labelMedium)
                Text("Önce: ${b ?: "—"}", color = K.Red, style = MaterialTheme.typography.bodySmall)
                Text("Sonra: ${a ?: "—"}", color = K.Green, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

// ---------------------------------------------------------------- Çöp kutusu

private data class TrashItem(val entity: Entity, val type: EntityType, val title: String)

@Composable
private fun TrashSection(vm: MainViewModel, ledger: Ledger) {
    var purging by remember { mutableStateOf<TrashItem?>(null) }
    val trash = remember(ledger) {
        val d = ledger.data
        val list = mutableListOf<TrashItem>()
        d.years.values.forEach { y ->
            y.incomes.filter { it.deletedAt != null }.forEach { list += TrashItem(it, EntityType.INCOME, "Gelir · ${it.channel.label} · ${Fmt.money(it.grossAmount)} · ${TrDate.date(it.date)}") }
            y.expenses.filter { it.deletedAt != null }.forEach {
                list += TrashItem(it, EntityType.EXPENSE, "Gider · ${it.supplierId?.let { s -> ledger.supplierName(s) + " · " } ?: ""}${ledger.categoryName(it.categoryId)} · ${Fmt.money(it.amount)} · ${TrDate.date(it.date)}")
            }
            y.transfers.filter { it.deletedAt != null }.forEach { list += TrashItem(it, EntityType.TRANSFER, "Virman · ${Fmt.money(it.amount)} · ${TrDate.date(it.date)}") }
            y.counts.filter { it.deletedAt != null }.forEach { list += TrashItem(it, EntityType.COUNT, "Sayım · ${ledger.accountName(it.accountId)} · ${Fmt.money(it.countedAmount)}") }
        }
        d.core.rules.filter { it.deletedAt != null }.forEach { list += TrashItem(it, EntityType.RULE, "Kural · ${it.title}") }
        list.sortedByDescending { it.entity.deletedAt ?: 0L }
    }
    BentoCard(Modifier.fillMaxSize(), title = "Çöp Kutusu (30 gün saklanır)") {
        if (trash.isEmpty()) EmptyText("Çöp kutusu boş.")
        LazyColumn {
            items(trash, key = { it.entity.id }) { t ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(t.title)
                        Text("Silinme: ${TrDate.dateTime(t.entity.deletedAt ?: 0L)}", color = K.Muted, style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = { vm.restoreEntity(t.entity) }) { Text("Geri yükle") }
                    val recurring = t.entity is ExpenseEntry && (t.entity as ExpenseEntry).recurringRuleId != null
                    if (!recurring) IconButton(onClick = { purging = t }) { Icon(Icons.Outlined.Delete, "Kalıcı sil", tint = K.Red) }
                }
                Divider()
            }
        }
    }
    purging?.let { t ->
        ConfirmDialog("Kalıcı sil", "${t.title}\n\nBu işlem geri alınamaz.", "Kalıcı sil", danger = true,
            onConfirm = { vm.purge(t.type, t.entity.id) }, onDismiss = { purging = null })
    }
}

// ---------------------------------------------------------------- Veri sağlığı

@Composable
private fun HealthSection(vm: MainViewModel, ledger: Ledger) {
    val status by vm.status.collectAsStateWithLifecycle()
    val issues = remember(ledger) { IntegrityChecker.check(ledger.data) }
    BentoCard(Modifier.fillMaxSize(), title = "Veri Sağlığı") {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (status.readOnly) Badge("Salt okunur mod", K.Red) else Badge("Veriler yazılabilir durumda", K.Green)
            if (status.problems.isEmpty()) Text("Dosya sorunu yok.", color = K.Muted)
            status.problems.forEach { p ->
                Column(Modifier.fillMaxWidth().background(K.tint(if (p.critical) K.Red else K.Amber), RoundedCornerShape(12.dp)).padding(12.dp)) {
                    Text(p.label, fontWeight = FontWeight.SemiBold)
                    Text(p.message, color = K.Muted)
                    if (p.suggestedBackup != null) {
                        Spacer(Modifier.height(6.dp))
                        Button(onClick = { vm.restoreProblem(p) }) { Text("${p.suggestedBackup} yedeğinden geri yükle") }
                    } else if (p.critical) {
                        Text("Uygun otomatik yedek bulunamadı. Harici bir JSON yedeğiniz varsa Yedekleme bölümünden geri yükleyin.", color = K.Amber)
                    }
                }
            }
            Divider()
            Text("Bütünlük kontrolü", style = MaterialTheme.typography.titleMedium)
            if (issues.isEmpty()) Text("Tüm referanslar tutarlı.", color = K.Green)
            issues.forEach { Text("• $it", color = K.Amber) }
            Divider()
            LabelValue("Toplam kayıt", ledger.data.recordCount.toString())
            LabelValue("Yıl dosyaları", ledger.data.years.keys.sorted().joinToString(", ").ifEmpty { "—" })
            LabelValue("Geçmiş kayıtları", ledger.data.history.entries.size.toString())
        }
    }
}

// ---------------------------------------------------------------- Demo

@Composable
private fun DemoSection(vm: MainViewModel) {
    var confirmClear by remember { mutableStateOf(false) }
    BentoCard(Modifier.fillMaxSize(), title = "Örnek Demo Verisi") {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Arayüzü denemek için son 75 güne yayılmış örnek gelir/gider kayıtları yükler. Demo kayıtları ayrı işaretlenir; \"Temizle\" yalnızca onları siler, sizin kayıtlarınıza dokunmaz. Yüklemeden önce otomatik yedek alınır.",
                color = K.Muted)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.loadDemo() }) { Text("Demo Verisi Yükle") }
                OutlinedButton(onClick = { confirmClear = true }) { Text("Demo Verisini Temizle") }
            }
        }
    }
    if (confirmClear) ConfirmDialog("Demo verisini temizle", "Yalnızca demo kayıtları silinecek.", "Temizle", danger = true,
        onConfirm = { vm.clearDemo() }, onDismiss = { confirmClear = false })
}

@Suppress("unused")
private fun keepRefs(): List<Any> = listOf(IncomeEntry::class, Transfer::class, BalanceCount::class, DemoData::class, AppJson)
