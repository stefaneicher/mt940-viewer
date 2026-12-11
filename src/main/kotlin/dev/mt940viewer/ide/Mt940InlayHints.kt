package dev.mt940viewer.ide

import com.intellij.codeInsight.hints.declarative.EndOfLinePosition
import com.intellij.codeInsight.hints.declarative.HintFormat
import com.intellij.codeInsight.hints.declarative.InlayHintsCollector
import com.intellij.codeInsight.hints.declarative.InlayHintsProvider
import com.intellij.codeInsight.hints.declarative.InlayTreeSink
import com.intellij.codeInsight.hints.declarative.SharedBypassCollector
import com.intellij.openapi.editor.Editor
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import dev.mt940viewer.lang.Mt940File
import dev.mt940viewer.model.Format

/** End-of-line hints: decoded date, signed amount and type for every `:61:`, plus balances and IBAN check. */
class Mt940InlayHintsProvider : InlayHintsProvider {
    override fun createCollector(file: PsiFile, editor: Editor): InlayHintsCollector? {
        if (file !is Mt940File) return null
        return object : SharedBypassCollector {
            override fun collectFromElement(element: PsiElement, sink: InlayTreeSink) {
                if (element !is Mt940File) return
                val doc = editor.document
                fun line(offset: Int) = doc.getLineNumber(offset.coerceIn(0, doc.textLength))
                fun hint(offset: Int, text: String) =
                    sink.addPresentation(EndOfLinePosition(line(offset)), hintFormat = HintFormat.default) { text(text) }

                for (s in element.model.statements) {
                    for (t in s.transactions) {
                        hint(t.field61.startOffset, "${Format.shortDate(t.valueDate)} · ${Format.signed(t.signed)} · ${t.typeLabel}")
                    }
                    s.opening?.let { hint(it.field.startOffset, "Anfangssaldo ${Format.date(it.date)} · ${Format.amount(it.signed)} ${it.currency}") }
                    s.closing?.let { hint(it.field.startOffset, "Schlusssaldo ${Format.date(it.date)} · ${Format.amount(it.signed)} ${it.currency}") }
                    s.fields.firstOrNull { it.tag == "25" }?.let { f ->
                        when (Format.ibanValid(f.value)) {
                            true -> hint(f.startOffset, "IBAN gültig")
                            false -> hint(f.startOffset, "IBAN-Prüfziffer ungültig")
                            null -> {}
                        }
                    }
                }
            }
        }
    }
}
