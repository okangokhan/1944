package com.finanskokpit.core.time

import java.time.Clock
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter

interface AppClock {
    fun today(): LocalDate
    fun nowMillis(): Long
}

val ISTANBUL: ZoneId = ZoneId.of("Europe/Istanbul")

class SystemAppClock(private val zone: ZoneId = ISTANBUL) : AppClock {
    override fun today(): LocalDate = LocalDate.now(Clock.system(zone))
    override fun nowMillis(): Long = System.currentTimeMillis()
}

class FixedAppClock(var date: LocalDate, var millis: Long = 1_000_000L) : AppClock {
    override fun today(): LocalDate = date
    override fun nowMillis(): Long = millis
}

object DateRules {
    /** Kural günü ayda yoksa ayın son günü: 31 -> Şubat 28/29, Nisan 30. */
    fun clampDay(ym: YearMonth, day: Int): LocalDate = ym.atDay(minOf(maxOf(day, 1), ym.lengthOfMonth()))

    fun isWeekend(d: LocalDate): Boolean = d.dayOfWeek == DayOfWeek.SATURDAY || d.dayOfWeek == DayOfWeek.SUNDAY

    fun isBusinessDay(d: LocalDate, holidays: Set<LocalDate>): Boolean = !isWeekend(d) && d !in holidays

    fun nextBusinessDayOnOrAfter(d: LocalDate, holidays: Set<LocalDate>): LocalDate {
        var x = d
        var guard = 0
        while (!isBusinessDay(x, holidays) && guard < 400) {
            x = x.plusDays(1)
            guard++
        }
        return x
    }

    fun addBusinessDays(d: LocalDate, n: Int, holidays: Set<LocalDate>): LocalDate {
        var x = d
        var left = n
        var guard = 0
        while (left > 0 && guard < 2000) {
            x = x.plusDays(1)
            if (isBusinessDay(x, holidays)) left--
            guard++
        }
        return x
    }

    fun parseHolidays(list: List<String>): Set<LocalDate> =
        list.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.toSet()
}

object TrDate {
    private val dateFmt = DateTimeFormatter.ofPattern("dd.MM.yyyy")
    private val shortFmt = DateTimeFormatter.ofPattern("dd.MM")
    val MONTHS = listOf("Ocak", "Şubat", "Mart", "Nisan", "Mayıs", "Haziran", "Temmuz", "Ağustos", "Eylül", "Ekim", "Kasım", "Aralık")
    val MONTHS_SHORT = listOf("Oca", "Şub", "Mar", "Nis", "May", "Haz", "Tem", "Ağu", "Eyl", "Eki", "Kas", "Ara")
    val DAYS = listOf("Pazartesi", "Salı", "Çarşamba", "Perşembe", "Cuma", "Cumartesi", "Pazar")
    val DAYS_SHORT = listOf("Pzt", "Sal", "Çar", "Per", "Cum", "Cmt", "Paz")

    fun date(d: LocalDate): String = d.format(dateFmt)
    fun short(d: LocalDate): String = d.format(shortFmt)
    fun month(ym: YearMonth): String = "${MONTHS[ym.monthValue - 1]} ${ym.year}"
    fun dayName(d: LocalDate): String = DAYS[d.dayOfWeek.value - 1]
    fun dayShort(d: LocalDate): String = DAYS_SHORT[d.dayOfWeek.value - 1]
    fun withDay(d: LocalDate): String = "${date(d)} ${dayName(d)}"
    fun dateTime(millis: Long): String {
        val z = java.time.Instant.ofEpochMilli(millis).atZone(ISTANBUL)
        return z.format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm"))
    }
}
