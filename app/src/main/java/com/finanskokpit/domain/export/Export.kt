package com.finanskokpit.domain.export

import com.finanskokpit.core.money.Fmt
import com.finanskokpit.core.time.TrDate
import com.finanskokpit.data.model.ExpenseEntry
import com.finanskokpit.data.model.IncomeEntry
import com.finanskokpit.data.model.PaymentStatus
import com.finanskokpit.domain.Ledger
import com.finanskokpit.domain.calculator.UnitPricing
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.abs

sealed interface Cell {
    data class Text(val value: String) : Cell
    data class Money(val kurus: Long) : Cell
    data class Date(val date: LocalDate) : Cell
    data class Number(val value: Long) : Cell
    data object Empty : Cell
}

data class Sheet(val name: String, val columns: List<String>, val rows: List<List<Cell>>)

private fun xmlEscape(s: String): String {
    val sb = StringBuilder(s.length)
    for (c in s) {
        when (c) {
            '&' -> sb.append("&amp;")
            '<' -> sb.append("&lt;")
            '>' -> sb.append("&gt;")
            '"' -> sb.append("&quot;")
            '\'' -> sb.append("&apos;")
            else -> if (c.code >= 0x20 || c == '\t' || c == '\n' || c == '\r') sb.append(c)
        }
    }
    return sb.toString()
}

fun kurusDecimal(k: Long): String {
    val a = abs(k)
    return (if (k < 0) "-" else "") + (a / 100) + "." + (a % 100).toString().padStart(2, '0')
}

/** Minimal OOXML (.xlsx) yazıcı. Tutarlar sayısal hücre, tarihler gerçek Excel tarihi. */
object XlsxWriter {
    private val EXCEL_EPOCH: LocalDate = LocalDate.of(1899, 12, 30)

    fun columnName(index: Int): String {
        var n = index + 1
        val sb = StringBuilder()
        while (n > 0) {
            val rem = (n - 1) % 26
            sb.insert(0, ('A' + rem))
            n = (n - 1) / 26
        }
        return sb.toString()
    }

    private fun sheetName(name: String): String =
        name.replace(Regex("[\\[\\]:*?/\\\\]"), " ").take(31).ifBlank { "Sayfa" }

    fun write(out: OutputStream, sheets: List<Sheet>) {
        val zip = ZipOutputStream(out)
        fun put(path: String, content: String) {
            zip.putNextEntry(ZipEntry(path))
            zip.write(content.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        val ct = StringBuilder()
        ct.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        ct.append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        ct.append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
        ct.append("""<Default Extension="xml" ContentType="application/xml"/>""")
        ct.append("""<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""")
        ct.append("""<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""")
        sheets.indices.forEach {
            ct.append("""<Override PartName="/xl/worksheets/sheet${it + 1}.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""")
        }
        ct.append("</Types>")
        put("[Content_Types].xml", ct.toString())

        put(
            "_rels/.rels",
            """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>""",
        )

        val wb = StringBuilder()
        wb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        wb.append("""<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets>""")
        val usedNames = mutableSetOf<String>()
        sheets.forEachIndexed { i, s ->
            var n = sheetName(s.name)
            var k = 2
            while (!usedNames.add(n.lowercase())) n = sheetName(s.name).take(28) + " " + k++
            wb.append("""<sheet name="${xmlEscape(n)}" sheetId="${i + 1}" r:id="rId${i + 1}"/>""")
        }
        wb.append("</sheets></workbook>")
        put("xl/workbook.xml", wb.toString())

        val rels = StringBuilder()
        rels.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        sheets.indices.forEach {
            rels.append("""<Relationship Id="rId${it + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet${it + 1}.xml"/>""")
        }
        rels.append("""<Relationship Id="rId${sheets.size + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
        rels.append("</Relationships>")
        put("xl/_rels/workbook.xml.rels", rels.toString())

        put(
            "xl/styles.xml",
            """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""" +
                """<numFmts count="2"><numFmt numFmtId="164" formatCode="#,##0.00 &quot;₺&quot;"/><numFmt numFmtId="165" formatCode="dd.mm.yyyy"/></numFmts>""" +
                """<fonts count="2"><font><sz val="11"/><name val="Calibri"/></font><font><b/><sz val="11"/><name val="Calibri"/></font></fonts>""" +
                """<fills count="2"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill></fills>""" +
                """<borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>""" +
                """<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>""" +
                """<cellXfs count="4"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>""" +
                """<xf numFmtId="164" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/>""" +
                """<xf numFmtId="165" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/>""" +
                """<xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0" applyFont="1"/></cellXfs>""" +
                """<cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles></styleSheet>""",
        )

        sheets.forEachIndexed { i, s ->
            val sb = StringBuilder()
            sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
            sb.append("""<sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews>""")
            sb.append("<cols>")
            s.columns.indices.forEach { c -> sb.append("""<col min="${c + 1}" max="${c + 1}" width="18" customWidth="1"/>""") }
            sb.append("</cols><sheetData>")
            sb.append("""<row r="1">""")
            s.columns.forEachIndexed { c, title ->
                sb.append("""<c r="${columnName(c)}1" t="inlineStr" s="3"><is><t>${xmlEscape(title)}</t></is></c>""")
            }
            sb.append("</row>")
            s.rows.forEachIndexed { r, row ->
                val rn = r + 2
                sb.append("""<row r="$rn">""")
                row.forEachIndexed { c, cell ->
                    val ref = "${columnName(c)}$rn"
                    when (cell) {
                        is Cell.Text -> sb.append("""<c r="$ref" t="inlineStr"><is><t xml:space="preserve">${xmlEscape(cell.value)}</t></is></c>""")
                        is Cell.Money -> sb.append("""<c r="$ref" s="1"><v>${kurusDecimal(cell.kurus)}</v></c>""")
                        is Cell.Date -> sb.append("""<c r="$ref" s="2"><v>${ChronoUnit.DAYS.between(EXCEL_EPOCH, cell.date)}</v></c>""")
                        is Cell.Number -> sb.append("""<c r="$ref"><v>${cell.value}</v></c>""")
                        Cell.Empty -> Unit
                    }
                }
                sb.append("</row>")
            }
            sb.append("</sheetData></worksheet>")
            put("xl/worksheets/sheet${i + 1}.xml", sb.toString())
        }
        zip.finish()
        zip.flush()
    }
}

/** UTF-8 BOM, ';' ayraç, CRLF, ondalık virgül, binlik ayırıcı yok. */
object CsvWriter {
    private fun escape(s: String): String {
        var v = s
        if (v.isNotEmpty() && v[0] in charArrayOf('=', '+', '-', '@')) v = "'$v"
        return if (v.any { it == ';' || it == '"' || it == '\n' || it == '\r' }) "\"" + v.replace("\"", "\"\"") + "\"" else v
    }

    fun cellText(cell: Cell): String = when (cell) {
        is Cell.Text -> escape(cell.value)
        is Cell.Money -> kurusDecimal(cell.kurus).replace('.', ',')
        is Cell.Date -> TrDate.date(cell.date)
        is Cell.Number -> cell.value.toString()
        Cell.Empty -> ""
    }

    fun write(out: OutputStream, sheet: Sheet) {
        out.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
        val w = OutputStreamWriter(out, Charsets.UTF_8)
        w.write(sheet.columns.joinToString(";") { escape(it) })
        w.write("\r\n")
        for (row in sheet.rows) {
            w.write(row.joinToString(";") { cellText(it) })
            w.write("\r\n")
        }
        w.flush()
    }
}

// ---------------- Rapor filtreleri ----------------

enum class KindFilter(val label: String) { ALL("Tümü"), INCOME("Gelir"), EXPENSE("Gider") }
enum class StatusFilter(val label: String) { ALL("Tümü"), PAID("Ödendi"), PARTIAL("Kısmi"), UNPAID("Vadeli"), OVERDUE("Vadesi Geçmiş") }

data class ReportFilter(
    val from: LocalDate,
    val to: LocalDate,
    val kind: KindFilter = KindFilter.ALL,
    val categoryId: String? = null,
    val supplierId: String? = null,
    val status: StatusFilter = StatusFilter.ALL,
    val accountId: String? = null,
)

data class SupplierCard(
    val supplierId: String,
    val name: String,
    val total: Long,
    val paid: Long,
    val remaining: Long,
    val overdue: Long,
    val count: Int,
    val priceHistory: List<Pair<LocalDate, Long>>,
)

object Reports {
    fun filterIncomes(ledger: Ledger, f: ReportFilter): List<IncomeEntry> {
        if (f.kind == KindFilter.EXPENSE || f.categoryId != null || f.supplierId != null || f.status != StatusFilter.ALL) return emptyList()
        return ledger.incomesBetween(f.from, f.to)
            .filter { f.accountId == null || it.accountId == f.accountId }
            .sortedWith(compareBy({ it.date }, { it.createdAt }))
    }

    fun filterExpenses(ledger: Ledger, f: ReportFilter, today: LocalDate): List<ExpenseEntry> {
        if (f.kind == KindFilter.INCOME) return emptyList()
        return ledger.expensesBetween(f.from, f.to)
            .filter { f.categoryId == null || it.categoryId == f.categoryId || it.subCategoryId == f.categoryId }
            .filter { f.supplierId == null || it.supplierId == f.supplierId }
            .filter { f.accountId == null || it.payments.any { p -> p.accountId == f.accountId } }
            .filter {
                when (f.status) {
                    StatusFilter.ALL -> true
                    StatusFilter.PAID -> it.status == PaymentStatus.ODENDI
                    StatusFilter.PARTIAL -> it.status == PaymentStatus.KISMI
                    StatusFilter.UNPAID -> it.status == PaymentStatus.VADELI
                    StatusFilter.OVERDUE -> it.isOverdue(today)
                }
            }
            .sortedWith(compareBy({ it.date }, { it.createdAt }))
    }

    fun incomeSheet(ledger: Ledger, list: List<IncomeEntry>) = Sheet(
        "Gelirler",
        listOf("Tarih", "Kanal", "Brüt", "Komisyon Oranı (%)", "Komisyon", "Net", "Hesaba Geçiş", "Hesap", "Not"),
        list.map {
            listOf(
                Cell.Date(it.date), Cell.Text(it.channel.label), Cell.Money(it.grossAmount),
                Cell.Text(Fmt.scaled(it.appliedCommissionBps.toLong(), 2)), Cell.Money(Ledger.commission(it)),
                Cell.Money(Ledger.net(it)), Cell.Date(ledger.settlementDate(it)), Cell.Text(ledger.accountName(it.accountId)),
                Cell.Text(it.note ?: ""),
            )
        },
    )

    fun expenseSheet(ledger: Ledger, list: List<ExpenseEntry>, today: LocalDate) = Sheet(
        "Giderler",
        listOf("Tarih", "Kategori", "Alt Kategori", "Tedarikçi", "Tutar", "Ödenen", "Kalan", "Durum", "Vade", "Miktar", "Birim", "Birim Fiyat", "Not"),
        list.map { e ->
            val up = UnitPricing.infoFor(ledger, e)
            listOf(
                Cell.Date(e.date), Cell.Text(ledger.categoryName(e.categoryId)),
                Cell.Text(e.subCategoryId?.let { ledger.categoryName(it) } ?: ""),
                Cell.Text(e.supplierId?.let { ledger.supplierName(it) } ?: ""),
                Cell.Money(e.amount), Cell.Money(e.paidTotal), Cell.Money(e.remaining),
                Cell.Text(if (e.isOverdue(today)) "Vadesi Geçmiş" else e.status.label),
                e.dueDate?.let { Cell.Date(it) } ?: Cell.Empty,
                e.quantityMilli?.let { Cell.Text(Fmt.quantity(it)) } ?: Cell.Empty,
                Cell.Text(e.unit?.label ?: ""),
                up?.let { Cell.Money(it.unitPrice) } ?: Cell.Empty,
                Cell.Text(e.note ?: ""),
            )
        },
    )

    fun paymentSheet(ledger: Ledger, list: List<ExpenseEntry>) = Sheet(
        "Ödemeler",
        listOf("Ödeme Tarihi", "Tutar", "Hesap", "Gider Tarihi", "Kategori", "Tedarikçi", "Not"),
        list.flatMap { e ->
            e.payments.sortedBy { it.date.toEpochDay() }.map { p ->
                listOf(
                    Cell.Date(p.date), Cell.Money(p.amount), Cell.Text(ledger.accountName(p.accountId)),
                    Cell.Date(e.date), Cell.Text(ledger.categoryName(e.categoryId)),
                    Cell.Text(e.supplierId?.let { ledger.supplierName(it) } ?: ""), Cell.Text(p.note ?: ""),
                )
            }
        },
    )

    fun summarySheet(incomes: List<IncomeEntry>, expenses: List<ExpenseEntry>, f: ReportFilter): Sheet {
        val gross = incomes.sumOf { it.grossAmount }
        val com = incomes.sumOf { Ledger.commission(it) }
        val exp = expenses.sumOf { it.amount }
        val paid = expenses.sumOf { it.paidTotal }
        return Sheet(
            "Özet", listOf("Kalem", "Değer"),
            listOf(
                listOf(Cell.Text("Başlangıç"), Cell.Date(f.from)),
                listOf(Cell.Text("Bitiş"), Cell.Date(f.to)),
                listOf(Cell.Text("Brüt Gelir"), Cell.Money(gross)),
                listOf(Cell.Text("POS & Online Komisyonları"), Cell.Money(com)),
                listOf(Cell.Text("Net Gelir"), Cell.Money(gross - com)),
                listOf(Cell.Text("Toplam Gider"), Cell.Money(exp)),
                listOf(Cell.Text("Ödenen Gider"), Cell.Money(paid)),
                listOf(Cell.Text("Kalan Borç"), Cell.Money(exp - paid)),
                listOf(Cell.Text("Net Kâr"), Cell.Money(gross - com - exp)),
            ),
        )
    }

    /** CSV için tek tablo: gelir ve gider hareketleri. */
    fun movementSheet(ledger: Ledger, incomes: List<IncomeEntry>, expenses: List<ExpenseEntry>, today: LocalDate): Sheet {
        data class R(val date: LocalDate, val created: Long, val cells: List<Cell>)
        val rows = mutableListOf<R>()
        for (i in incomes) rows += R(
            i.date, i.createdAt,
            listOf(
                Cell.Date(i.date), Cell.Text("Gelir"), Cell.Text(i.channel.label), Cell.Text(""),
                Cell.Money(i.grossAmount), Cell.Money(Ledger.commission(i)), Cell.Money(Ledger.net(i)),
                Cell.Money(0), Cell.Text(""), Cell.Text(ledger.accountName(i.accountId)), Cell.Text(i.note ?: ""),
            ),
        )
        for (e in expenses) rows += R(
            e.date, e.createdAt,
            listOf(
                Cell.Date(e.date), Cell.Text("Gider"), Cell.Text(ledger.categoryName(e.categoryId)),
                Cell.Text(e.supplierId?.let { ledger.supplierName(it) } ?: ""),
                Cell.Money(e.amount), Cell.Money(0), Cell.Money(-e.amount), Cell.Money(e.remaining),
                Cell.Text(if (e.isOverdue(today)) "Vadesi Geçmiş" else e.status.label),
                Cell.Text(e.payments.map { ledger.accountName(it.accountId) }.distinct().joinToString(", ")),
                Cell.Text(e.note ?: ""),
            ),
        )
        return Sheet(
            "Hareketler",
            listOf("Tarih", "Tür", "Kanal/Kategori", "Tedarikçi", "Tutar", "Komisyon", "Net Etki", "Kalan Borç", "Durum", "Hesap", "Not"),
            rows.sortedWith(compareBy({ it.date }, { it.created })).map { it.cells },
        )
    }

    fun supplierCards(ledger: Ledger, from: LocalDate, to: LocalDate, today: LocalDate): List<SupplierCard> =
        ledger.expensesBetween(from, to).filter { it.supplierId != null }.groupBy { it.supplierId!! }.map { (sid, list) ->
            SupplierCard(
                supplierId = sid,
                name = ledger.supplierName(sid),
                total = list.sumOf { it.amount },
                paid = list.sumOf { it.paidTotal },
                remaining = list.sumOf { it.remaining },
                overdue = list.filter { it.isOverdue(today) }.sumOf { it.remaining },
                count = list.size,
                priceHistory = list.sortedBy { it.date.toEpochDay() }.mapNotNull { e -> UnitPricing.infoFor(ledger, e)?.let { e.date to it.unitPrice } },
            )
        }.sortedByDescending { it.total }
}
