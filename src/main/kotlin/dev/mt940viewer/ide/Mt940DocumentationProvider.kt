package dev.mt940viewer.ide

import com.intellij.lang.documentation.AbstractDocumentationProvider
import com.intellij.lang.documentation.DocumentationMarkup.*
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.util.text.StringUtil
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.util.PsiTreeUtil
import dev.mt940viewer.lang.Mt940FieldElement
import dev.mt940viewer.lang.Mt940File
import dev.mt940viewer.model.Format
import dev.mt940viewer.model.Info86
import dev.mt940viewer.model.Mt940Parser
import dev.mt940viewer.model.Tags

/** Quick documentation (Ctrl+Q / hover) that decodes the field under the caret. */
class Mt940DocumentationProvider : AbstractDocumentationProvider() {
    override fun getCustomDocumentationElement(editor: Editor, file: PsiFile, contextElement: PsiElement?, targetOffset: Int): PsiElement? =
        PsiTreeUtil.getParentOfType(contextElement, Mt940FieldElement::class.java, false)

    override fun generateHoverDoc(element: PsiElement, originalElement: PsiElement?): String? = generateDoc(element, originalElement)

    override fun generateDoc(element: PsiElement?, originalElement: PsiElement?): String? {
        val fieldEl = element as? Mt940FieldElement ?: return null
        val field = fieldEl.field ?: return null
        val file = fieldEl.containingFile as? Mt940File ?: return null
        val info = Tags.info(field.tag)
        val rows = mutableListOf<Triple<String, String, String>>()

        when (field.tag) {
            "61" -> file.model.transactions.firstOrNull { it.field61.startOffset == field.startOffset }?.let { t ->
                val raw = field.value.substringBefore('\n')
                rows += Triple("Valuta", raw.take(6), Format.date(t.valueDate))
                t.entryDate?.let { rows += Triple("Buchungsdatum", raw.substring(6, 10), Format.date(it)) }
                rows += Triple("Soll / Haben", t.mark.code, t.mark.label)
                t.fundsCode?.let { rows += Triple("Kapitalcode", it.toString(), "3. Stelle des Währungscodes") }
                rows += Triple("Betrag", Mt940Parser.toSwift(t.amount), Format.amount(t.amount))
                rows += Triple("Buchungsschlüssel", t.typeCode, t.typeLabel)
                rows += Triple("Kundenreferenz", t.customerReference, if (t.customerReference == "NONREF") "keine Referenz" else "")
                t.bankReference?.let { rows += Triple("Bankreferenz", it, "") }
                t.supplementaryDetails?.let { rows += Triple("Zusatzinformation", it, "") }
            }
            "60F", "60M", "62F", "62M", "64", "65" -> file.model.statements.flatMap {
                listOfNotNull(it.opening, it.closing, it.closingAvailable) + it.forwardAvailable
            }.firstOrNull { it.field.startOffset == field.startOffset }?.let { b ->
                rows += Triple("Soll / Haben", b.mark.code, b.mark.label)
                rows += Triple("Datum", Mt940Parser.YYMMDD.format(b.date), Format.date(b.date))
                rows += Triple("Währung", b.currency, "")
                rows += Triple("Betrag", Mt940Parser.toSwift(b.amount), Format.amount(b.signed) + " " + b.currency)
            }
            "86" -> Info86.parse(field.value).forEach { (k, v) ->
                rows += Triple(Info86.label(k), if (k == "GVC") k else "?$k", v)
            }
            "25" -> Format.ibanValid(field.value)?.let {
                rows += Triple("IBAN", field.value.trim(), if (it) "Prüfziffer gültig" else "Prüfziffer ungültig")
            }
        }

        val sb = StringBuilder()
        sb.append(DEFINITION_START).append("<b>:").append(field.tag).append(":</b> ")
            .append(StringUtil.escapeXmlEntities(info?.name ?: "Unbekanntes Feld")).append(DEFINITION_END)
        sb.append(CONTENT_START)
        info?.let { sb.append(StringUtil.escapeXmlEntities(it.description)) }
        if (rows.isNotEmpty()) {
            sb.append("<table>")
            sb.append("<tr><td><i>Teilfeld</i></td><td><i>Rohwert</i></td><td><i>Bedeutung</i></td></tr>")
            for ((name, raw, meaning) in rows) {
                sb.append("<tr><td>").append(StringUtil.escapeXmlEntities(name)).append("</td><td><code>")
                    .append(StringUtil.escapeXmlEntities(raw)).append("</code></td><td>")
                    .append(StringUtil.escapeXmlEntities(meaning)).append("</td></tr>")
            }
            sb.append("</table>")
        }
        sb.append(CONTENT_END)
        info?.let {
            sb.append(SECTIONS_START).append(SECTION_HEADER_START).append("Format").append(SECTION_SEPARATOR)
                .append("<code>").append(StringUtil.escapeXmlEntities(it.format)).append("</code>")
                .append(SECTION_END).append(SECTIONS_END)
        }
        return sb.toString()
    }
}
