package com.finanskokpit.core.text

import java.util.Locale

object TurkishNormalizer {
    private val TR = Locale("tr", "TR")

    /** "Sütaş", "SÜTAŞ", "sutas", " Sütaş. " -> "sutas" */
    fun normalize(input: String): String {
        val lower = input.trim().lowercase(TR)
        val sb = StringBuilder(lower.length)
        for (c in lower) {
            when (c) {
                'ç' -> sb.append('c')
                'ğ' -> sb.append('g')
                'ı' -> sb.append('i')
                'ö' -> sb.append('o')
                'ş' -> sb.append('s')
                'ü' -> sb.append('u')
                'â' -> sb.append('a')
                'î' -> sb.append('i')
                'û' -> sb.append('u')
                '̇' -> Unit // birleşik nokta (i̇)
                '.', ',', '-', '\'', '’', '"', '_' -> Unit
                else -> sb.append(c)
            }
        }
        return sb.toString().trim().replace(Regex("\\s+"), " ")
    }
}
