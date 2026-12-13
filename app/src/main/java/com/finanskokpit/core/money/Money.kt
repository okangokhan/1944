package com.finanskokpit.core.money

import kotlin.math.abs

/**
 * Tüm para hesapları kuruş cinsinden Long ile yapılır.
 * Oranlar baz puan (bps): %100 = 10_000.
 */
object MoneyMath {
    const val BPS_FULL = 10_000L

    /** a * b / divisor, simetrik HALF_UP (yarım birim sıfırdan uzağa). Taşmada ArithmeticException. */
    fun mulDivHalfUp(a: Long, b: Long, divisor: Long): Long {
        require(divisor != 0L) { "Bölen sıfır olamaz" }
        val product = Math.multiplyExact(a, b)
        if (product == 0L) return 0L
        val negative = (product < 0L) != (divisor < 0L)
        val p = abs(product)
        val d = abs(divisor)
        val q = p / d
        val r = p % d
        val rounded = if (r >= d - r) q + 1 else q
        return if (negative) -rounded else rounded
    }

    fun commission(gross: Long, bps: Int): Long = mulDivHalfUp(gross, bps.toLong(), BPS_FULL)

    /** part / whole oranı (bps). whole == 0 ise null. */
    fun ratioBps(part: Long, whole: Long): Long? =
        if (whole == 0L) null else mulDivHalfUp(part, BPS_FULL, whole)

    /** (current - previous) / |previous| (bps). previous == 0 ise null. */
    fun changeBps(current: Long, previous: Long): Long? =
        if (previous == 0L) null else mulDivHalfUp(Math.subtractExact(current, previous), BPS_FULL, abs(previous))

    fun sum(values: Iterable<Long>): Long {
        var total = 0L
        for (v in values) total = Math.addExact(total, v)
        return total
    }
}

inline fun <T> Iterable<T>.sumOfKurus(selector: (T) -> Long): Long {
    var total = 0L
    for (item in this) total = Math.addExact(total, selector(item))
    return total
}

sealed interface ParseResult {
    data class Ok(val value: Long) : ParseResult
    data class Error(val message: String) : ParseResult
}

fun ParseResult.valueOrNull(): Long? = (this as? ParseResult.Ok)?.value

object NumberParser {
    private fun isDigits(s: String) = s.isNotEmpty() && s.all { it in '0'..'9' }

    /**
     * Türkçe biçimli sayıyı ölçekli tam sayıya çevirir. Double kullanılmaz.
     * @param dotIsDecimal true ise nokta ondalık ayırıcı sayılır (miktar/oran için), binlik ayırıcı kabul edilmez.
     *                     false ise nokta binlik ayırıcıdır; yalnızca tek nokta ve ardından 1-2 hane varsa ondalık sayılır.
     */
    fun parseScaled(
        input: String,
        decimals: Int,
        maxIntegerDigits: Int,
        allowZero: Boolean = false,
        allowNegative: Boolean = false,
        dotIsDecimal: Boolean = false,
    ): ParseResult {
        var s = input.trim()
            .replace("₺", "").replace("%", "")
            .replace(" ", "").replace(" ", "")
        if (s.isEmpty()) return ParseResult.Error("Değer girin")
        var negative = false
        if (s.startsWith("-") || s.startsWith("−")) {
            if (!allowNegative) return ParseResult.Error("Negatif değer girilemez")
            negative = true
            s = s.substring(1)
        }
        val dotCount = s.count { it == '.' }
        val commaCount0 = s.count { it == ',' }
        if (commaCount0 == 0 && dotCount == 1) {
            val after = s.length - s.indexOf('.') - 1
            if (dotIsDecimal || (after in 1..2 && decimals >= after)) {
                s = s.replace('.', ',')
            }
        } else if (dotIsDecimal && dotCount > 0) {
            return ParseResult.Error("Ondalık için virgül kullanın")
        }
        val commaCount = s.count { it == ',' }
        if (commaCount > 1) return ParseResult.Error("Birden fazla virgül var")
        val intPart: String
        val fracPart: String
        if (commaCount == 1) {
            val i = s.indexOf(',')
            intPart = s.substring(0, i)
            fracPart = s.substring(i + 1)
        } else {
            intPart = s
            fracPart = ""
        }
        if (fracPart.length > decimals) {
            return ParseResult.Error(if (decimals == 0) "Ondalık girilemez" else "En fazla $decimals ondalık basamak")
        }
        if (fracPart.isNotEmpty() && !isDigits(fracPart)) return ParseResult.Error("Geçersiz karakter")
        if (intPart.isEmpty()) return ParseResult.Error("Geçerli bir değer girin")
        val digits = if (intPart.contains('.')) {
            val groups = intPart.split('.')
            val ok = groups.first().length in 1..3 &&
                groups.drop(1).all { it.length == 3 } &&
                groups.all { isDigits(it) }
            if (!ok) return ParseResult.Error("Binlik ayırıcı hatalı (ondalık için virgül kullanın)")
            groups.joinToString("")
        } else {
            if (!isDigits(intPart)) return ParseResult.Error("Geçersiz karakter")
            intPart
        }
        val trimmed = digits.trimStart('0').ifEmpty { "0" }
        if (trimmed.length > maxIntegerDigits) return ParseResult.Error("Değer çok büyük")
        var scale = 1L
        repeat(decimals) { scale *= 10 }
        val frac = if (decimals == 0) 0L else fracPart.padEnd(decimals, '0').toLong()
        val value = trimmed.toLong() * scale + frac
        if (value == 0L && !allowZero) return ParseResult.Error("Değer sıfır olamaz")
        return ParseResult.Ok(if (negative) -value else value)
    }

    /** "12.450,50" -> 1_245_050 kuruş. Üst sınır 999.999.999,99 ₺. */
    fun parseMoney(input: String, allowZero: Boolean = false, allowNegative: Boolean = false): ParseResult =
        parseScaled(input, 2, 9, allowZero, allowNegative)

    /** "2,5" -> 2_500 (mili-birim). */
    fun parseQuantityMilli(input: String): ParseResult = parseScaled(input, 3, 9, dotIsDecimal = true)

    /** "%2,5" -> 250 bps. */
    fun parseRateBps(input: String): ParseResult {
        val r = parseScaled(input, 2, 3, allowZero = true, dotIsDecimal = true)
        if (r is ParseResult.Ok && r.value > 10_000) return ParseResult.Error("Oran %0 ile %100 arasında olmalı")
        return r
    }
}

object Fmt {
    fun groupThousands(n: Long): String {
        val s = n.toString()
        val sb = StringBuilder(s.length + s.length / 3)
        for ((i, c) in s.withIndex()) {
            if (i > 0 && (s.length - i) % 3 == 0) sb.append('.')
            sb.append(c)
        }
        return sb.toString()
    }

    /** 1_245_000 -> "12.450,00 ₺" */
    fun money(kurus: Long, symbol: Boolean = true): String {
        val negative = kurus < 0
        val a = abs(kurus)
        val text = groupThousands(a / 100) + "," + (a % 100).toString().padStart(2, '0')
        return (if (negative) "−" else "") + text + if (symbol) " ₺" else ""
    }

    /** Kuruşsuz, yuvarlanmış: "12.450 ₺" */
    fun moneyWhole(kurus: Long): String {
        val lira = MoneyMath.mulDivHalfUp(kurus, 1, 100)
        return (if (lira < 0) "−" else "") + groupThousands(abs(lira)) + " ₺"
    }

    /** Dar alanlar için kısa biçim: 950 ₺, 12,4B ₺, 1,2M ₺ */
    fun moneyCompact(kurus: Long): String {
        val lira = MoneyMath.mulDivHalfUp(kurus, 1, 100)
        val a = abs(lira)
        val sign = if (lira < 0) "−" else ""
        return when {
            a >= 1_000_000 -> {
                val t = MoneyMath.mulDivHalfUp(a, 1, 100_000)
                sign + groupThousands(t / 10) + (if (t % 10 != 0L) ",${t % 10}" else "") + "M ₺"
            }
            a >= 10_000 -> sign + groupThousands(MoneyMath.mulDivHalfUp(a, 1, 1_000)) + "B ₺"
            a >= 1_000 -> {
                val t = MoneyMath.mulDivHalfUp(a, 1, 100)
                sign + (t / 10) + (if (t % 10 != 0L) ",${t % 10}" else "") + "B ₺"
            }
            else -> "$sign$a ₺"
        }
    }

    /** Giriş alanına yazılabilir biçim: "12450,00" */
    fun moneyInput(kurus: Long): String {
        val a = abs(kurus)
        val frac = a % 100
        return (if (kurus < 0) "-" else "") + (a / 100).toString() + if (frac == 0L) "" else "," + frac.toString().padStart(2, '0')
    }

    fun scaled(value: Long, decimals: Int, trimZeros: Boolean = true): String {
        var scale = 1L
        repeat(decimals) { scale *= 10 }
        val a = abs(value)
        val intPart = groupThousands(a / scale)
        var frac = if (decimals == 0) "" else (a % scale).toString().padStart(decimals, '0')
        if (trimZeros) frac = frac.trimEnd('0')
        return (if (value < 0) "−" else "") + intPart + if (frac.isEmpty()) "" else ",$frac"
    }

    fun quantity(milli: Long): String = scaled(milli, 3)

    fun quantityInput(milli: Long): String {
        val s = scaled(milli, 3)
        return s.replace(".", "")
    }

    /** 250 -> "%2,5" */
    fun rate(bps: Int): String = "%" + scaled(bps.toLong(), 2)

    fun rateInput(bps: Int): String = scaled(bps.toLong(), 2)

    /** bps -> "%9,2", signed ise "+%9,2" / "−%3,1" */
    fun percent(bps: Long, signed: Boolean = false): String {
        val tenths = MoneyMath.mulDivHalfUp(bps, 1, 10)
        val a = abs(tenths)
        val body = "%" + groupThousands(a / 10) + "," + (a % 10)
        return when {
            tenths < 0 -> "−$body"
            signed && tenths > 0 -> "+$body"
            else -> body
        }
    }
}
