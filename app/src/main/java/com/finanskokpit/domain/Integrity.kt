package com.finanskokpit.domain

import com.finanskokpit.core.money.Fmt
import com.finanskokpit.core.time.TrDate
import com.finanskokpit.data.model.AppData
import com.finanskokpit.data.model.CostGroup
import com.finanskokpit.data.model.ExpenseEntry
import com.finanskokpit.data.model.IncomeChannel
import com.finanskokpit.data.model.IncomeEntry
import com.finanskokpit.data.model.MeasureUnit
import com.finanskokpit.data.model.Payment
import com.finanskokpit.data.model.RecurringRule
import com.finanskokpit.data.model.Supplier
import com.finanskokpit.core.text.TurkishNormalizer
import com.finanskokpit.data.repository.DefaultData
import java.time.LocalDate
import java.time.YearMonth
import kotlin.random.Random

object IntegrityChecker {
    fun check(data: AppData): List<String> {
        val issues = mutableListOf<String>()
        val catIds = data.core.categories.map { it.id }.toSet()
        val supIds = data.core.suppliers.map { it.id }.toSet()
        val accIds = data.core.accounts.map { it.id }.toSet()
        val seen = HashSet<String>()
        for (yd in data.years.values) {
            for (i in yd.incomes) {
                if (!seen.add(i.id)) issues += "Tekrarlanan kimlik: ${i.id}"
                if (i.accountId !in accIds) issues += "Gelir (${TrDate.date(i.date)}, ${Fmt.money(i.grossAmount)}) bilinmeyen hesaba bağlı"
                if (i.date.year != yd.year) issues += "Gelir ${i.id} yanlış yıl dosyasında"
            }
            for (e in yd.expenses) {
                if (!seen.add(e.id)) issues += "Tekrarlanan kimlik: ${e.id}"
                if (e.categoryId !in catIds) issues += "Gider (${TrDate.date(e.date)}, ${Fmt.money(e.amount)}) bilinmeyen kategoriye bağlı"
                if (e.supplierId != null && e.supplierId !in supIds) issues += "Gider (${TrDate.date(e.date)}) bilinmeyen tedarikçiye bağlı"
                if (e.paidTotal > e.amount) issues += "Gider (${TrDate.date(e.date)}, ${Fmt.money(e.amount)}) tutarından fazla ödenmiş"
                if (e.payments.any { it.accountId !in accIds }) issues += "Gider (${TrDate.date(e.date)}) ödemesi bilinmeyen hesapta"
                if (e.date.year != yd.year) issues += "Gider ${e.id} yanlış yıl dosyasında"
            }
            for (t in yd.transfers) if (t.fromAccountId !in accIds || t.toAccountId !in accIds) issues += "Virman (${TrDate.date(t.date)}) bilinmeyen hesapta"
            for (c in yd.counts) if (c.accountId !in accIds) issues += "Sayım (${TrDate.date(c.date)}) bilinmeyen hesapta"
        }
        val norm = data.core.suppliers.filter { it.deletedAt == null && !it.isArchived }.groupBy { it.normalizedName }
        for ((k, v) in norm) if (v.size > 1) issues += "Aynı adlı tedarikçiler: ${v.joinToString { it.name }} ($k)"
        return issues
    }
}

/** Demo verisi: tüm kimlikler "demo-" ile başlar, temizlenince yalnızca bunlar silinir. */
object DemoData {
    fun isDemo(id: String) = id.startsWith("demo-") || id.startsWith("rec-demo-")

    fun generate(today: LocalDate, now: Long, posBps: Int, onlineBps: Int): Triple<List<IncomeEntry>, List<ExpenseEntry>, Pair<List<Supplier>, List<RecurringRule>>> {
        val rnd = Random(42)
        val incomes = mutableListOf<IncomeEntry>()
        val expenses = mutableListOf<ExpenseEntry>()
        val suppliers = listOf(
            Supplier("demo-sup-ambalaj", "Yıldız Ambalaj (Demo)", TurkishNormalizer.normalize("Yıldız Ambalaj (Demo)"), "cat-ambalaj", createdAt = now, updatedAt = now),
            Supplier("demo-sup-cikolata", "Kakao Dünyası (Demo)", TurkishNormalizer.normalize("Kakao Dünyası (Demo)"), "cat-cikolata", createdAt = now, updatedAt = now),
        )
        val start = today.minusDays(75)
        var d = start
        var n = 0
        while (d <= today) {
            val weekend = d.dayOfWeek.value >= 6
            val factor = if (weekend) 140 else 100
            fun amt(base: Long) = ((base + rnd.nextLong(0, base / 2)) * factor / 100) / 50 * 50
            val list = listOf(
                IncomeChannel.NAKIT to amt(3_500),
                IncomeChannel.VERGI_DISI_NAKIT to amt(900),
                IncomeChannel.POS to amt(6_000),
                IncomeChannel.ONLINE to amt(4_000),
            )
            for ((ch, lira) in list) {
                incomes += IncomeEntry(
                    id = "demo-inc-${n++}", date = d, channel = ch, grossAmount = lira * 100,
                    appliedCommissionBps = when (ch) {
                        IncomeChannel.POS -> posBps
                        IncomeChannel.ONLINE -> onlineBps
                        else -> 0
                    },
                    accountId = if (ch == IncomeChannel.POS || ch == IncomeChannel.ONLINE) DefaultData.ACC_BANKA else DefaultData.ACC_KASA,
                    createdAt = now + n, updatedAt = now + n,
                )
            }
            // Haftalık süt alımı, fiyat zamanla artar
            if (d.dayOfWeek.value == 2) {
                val kg = 180_000L + rnd.nextLong(0, 40_000)
                val pricePerKg = 4_200L + (n / 20) * 15
                val amount = kg * pricePerKg / 1000
                val paid = d.isBefore(today.minusDays(30))
                expenses += ExpenseEntry(
                    id = "demo-exp-${n++}", date = d, categoryId = "cat-sut", supplierId = "sup-sutas",
                    amount = amount, quantityMilli = kg, unit = MeasureUnit.KG,
                    dueDate = d.plusDays(30),
                    payments = if (paid) listOf(Payment("demo-pay-$n", d.plusDays(25), amount, DefaultData.ACC_BANKA, createdAt = now)) else emptyList(),
                    createdAt = now + n, updatedAt = now + n,
                )
            }
            if (d.dayOfWeek.value == 4 && d.dayOfMonth % 2 == 0) {
                val amount = 850_000L + rnd.nextLong(0, 200_000)
                expenses += ExpenseEntry(
                    id = "demo-exp-${n++}", date = d, categoryId = "cat-ambalaj", supplierId = "demo-sup-ambalaj",
                    amount = amount, quantityMilli = 10_000, unit = MeasureUnit.KOLI,
                    payments = listOf(Payment("demo-pay-$n", d, amount, DefaultData.ACC_KASA, createdAt = now)),
                    createdAt = now + n, updatedAt = now + n,
                )
            }
            if (d.dayOfMonth == 5 || d.dayOfMonth == 20) {
                val amount = 1_250_000L + rnd.nextLong(0, 150_000)
                val partial = d.isAfter(today.minusDays(18))
                expenses += ExpenseEntry(
                    id = "demo-exp-${n++}", date = d, categoryId = "cat-cikolata", supplierId = "demo-sup-cikolata",
                    amount = amount, quantityMilli = 25_000, unit = MeasureUnit.KG, dueDate = d.plusDays(14),
                    payments = listOf(Payment("demo-pay-$n", d, if (partial) amount / 2 else amount, DefaultData.ACC_BANKA, createdAt = now)),
                    createdAt = now + n, updatedAt = now + n,
                )
            }
            if (d.dayOfMonth == 10) {
                val amount = 420_000L + rnd.nextLong(0, 80_000)
                expenses += ExpenseEntry(
                    id = "demo-exp-${n++}", date = d, categoryId = "cat-faturalar", subCategoryId = "cat-fat-elektrik",
                    amount = amount, payments = listOf(Payment("demo-pay-$n", d, amount, DefaultData.ACC_BANKA, createdAt = now)),
                    createdAt = now + n, updatedAt = now + n,
                )
            }
            d = d.plusDays(1)
        }
        val rules = listOf(
            RecurringRule(
                "demo-rule-kira", "Dükkan Kirası (Demo)", "cat-kira", defaultAmount = 3_500_000, dayOfMonth = 31,
                startMonth = YearMonth.from(today), createdAt = now, updatedAt = now,
            ),
            RecurringRule(
                "demo-rule-personel", "Personel Maaşları (Demo)", "cat-personel", defaultAmount = 9_000_000, dayOfMonth = 1,
                startMonth = YearMonth.from(today), createdAt = now, updatedAt = now,
            ),
        )
        return Triple(incomes, expenses, suppliers to rules)
    }

    @Suppress("unused") private val unusedGroup = CostGroup.DIGER
}
