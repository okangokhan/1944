package com.finanskokpit

import com.finanskokpit.core.money.Fmt
import com.finanskokpit.core.money.MoneyMath
import com.finanskokpit.core.money.NumberParser
import com.finanskokpit.core.money.ParseResult
import com.finanskokpit.core.text.TurkishNormalizer
import com.finanskokpit.core.time.DateRules
import com.finanskokpit.data.local.AppJson
import com.finanskokpit.data.model.AppData
import com.finanskokpit.data.model.AppSettings
import com.finanskokpit.data.model.BackupBundle
import com.finanskokpit.data.model.BalanceCount
import com.finanskokpit.data.model.CoreData
import com.finanskokpit.data.model.ExpenseEntry
import com.finanskokpit.data.model.HistoryData
import com.finanskokpit.data.model.IncomeChannel
import com.finanskokpit.data.model.IncomeEntry
import com.finanskokpit.data.model.MeasureUnit
import com.finanskokpit.data.model.Payment
import com.finanskokpit.data.model.PaymentStatus
import com.finanskokpit.data.model.RecurringRule
import com.finanskokpit.data.model.Transfer
import com.finanskokpit.data.model.YearData
import com.finanskokpit.data.repository.DefaultData
import com.finanskokpit.domain.Ledger
import com.finanskokpit.domain.calculator.Analytics
import com.finanskokpit.domain.calculator.BreakEvenCalculator
import com.finanskokpit.domain.calculator.BreakEvenState
import com.finanskokpit.domain.calculator.UnitPricing
import com.finanskokpit.domain.cash.BalanceCalculator
import com.finanskokpit.domain.cash.CashProjection
import com.finanskokpit.domain.cash.Settlement
import com.finanskokpit.domain.export.Cell
import com.finanskokpit.domain.export.CsvWriter
import com.finanskokpit.domain.export.Sheet
import com.finanskokpit.domain.export.XlsxWriter
import com.finanskokpit.domain.recurring.RecurringGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.YearMonth
import java.util.zip.ZipInputStream
import kotlin.random.Random

class MoneyTest {
    @Test fun commissionHalfUp() {
        assertEquals(3_086L, MoneyMath.mulDivHalfUp(123_457, 250, 10_000))
        assertEquals(1L, MoneyMath.mulDivHalfUp(2, 2_500, 10_000))
        assertEquals(-1L, MoneyMath.mulDivHalfUp(-2, 2_500, 10_000))
        assertEquals(0L, MoneyMath.mulDivHalfUp(1, 4_999, 10_000))
    }

    @Test(expected = ArithmeticException::class)
    fun overflowThrows() {
        MoneyMath.mulDivHalfUp(Long.MAX_VALUE, 2, 1)
    }

    @Test fun parser() {
        assertEquals(ParseResult.Ok(1_245_050), NumberParser.parseMoney("12.450,50"))
        assertEquals(ParseResult.Ok(1_245_000), NumberParser.parseMoney("12450"))
        assertEquals(ParseResult.Ok(1_245_000), NumberParser.parseMoney("12.450"))
        assertEquals(ParseResult.Ok(1_250), NumberParser.parseMoney("12.5"))
        assertEquals(ParseResult.Ok(1_245_050), NumberParser.parseMoney("12450,5"))
        assertTrue(NumberParser.parseMoney("1,234") is ParseResult.Error)
        assertTrue(NumberParser.parseMoney("1.23,00") is ParseResult.Error)
        assertTrue(NumberParser.parseMoney("0") is ParseResult.Error)
        assertTrue(NumberParser.parseMoney("abc") is ParseResult.Error)
        assertTrue(NumberParser.parseMoney("-5") is ParseResult.Error)
        assertTrue(NumberParser.parseMoney("1.000.000.000") is ParseResult.Error)
        assertEquals(ParseResult.Ok(99_999_999_999L), NumberParser.parseMoney("999.999.999,99"))
        assertEquals(ParseResult.Ok(2_500), NumberParser.parseQuantityMilli("2,5"))
        assertEquals(ParseResult.Ok(2_500), NumberParser.parseQuantityMilli("2.5"))
        assertEquals(ParseResult.Ok(250), NumberParser.parseRateBps("%2,5"))
        assertEquals(ParseResult.Ok(3_000), NumberParser.parseRateBps("30"))
        assertTrue(NumberParser.parseRateBps("101") is ParseResult.Error)
    }

    @Test fun formatter() {
        assertEquals("12.450,00 ₺", Fmt.money(1_245_000))
        assertEquals("−0,05 ₺", Fmt.money(-5))
        assertEquals("%2,5", Fmt.rate(250))
        assertEquals("+%9,2", Fmt.percent(920, signed = true))
        assertEquals("−%3,1", Fmt.percent(-310, signed = true))
        assertEquals("1.000.000,00 ₺", Fmt.money(100_000_000))
    }

    @Test fun roundTripFormatParse() {
        val r = Random(7)
        repeat(2_000) {
            val v = r.nextLong(1, 99_999_999_999L)
            assertEquals(ParseResult.Ok(v), NumberParser.parseMoney(Fmt.money(v, symbol = false)))
            assertEquals(ParseResult.Ok(v), NumberParser.parseMoney(Fmt.moneyInput(v)))
        }
    }

    @Test fun normalizer() {
        listOf("Sütaş", "SÜTAŞ", "sutas", " Sütaş. ").forEach { assertEquals("sutas", TurkishNormalizer.normalize(it)) }
        listOf("İnci", "inci", "INCI").forEach { assertEquals("inci", TurkishNormalizer.normalize(it)) }
    }
}

class DomainTest {
    private val now = 1_000_000L
    private val today = LocalDate.of(2026, 12, 12)

    private fun core(settings: AppSettings = DefaultData.seed(now, LocalDate.of(2026, 1, 1)).settings) =
        DefaultData.seed(now, LocalDate.of(2026, 1, 1)).copy(settings = settings)

    private fun ledger(incomes: List<IncomeEntry> = emptyList(), expenses: List<ExpenseEntry> = emptyList(),
                       transfers: List<Transfer> = emptyList(), counts: List<BalanceCount> = emptyList(),
                       core: CoreData = core(), rules: List<RecurringRule> = emptyList()): Ledger {
        val years = (incomes.map { it.date.year } + expenses.map { it.date.year } + transfers.map { it.date.year } + counts.map { it.date.year })
            .distinct().associateWith { y ->
                YearData(
                    year = y,
                    incomes = incomes.filter { it.date.year == y },
                    expenses = expenses.filter { it.date.year == y },
                    transfers = transfers.filter { it.date.year == y },
                    counts = counts.filter { it.date.year == y },
                )
            }
        return Ledger(AppData(core.copy(rules = rules), years, HistoryData()))
    }

    private var seq = 0
    private fun inc(date: LocalDate, ch: IncomeChannel, gross: Long, bps: Int = 0, acc: String = DefaultData.ACC_BANKA) =
        IncomeEntry("i${seq++}", date, ch, gross, bps, acc, createdAt = now + seq, updatedAt = now)

    private fun exp(date: LocalDate, amount: Long, cat: String = "cat-sut", paid: Long = amount, due: LocalDate? = null,
                    sup: String? = null, qty: Long? = null, unit: MeasureUnit? = null) = ExpenseEntry(
        "e${seq++}", date, cat, supplierId = sup, amount = amount, quantityMilli = qty, unit = unit, dueDate = due,
        payments = if (paid > 0) listOf(Payment("p$seq", date, paid, DefaultData.ACC_KASA, createdAt = now)) else emptyList(),
        createdAt = now + seq, updatedAt = now,
    )

    @Test fun onlineSettlementCycle() {
        val h = emptySet<LocalDate>()
        fun d(day: Int) = LocalDate.of(2026, 12, day)
        assertEquals(d(10), Settlement.onlinePayDay(d(7), h))   // Pzt -> Per
        assertEquals(d(10), Settlement.onlinePayDay(d(9), h))   // Çar -> Per
        assertEquals(d(14), Settlement.onlinePayDay(d(10), h))  // Per -> Pzt
        assertEquals(d(14), Settlement.onlinePayDay(d(12), h))  // Cmt -> Pzt
        assertEquals(d(14), Settlement.onlinePayDay(d(13), h))  // Paz -> Pzt
        assertEquals(d(17), Settlement.onlinePayDay(d(14), h))  // Pzt -> Per
        assertEquals(d(18), Settlement.onlinePayDay(d(14), setOf(d(17)))) // Perşembe tatil -> Cuma
    }

    @Test fun posSettlement() {
        val s = AppSettings(posSettlementDays = 1, posBusinessDaysOnly = true)
        assertEquals(LocalDate.of(2026, 12, 14), Settlement.date(IncomeChannel.POS, LocalDate.of(2026, 12, 11), s, emptySet())) // Cuma -> Pzt
        assertEquals(LocalDate.of(2026, 12, 14), Settlement.date(IncomeChannel.POS, LocalDate.of(2026, 12, 12), s, emptySet())) // Cmt -> Pzt
        assertEquals(LocalDate.of(2026, 12, 12), Settlement.date(IncomeChannel.NAKIT, LocalDate.of(2026, 12, 12), s, emptySet()))
    }

    @Test fun breakEven() {
        val r = BreakEvenCalculator.calculate(10_000_000, listOf(exp(today, 4_000_000, "v"), exp(today, 5_000_000, "f"))) { it.categoryId == "f" }
        assertEquals(6_000_000L, r.contribution)
        assertEquals(12_000L, r.ratioBps)
        assertEquals(BreakEvenState.PASSED, r.state)
        assertEquals(BreakEvenState.NO_FIXED, BreakEvenCalculator.calculate(100, emptyList()) { true }.state)
        assertEquals(BreakEvenState.NEGATIVE, BreakEvenCalculator.calculate(100, listOf(exp(today, 200, "v"), exp(today, 50, "f"))) { it.categoryId == "f" }.state)
    }

    @Test fun summaryAndCommission() {
        val l = ledger(
            incomes = listOf(
                inc(today, IncomeChannel.POS, 123_457, 250),
                inc(today, IncomeChannel.ONLINE, 100_000, 3_000),
                inc(today, IncomeChannel.NAKIT, 50_000, 0, DefaultData.ACC_KASA),
            ),
            expenses = listOf(exp(today, 20_000)),
        )
        val s = Analytics.monthSummary(l, YearMonth.from(today), today)
        assertEquals(273_457L, s.gross)
        assertEquals(3_086 + 30_000L, s.commission)
        assertEquals(s.gross - s.commission - 20_000, s.netProfit)
        assertEquals(12, s.elapsedDays)
    }

    @Test fun compareClampsShortMonth() {
        val mar31 = LocalDate.of(2026, 3, 31)
        val l = ledger(incomes = listOf(inc(LocalDate.of(2026, 2, 28), IncomeChannel.NAKIT, 1_000), inc(mar31, IncomeChannel.NAKIT, 2_000)))
        val s = Analytics.monthSummary(l, YearMonth.of(2026, 3), mar31)
        assertEquals(10_000L, s.grossChangeBps)
    }

    @Test fun recurringClampAndCatchUp() {
        val rule = RecurringRule("r1", "Kira", "cat-kira", defaultAmount = 1_000, dayOfMonth = 31,
            startMonth = YearMonth.of(2026, 1), lastGeneratedMonth = YearMonth.of(2026, 1), createdAt = now, updatedAt = now)
        val res = RecurringGenerator.generate(listOf(rule), emptySet(), LocalDate.of(2026, 4, 2), now)
        assertEquals(listOf(LocalDate.of(2026, 2, 28), LocalDate.of(2026, 3, 31), LocalDate.of(2026, 4, 30)), res.newExpenses.map { it.date })
        assertEquals(YearMonth.of(2026, 4), res.updatedRules.single().lastGeneratedMonth)
        val again = RecurringGenerator.generate(res.updatedRules, res.newExpenses.map { it.id }.toSet(), LocalDate.of(2026, 4, 20), now)
        assertTrue(again.newExpenses.isEmpty())
        // Silinen örnek tekrar üretilmez
        val fresh = rule.copy(lastGeneratedMonth = null)
        val withDeleted = RecurringGenerator.generate(listOf(fresh), setOf(RecurringGenerator.instanceId("r1", YearMonth.of(2026, 1))), LocalDate.of(2026, 1, 5), now)
        assertTrue(withDeleted.newExpenses.isEmpty())
        // Artık yıl
        val leap = rule.copy(startMonth = YearMonth.of(2028, 2), lastGeneratedMonth = null)
        assertEquals(LocalDate.of(2028, 2, 29), RecurringGenerator.generate(listOf(leap), emptySet(), LocalDate.of(2028, 2, 1), now).newExpenses.single().date)
        // Yıl geçişi
        val dec = rule.copy(dayOfMonth = 15, lastGeneratedMonth = YearMonth.of(2026, 11))
        assertEquals(listOf(LocalDate.of(2026, 12, 15), LocalDate.of(2027, 1, 15)),
            RecurringGenerator.generate(listOf(dec), emptySet(), LocalDate.of(2027, 1, 3), now).newExpenses.map { it.date })
    }

    @Test fun partialPaymentStatus() {
        val e = exp(today, 10_000, paid = 0, due = today.plusDays(5))
        assertEquals(PaymentStatus.VADELI, e.status)
        val p1 = e.copy(payments = listOf(Payment("a", today, 4_000, "acc", createdAt = now)))
        assertEquals(PaymentStatus.KISMI, p1.status)
        assertEquals(6_000L, p1.remaining)
        val p2 = p1.copy(payments = p1.payments + Payment("b", today, 6_000, "acc", createdAt = now))
        assertEquals(PaymentStatus.ODENDI, p2.status)
        assertTrue(!p2.isOverdue(today.plusDays(30)))
        assertTrue(p1.isOverdue(today.plusDays(6)))
    }

    @Test fun balanceAndCounts() {
        val c = core()
        val kasa = c.accounts.first { it.id == DefaultData.ACC_KASA }.copy(openingBalance = 100_000, openingDate = LocalDate.of(2026, 12, 1))
        val core2 = c.copy(accounts = c.accounts.map { if (it.id == kasa.id) kasa else it })
        val l = ledger(
            incomes = listOf(inc(LocalDate.of(2026, 11, 30), IncomeChannel.NAKIT, 999_999, 0, DefaultData.ACC_KASA), inc(LocalDate.of(2026, 12, 2), IncomeChannel.NAKIT, 50_000, 0, DefaultData.ACC_KASA)),
            expenses = listOf(exp(LocalDate.of(2026, 12, 3), 20_000)),
            transfers = listOf(Transfer("t", LocalDate.of(2026, 12, 4), DefaultData.ACC_KASA, DefaultData.ACC_BANKA, 30_000, createdAt = now, updatedAt = now)),
            counts = listOf(
                BalanceCount("c1", LocalDate.of(2026, 12, 5), DefaultData.ACC_KASA, 99_000, createdAt = now, updatedAt = now),
                BalanceCount("c2", LocalDate.of(2026, 12, 6), DefaultData.ACC_KASA, 98_000, createdAt = now + 1, updatedAt = now),
            ),
            core = core2,
        )
        val calc = BalanceCalculator(l)
        assertEquals(100_000L, calc.balance(kasa, LocalDate.of(2026, 12, 4)))
        val adj = calc.adjustments(kasa)
        assertEquals(-1_000L, adj[0].difference)
        assertEquals(-1_000L, adj[1].difference)
        assertEquals(98_000L, calc.balance(kasa, today))
    }

    @Test fun projectionValues() {
        val l = ledger(
            incomes = listOf(inc(LocalDate.of(2026, 12, 12), IncomeChannel.ONLINE, 100_000, 3_000)),
            expenses = listOf(exp(LocalDate.of(2026, 12, 1), 50_000, paid = 0, due = LocalDate.of(2026, 12, 5)), exp(today, 10_000, paid = 0, due = today.plusDays(3))),
        )
        val p = CashProjection.project(l, today, 7, false)
        assertEquals(50_000L, p.days[0].outflow)
        assertEquals(10_000L, p.days[3].outflow)
        assertEquals(70_000L, p.days.first { it.date == LocalDate.of(2026, 12, 14) }.inflow)
        assertEquals(LocalDate.of(2026, 12, 12), p.firstNegative)
    }

    @Test fun unitPrice() {
        val a = exp(LocalDate.of(2026, 12, 1), 420_000, sup = "s", qty = 100_000, unit = MeasureUnit.KG)
        val b = exp(LocalDate.of(2026, 12, 8), 240_000, sup = "s", qty = 50_000_000, unit = MeasureUnit.GR)
        val l = ledger(expenses = listOf(a, b))
        assertEquals(4_200L, UnitPricing.unitPrice(a.amount, a.quantityMilli!!, a.unit!!))
        val info = UnitPricing.infoFor(l, b)!!
        assertEquals(4_800L, info.unitPrice)
        assertEquals(4_200L, info.previousUnitPrice)
        assertEquals(1_429L, info.changeBps)
    }

    @Test fun clampDay() {
        assertEquals(LocalDate.of(2026, 2, 28), DateRules.clampDay(YearMonth.of(2026, 2), 31))
        assertEquals(LocalDate.of(2026, 4, 30), DateRules.clampDay(YearMonth.of(2026, 4), 31))
    }
}

class ExportTest {
    @Test fun csv() {
        val out = ByteArrayOutputStream()
        CsvWriter.write(out, Sheet("x", listOf("A", "B"), listOf(listOf(Cell.Text("a;b \"c\""), Cell.Money(1_245_050)), listOf(Cell.Text("=SUM(1)"), Cell.Money(-5)))))
        val bytes = out.toByteArray()
        assertEquals(0xEF.toByte(), bytes[0])
        val text = String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        assertEquals("A;B\r\n\"a;b \"\"c\"\"\";12450,50\r\n'=SUM(1);-0,05\r\n", text)
    }

    @Test fun xlsxIsValidZip() {
        val out = ByteArrayOutputStream()
        XlsxWriter.write(out, listOf(Sheet("Giderler", listOf("Tarih", "Tutar"), listOf(listOf(Cell.Date(LocalDate.of(2026, 12, 12)), Cell.Money(1_245_050))))))
        val names = mutableListOf<String>()
        var sheetXml = ""
        ZipInputStream(out.toByteArray().inputStream()).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                names += e.name
                if (e.name == "xl/worksheets/sheet1.xml") sheetXml = z.readBytes().toString(Charsets.UTF_8)
            }
        }
        assertTrue(names.containsAll(listOf("[Content_Types].xml", "_rels/.rels", "xl/workbook.xml", "xl/styles.xml", "xl/worksheets/sheet1.xml")))
        assertTrue(sheetXml.contains("<v>12450.50</v>"))
        assertTrue(sheetXml.contains("<v>46368</v>"))
        assertEquals("AA", XlsxWriter.columnName(26))
    }

    @Test fun bundleHashStable() {
        val core = DefaultData.seed(1, LocalDate.of(2026, 1, 1))
        val b = BackupBundle(createdAt = 5, core = core, years = mapOf("2026" to YearData(year = 2026)))
        val t1 = AppJson.encodeToString(BackupBundle.serializer(), b)
        val back = AppJson.decodeFromString(BackupBundle.serializer(), t1)
        assertEquals(t1, AppJson.encodeToString(BackupBundle.serializer(), back))
        assertNull(null)
    }
}
