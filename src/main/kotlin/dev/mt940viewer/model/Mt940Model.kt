package dev.mt940viewer.model

import java.math.BigDecimal
import java.time.LocalDate

/** One tagged field, e.g. `:61:...`, possibly spanning several lines. Offsets are absolute in the document. */
data class Field(
    val tag: String,
    /** Field content without the tag; continuation lines are joined with '\n'. */
    val value: String,
    val startOffset: Int,
    val valueOffset: Int,
    val endOffset: Int,
    /** 0-based line of the tag. */
    val line: Int,
    /** Absolute offsets of the start of every line of the value (first entry = [valueOffset]). */
    val lineOffsets: List<Int>,
) {
    /** Absolute offset of an index inside [value]. */
    fun offsetOf(indexInValue: Int): Int {
        var remaining = indexInValue
        val lines = value.split('\n')
        for ((i, l) in lines.withIndex()) {
            if (remaining <= l.length) return lineOffsets[i] + remaining
            remaining -= l.length + 1
        }
        return endOffset
    }
}

enum class DebitCredit(val code: String, val label: String) {
    CREDIT("C", "Haben (Gutschrift)"),
    DEBIT("D", "Soll (Belastung)"),
    REVERSAL_CREDIT("RC", "Storno Haben"),
    REVERSAL_DEBIT("RD", "Storno Soll");

    /** Sign applied to the amount when computing the running balance. */
    val sign: Int get() = if (this == CREDIT || this == REVERSAL_DEBIT) 1 else -1
    val isCredit: Boolean get() = sign > 0

    companion object {
        fun of(code: String): DebitCredit? = entries.firstOrNull { it.code == code }
    }
}

data class Balance(
    val tag: String,
    val mark: DebitCredit,
    val date: LocalDate,
    val currency: String,
    val amount: BigDecimal,
    val field: Field,
    /** Absolute offsets of the amount inside the document. */
    val amountRange: IntRange,
) {
    val signed: BigDecimal get() = if (mark.isCredit) amount else amount.negate()
}

data class Transaction(
    val index: Int,
    val valueDate: LocalDate,
    val entryDate: LocalDate?,
    val mark: DebitCredit,
    val fundsCode: Char?,
    val amount: BigDecimal,
    /** Full type identification, e.g. `NTRF`. */
    val typeCode: String,
    val customerReference: String,
    val bankReference: String?,
    val supplementaryDetails: String?,
    val field61: Field,
    var field86: Field? = null,
) {
    val signed: BigDecimal get() = if (mark.sign > 0) amount else amount.negate()
    val information: String? get() = field86?.value?.replace('\n', ' ')?.trim()
    val typeLabel: String get() = TransactionTypes.label(typeCode)

    /** Counterparty heuristics: German `?32/?33` subfields, else the text before the first " / ". */
    val counterparty: String?
        get() {
            val info = field86?.value ?: return null
            val sub = Info86.parse(info)
            if (sub.isNotEmpty()) {
                val name = listOfNotNull(sub["32"], sub["33"]).joinToString("").trim()
                if (name.isNotEmpty()) return name
            }
            return info.replace('\n', ' ').substringBefore(" / ").trim().ifEmpty { null }
        }

    val purpose: String?
        get() {
            val info = field86?.value ?: return null
            val sub = Info86.parse(info)
            if (sub.isNotEmpty()) {
                val text = (20..29).mapNotNull { sub[it.toString()] }.joinToString("") +
                    (60..63).mapNotNull { sub[it.toString()] }.joinToString("")
                if (text.isNotBlank()) return text.trim()
            }
            val flat = info.replace('\n', ' ')
            return if (flat.contains(" / ")) flat.substringAfter(" / ").trim() else flat.trim()
        }
}

data class Statement(
    val transactionReference: String?,
    val relatedReference: String?,
    val account: String?,
    val statementNumber: String?,
    val opening: Balance?,
    val closing: Balance?,
    val closingAvailable: Balance?,
    val forwardAvailable: List<Balance>,
    val transactions: List<Transaction>,
    val fields: List<Field>,
    val information: String?,
) {
    val currency: String? get() = opening?.currency ?: closing?.currency
    val totalCredits: BigDecimal get() = transactions.filter { it.signed.signum() > 0 }.fold(BigDecimal.ZERO) { a, t -> a + t.signed }
    val totalDebits: BigDecimal get() = transactions.filter { it.signed.signum() < 0 }.fold(BigDecimal.ZERO) { a, t -> a + t.signed }

    /** Opening balance plus all movements, or null when there is no opening balance. */
    val expectedClosing: BigDecimal? get() = opening?.let { o -> transactions.fold(o.signed) { a, t -> a + t.signed } }

    val periodStart: LocalDate? get() = transactions.minOfOrNull { it.valueDate } ?: opening?.date
    val periodEnd: LocalDate? get() = closing?.date ?: transactions.maxOfOrNull { it.valueDate }
}

enum class Severity { ERROR, WARNING, INFO }

data class Problem(
    val severity: Severity,
    val message: String,
    val startOffset: Int,
    val endOffset: Int,
    /** When set, replacing the range with this text fixes the problem. */
    val replacement: String? = null,
    val fixText: String? = null,
)

data class ParseResult(val statements: List<Statement>, val problems: List<Problem>) {
    val transactions: List<Transaction> get() = statements.flatMap { it.transactions }

    fun transactionAt(offset: Int): Transaction? = transactions.firstOrNull { t ->
        offset in t.field61.startOffset..t.field61.endOffset ||
            t.field86?.let { offset in it.startOffset..it.endOffset } == true
    }

    fun statementAt(offset: Int): Statement? = statements.firstOrNull { s ->
        s.fields.isNotEmpty() && offset >= s.fields.first().startOffset && offset <= s.fields.last().endOffset
    }
}

/** German MT940 `:86:` structured subfields: `?20...?21...`. */
object Info86 {
    private val SUBFIELD = Regex("\\?(\\d{2})")

    fun parse(value: String): Map<String, String> {
        val flat = value.replace("\n", "")
        if (!flat.contains(Regex("^\\d{3}\\?|\\?\\d{2}"))) return emptyMap()
        val result = linkedMapOf<String, String>()
        val matches = SUBFIELD.findAll(flat).toList()
        if (matches.isEmpty()) return emptyMap()
        val prefix = flat.substring(0, matches.first().range.first)
        if (prefix.isNotEmpty()) result["GVC"] = prefix
        for ((i, m) in matches.withIndex()) {
            val end = if (i + 1 < matches.size) matches[i + 1].range.first else flat.length
            val key = m.groupValues[1]
            val text = flat.substring(m.range.last + 1, end)
            result[key] = (result[key] ?: "") + text
        }
        return result
    }

    fun label(code: String): String = when (code) {
        "GVC" -> "Geschäftsvorfall-Code"
        "00" -> "Buchungstext"
        "10" -> "Primanoten-Nr."
        in (20..29).map { it.toString() } -> "Verwendungszweck"
        "30" -> "BLZ / BIC Gegenpartei"
        "31" -> "Konto / IBAN Gegenpartei"
        "32", "33" -> "Name Gegenpartei"
        "34" -> "Textschlüsselergänzung"
        in (60..63).map { it.toString() } -> "Verwendungszweck (Forts.)"
        else -> "Subfeld ?$code"
    }
}

object TransactionTypes {
    private val LABELS = mapOf(
        "BNK" to "Bankgebühren / Wertschriften",
        "BOE" to "Wechsel",
        "BRF" to "Makler-Gebühr",
        "CAR" to "Wertschriften",
        "CAS" to "Barverkehr",
        "CHG" to "Gebühren",
        "CHK" to "Scheck",
        "CLR" to "Cash-Letter / Clearing",
        "CMI" to "Cash-Management",
        "CMN" to "Cash-Management Hinweis",
        "CMP" to "Kompensation",
        "CMS" to "Cash-Management Sweep",
        "CMT" to "Cash-Management Top-up",
        "CMZ" to "Cash-Management Zero-Balancing",
        "COL" to "Inkasso",
        "COM" to "Kommission",
        "CPN" to "Coupon",
        "DCR" to "Dokumentenakkreditiv",
        "DDT" to "Lastschrift",
        "DIS" to "Dokumenteninkasso",
        "DIV" to "Dividende",
        "EQA" to "Gleichwertiger Betrag",
        "EXT" to "Externe Überweisung",
        "FEX" to "Devisen",
        "INT" to "Zinsen",
        "LBX" to "Lockbox",
        "LDP" to "Kredit / Darlehen",
        "MAR" to "Margin",
        "MAT" to "Fälligkeit",
        "MGT" to "Verwaltungsgebühr",
        "MSC" to "Sonstiges",
        "NWI" to "Neuemission",
        "ODC" to "Überziehungsgebühr",
        "OPT" to "Optionen",
        "PCH" to "Kauf",
        "POP" to "Pfandbrief",
        "PRN" to "Kapitalrückzahlung",
        "REC" to "Quellensteuer-Rückerstattung",
        "RED" to "Rückzahlung",
        "RIG" to "Bezugsrechte",
        "RTI" to "Rücküberweisung",
        "SAL" to "Verkauf",
        "SEC" to "Wertschriften",
        "SLE" to "Wertschriftenleihe",
        "STO" to "Dauerauftrag",
        "STP" to "Stempelsteuer",
        "SUB" to "Zeichnung",
        "SWP" to "Swap",
        "TAX" to "Steuer",
        "TCK" to "Reisecheck",
        "TCM" to "Tripartite Collateral",
        "TRA" to "Wertschriftenhandel",
        "TRF" to "Überweisung",
        "TRN" to "Transfer",
        "UWC" to "Underwriting-Kommission",
        "VDA" to "Valutakorrektur",
        "WAR" to "Warrant",
    )

    fun label(code: String): String {
        if (code.length < 4) return code
        val prefix = when (code[0]) {
            'N' -> ""
            'F' -> "Erstbuchung: "
            'S' -> "SWIFT MT" + code.substring(1) + ""
            else -> ""
        }
        if (code[0] == 'S') return prefix
        return prefix + (LABELS[code.substring(1)] ?: code.substring(1))
    }
}
