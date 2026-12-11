package dev.mt940viewer.model

import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Tolerant MT940 parser. Works on raw files (with or without SWIFT `{1:}{2:}{4:` envelopes)
 * and never throws: everything it cannot understand becomes a [Problem] with a document range.
 */
object Mt940Parser {
    private const val BLOCK4 = "{4:"
    private const val MSG_BAD_BALANCE = "Ungültiger Saldo – erwartet: D/C, JJMMTT, Währung, Betrag (z. B. C261130CHF1234,50)"
    private const val MSG_BAD_LINE61 = "Ungültige Umsatzzeile – Format: 6!n[4!n]2a[1!a]15d1!a3!c16x[//16x]"
    private val TAG = Regex("^:(\\d{2}[A-Z]?):")
    private val BALANCE = Regex("^(C|D)(\\d{6})([A-Z]{3})(\\d{1,15}(?:,\\d{0,2})?)\\s*$")
    private val LINE61 = Regex("^(\\d{6})(\\d{4})?(RC|RD|C|D)([A-Z])?(\\d{1,15},\\d{0,2})([NSF][A-Z0-9]{3})(.*)$")

    private class FieldBuilder(val tag: String, val startOffset: Int, val valueOffset: Int, val line: Int) {
        val parts = mutableListOf<String>()
        val lineOffsets = mutableListOf<Int>()
        var endOffset = valueOffset
        fun build() = Field(tag, parts.joinToString("\n"), startOffset, valueOffset, endOffset, line, lineOffsets.toList())
    }

    /** Splits the text into fields and groups them into statements (one group per `:20:` or SWIFT block). */
    private class FieldCollector {
        val groups = mutableListOf<List<Field>>()
        private var group = mutableListOf<Field>()
        private var current: FieldBuilder? = null

        fun closeField() {
            current?.let { group.add(it.build()) }
            current = null
        }

        fun closeGroup() {
            closeField()
            if (group.isNotEmpty()) groups.add(group)
            group = mutableListOf()
        }

        /** Handles one line; [lineStart]..[contentEnd] excludes the line break. */
        fun line(text: CharSequence, lineStart: Int, contentEnd: Int, lineNo: Int) {
            val raw = text.subSequence(lineStart, contentEnd).toString()
            val block4 = raw.indexOf(BLOCK4)
            val contentStart = when {
                block4 >= 0 -> {
                    closeGroup()
                    lineStart + block4 + BLOCK4.length
                }
                raw.startsWith("{") -> {
                    closeGroup()
                    return
                }
                else -> lineStart
            }
            val content = text.subSequence(contentStart, contentEnd).toString()
            val trimmed = content.trim()
            if (trimmed == "-" || trimmed.startsWith("-}")) {
                closeGroup()
                return
            }
            val m = TAG.find(content)
            if (m != null) {
                startField(m, content, contentStart, contentEnd, lineNo)
            } else if (content.isNotEmpty()) {
                current?.let {
                    it.parts.add(content)
                    it.lineOffsets.add(contentStart)
                    it.endOffset = contentEnd
                }
            }
        }

        private fun startField(m: MatchResult, content: String, contentStart: Int, contentEnd: Int, lineNo: Int) {
            val tag = m.groupValues[1]
            if (tag == "20") closeGroup() else closeField()
            current = FieldBuilder(tag, contentStart, contentStart + m.value.length, lineNo).apply {
                parts.add(content.substring(m.value.length))
                lineOffsets.add(valueOffset)
                endOffset = contentEnd
            }
        }
    }

    fun parse(text: CharSequence): ParseResult {
        val collector = FieldCollector()
        var lineStart = 0
        var lineNo = 0
        val len = text.length
        while (lineStart <= len) {
            var lineEnd = lineStart
            while (lineEnd < len && text[lineEnd] != '\n') lineEnd++
            val contentEnd = if (lineEnd > lineStart && text[lineEnd - 1] == '\r') lineEnd - 1 else lineEnd
            collector.line(text, lineStart, contentEnd, lineNo)
            if (lineEnd >= len) break
            lineStart = lineEnd + 1
            lineNo++
        }
        collector.closeGroup()

        val problems = mutableListOf<Problem>()
        val statements = collector.groups.map { buildStatement(it, problems) }
        return ParseResult(statements, problems)
    }

    private fun buildStatement(fields: List<Field>, problems: MutableList<Problem>): Statement {
        var ref: String? = null
        var related: String? = null
        var account: String? = null
        var number: String? = null
        var opening: Balance? = null
        var closing: Balance? = null
        var available: Balance? = null
        val forward = mutableListOf<Balance>()
        val transactions = mutableListOf<Transaction>()
        var info: String? = null
        var last: Field? = null

        for (f in fields) {
            when (f.tag) {
                "20" -> ref = f.value.trim()
                "21" -> related = f.value.trim()
                "25" -> account = f.value.trim()
                "28", "28C" -> number = f.value.trim()
                "60F", "60M" -> opening = parseBalance(f, problems)
                "62F", "62M" -> closing = parseBalance(f, problems)
                "64" -> available = parseBalance(f, problems)
                "65" -> parseBalance(f, problems)?.let { forward.add(it) }
                "61" -> parseTransaction(f, transactions.size, problems)?.let { transactions.add(it) }
                "86" -> {
                    val t = transactions.lastOrNull()
                    if (last?.tag == "61" && t != null && t.field61 === last) t.field86 = f else info = f.value
                }
            }
            last = f
        }

        val statement = Statement(ref, related, account, number, opening, closing, available, forward, transactions, fields, info)
        validate(statement, problems)
        return statement
    }

    private fun validate(s: Statement, problems: MutableList<Problem>) {
        val first = s.fields.firstOrNull() ?: return
        fun missing(what: String) = problems.add(
            Problem(Severity.WARNING, "Auszug ohne $what", first.startOffset, first.valueOffset)
        )
        if (s.transactionReference == null) missing("Referenz (:20:)")
        if (s.account == null) missing("Kontobezeichnung (:25:)")
        if (s.opening == null) missing("Anfangssaldo (:60F:/:60M:)")
        if (s.closing == null) missing("Schlusssaldo (:62F:/:62M:)")

        val opening = s.opening ?: return
        val closing = s.closing ?: return
        if (opening.currency != closing.currency) {
            problems.add(
                Problem(
                    Severity.WARNING,
                    "Währung des Schlusssaldos (${closing.currency}) weicht vom Anfangssaldo (${opening.currency}) ab",
                    closing.field.valueOffset, closing.field.endOffset,
                )
            )
        }
        val expected = s.expectedClosing ?: return
        if (expected.compareTo(closing.signed) != 0) {
            val mark = if (expected.signum() >= 0) "C" else "D"
            val expAmount = toSwift(expected.abs())
            val diff = (closing.signed - expected).abs()
            val replacement = mark + YYMMDD.format(closing.date) + closing.currency + expAmount
            problems.add(
                Problem(
                    Severity.ERROR,
                    "Schlusssaldo stimmt nicht mit den Buchungen überein: erwartet $mark $expAmount, " +
                        "gefunden ${closing.mark.code} ${toSwift(closing.amount)} (Differenz ${toSwift(diff)})",
                    closing.field.valueOffset, closing.amountRange.last + 1,
                    replacement = replacement,
                    fixText = "Schlusssaldo auf $mark $expAmount korrigieren",
                )
            )
        }
    }

    private fun parseBalance(f: Field, problems: MutableList<Problem>): Balance? {
        val firstLine = f.value.substringBefore('\n')
        val m = BALANCE.find(firstLine)
        if (m == null) {
            problems.add(Problem(Severity.ERROR, MSG_BAD_BALANCE, f.valueOffset, f.valueOffset + firstLine.length))
            return null
        }
        val date = parseDate(m.groupValues[2]) ?: run {
            problems.add(Problem(Severity.ERROR, "Ungültiges Datum ${m.groupValues[2]}", f.valueOffset + 1, f.valueOffset + 7))
            return null
        }
        val amountGroup = m.groups[4]!!
        return Balance(
            f.tag, DebitCredit.of(m.groupValues[1])!!, date, m.groupValues[3], parseAmount(m.groupValues[4]), f,
            (f.valueOffset + amountGroup.range.first)..(f.valueOffset + amountGroup.range.last),
        )
    }

    private fun parseTransaction(f: Field, index: Int, problems: MutableList<Problem>): Transaction? {
        val lines = f.value.split('\n')
        val m = LINE61.find(lines[0])
        if (m == null) {
            problems.add(Problem(Severity.ERROR, MSG_BAD_LINE61, f.valueOffset, f.valueOffset + lines[0].length))
            return null
        }
        val valueDate = parseDate(m.groupValues[1]) ?: run {
            problems.add(Problem(Severity.ERROR, "Ungültiges Valutadatum ${m.groupValues[1]}", f.valueOffset, f.valueOffset + 6))
            return null
        }
        val entryDate = m.groups[2]?.value?.let { parseEntryDate(it, valueDate) }
        val rest = m.groupValues[7]
        val customerRef = rest.substringBefore("//")
        val bankRef = if (rest.contains("//")) rest.substringAfter("//") else null
        val supplementary = lines.drop(1).joinToString(" ").trim().ifEmpty { null }
        return Transaction(
            index, valueDate, entryDate, DebitCredit.of(m.groupValues[3])!!, m.groups[4]?.value?.firstOrNull(),
            parseAmount(m.groupValues[5]), m.groupValues[6], customerRef, bankRef, supplementary, f,
        )
    }

    val YYMMDD: DateTimeFormatter = DateTimeFormatter.ofPattern("yyMMdd")

    fun parseDate(s: String): LocalDate? = runCatching {
        val yy = s.substring(0, 2).toInt()
        LocalDate.of(if (yy >= 80) 1900 + yy else 2000 + yy, s.substring(2, 4).toInt(), s.substring(4, 6).toInt())
    }.getOrNull()

    private fun parseEntryDate(mmdd: String, valueDate: LocalDate): LocalDate? = runCatching {
        val month = mmdd.substring(0, 2).toInt()
        val day = mmdd.substring(2, 4).toInt()
        var year = valueDate.year
        if (month == 12 && valueDate.monthValue == 1) year--
        if (month == 1 && valueDate.monthValue == 12) year++
        LocalDate.of(year, month, day)
    }.getOrNull()

    fun parseAmount(s: String): BigDecimal = BigDecimal(s.replace(',', '.').trimEnd('.').ifEmpty { "0" })

    /** SWIFT notation: no grouping, comma as decimal separator, e.g. `47626,30`. */
    fun toSwift(v: BigDecimal): String = v.setScale(maxOf(2, v.scale())).toPlainString().replace('.', ',')
}
