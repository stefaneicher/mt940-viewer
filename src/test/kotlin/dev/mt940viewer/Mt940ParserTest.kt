package dev.mt940viewer

import dev.mt940viewer.model.DebitCredit
import dev.mt940viewer.model.Format
import dev.mt940viewer.model.Mt940Parser
import dev.mt940viewer.model.Severity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class Mt940ParserTest {
    private fun resource(name: String) = javaClass.getResource("/$name")!!.readText()

    @Test
    fun parsesSwissStatementWithEnvelope() {
        val result = Mt940Parser.parse(resource("kontoauszug_2026-11.sta"))
        assertEquals(1, result.statements.size)
        val s = result.statements[0]
        assertEquals("STMT2611-0042", s.transactionReference)
        assertEquals("CH9300762011623852957", s.account)
        assertEquals("00218/001", s.statementNumber)
        assertEquals(9, s.transactions.size)
        assertEquals(BigDecimal("48250.00"), s.opening!!.signed)
        assertEquals(0, BigDecimal("47626.30").compareTo(s.closing!!.signed))
        assertEquals(0, BigDecimal("23155.20").compareTo(s.totalCredits))
        assertEquals(0, BigDecimal("-23778.90").compareTo(s.totalDebits))
        assertTrue(result.problems.isEmpty())

        val t = s.transactions[5]
        assertEquals(LocalDate.of(2026, 11, 18), t.valueDate)
        assertEquals(DebitCredit.CREDIT, t.mark)
        assertEquals("NTRF", t.typeCode)
        assertEquals("Überweisung", t.typeLabel)
        assertEquals("INV-2026-124", t.customerReference)
        assertEquals("Helvetia Logistik AG", t.counterparty)

        val first = s.transactions[0]
        assertEquals("NONREF", first.customerReference)
        assertEquals("PAY-77810", first.bankReference)
    }

    @Test
    fun reportsBalanceMismatchWithFix() {
        val text = """
            :20:X
            :25:CH9300762011623852957
            :28C:1
            :60F:C261031CHF48250,00
            :61:2611181118C12600,00NTRFINV-2026-124
            :86:Helvetia Logistik AG / INV-2026-124
            :61:2611251125D18640,00NTRFSAL-2611
            :86:Löhne
            :62F:C261130CHF42201,00
        """.trimIndent()
        val result = Mt940Parser.parse(text)
        val p = result.problems.single { it.severity == Severity.ERROR }
        assertTrue(p.message, p.message.contains("42210,00"))
        assertEquals("C261130CHF42201,00", text.substring(p.startOffset, p.endOffset))
        assertEquals("C261130CHF42210,00", p.replacement)
    }

    @Test
    fun parsesGermanStructuredInformation() {
        val result = Mt940Parser.parse(resource("deutsch_strukturiert.sta"))
        val s = result.statements.single()
        assertEquals(2, s.transactions.size)
        val t = s.transactions[0]
        assertEquals(DebitCredit.DEBIT, t.mark)
        assertEquals('R', t.fundsCode)
        assertEquals("Stadtwerke Musterstadt", t.counterparty)
        assertEquals("Stromabschlag DezemberKd-Nr. 4711", t.purpose)
        assertEquals("9000012345", t.bankReference)
        assertTrue(result.problems.toString(), result.problems.isEmpty())
    }

    @Test
    fun splitsMultipleStatements() {
        val text = ":20:A\n:25:X\n:28C:1\n:60F:C260101EUR1,00\n:62F:C260101EUR1,00\n-\n" +
            ":20:B\n:25:X\n:28C:2\n:60F:C260102EUR1,00\n:61:260102D0,50NMSCNONREF\n:62F:C260102EUR0,50\n"
        val result = Mt940Parser.parse(text)
        assertEquals(listOf("A", "B"), result.statements.map { it.transactionReference })
        assertTrue(result.problems.isEmpty())
        assertNull(result.statements[1].transactions[0].entryDate)
    }

    @Test
    fun invalidLineBecomesProblem() {
        val result = Mt940Parser.parse(":20:A\n:61:garbage\n")
        assertTrue(result.problems.any { it.severity == Severity.ERROR && it.message.startsWith("Ungültige Umsatzzeile") })
    }

    @Test
    fun formatsAndChecksIban() {
        assertEquals("12'600.00", Format.amount(BigDecimal("12600")))
        assertEquals("−1'250.00", Format.signed(BigDecimal("-1250")))
        assertEquals("CH93 0076 2011 6238 5295 7", Format.account("CH9300762011623852957"))
        assertEquals(true, Format.ibanValid("CH9300762011623852957"))
        assertEquals(false, Format.ibanValid("CH9300762011623852958"))
        assertNull(Format.ibanValid("37040044/0532013000"))
    }
}
