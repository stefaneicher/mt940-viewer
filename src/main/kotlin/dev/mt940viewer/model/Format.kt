package dev.mt940viewer.model

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Display formatting (Swiss style: 12'600.00, 18.11.2026). */
object Format {
    private val AMOUNT = DecimalFormat("#,##0.00", DecimalFormatSymbols().apply {
        groupingSeparator = '\''
        decimalSeparator = '.'
    })
    private val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")
    private val SHORT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.")

    fun amount(v: BigDecimal): String = synchronized(AMOUNT) { AMOUNT.format(v.setScale(2, RoundingMode.HALF_UP)) }

    fun signed(v: BigDecimal): String = (if (v.signum() < 0) "−" else "+") + amount(v.abs())

    fun date(d: LocalDate?): String = d?.format(DATE) ?: "–"

    fun shortDate(d: LocalDate?): String = d?.format(SHORT) ?: "–"

    /** Groups an IBAN in blocks of four for display. */
    fun account(a: String?): String {
        if (a == null) return "–"
        val iban = a.substringBefore('/').trim()
        return if (Regex("^[A-Z]{2}\\d{2}[A-Z0-9]{8,30}$").matches(iban)) iban.chunked(4).joinToString(" ") else a
    }

    /** ISO 13616 mod-97 check; null when the account is not an IBAN. */
    fun ibanValid(a: String?): Boolean? {
        val iban = a?.substringBefore('/')?.trim() ?: return null
        if (!Regex("^[A-Z]{2}\\d{2}[A-Z0-9]{8,30}$").matches(iban)) return null
        val rearranged = iban.substring(4) + iban.substring(0, 4)
        var mod = 0
        for (c in rearranged) {
            val n = if (c.isDigit()) c - '0' else c - 'A' + 10
            mod = if (n >= 10) (mod * 100 + n) % 97 else (mod * 10 + n) % 97
        }
        return mod == 1
    }
}
