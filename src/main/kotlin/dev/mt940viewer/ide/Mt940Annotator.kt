package dev.mt940viewer.ide

import com.intellij.codeInsight.intention.IntentionAction
import com.intellij.codeInsight.intention.PriorityAction
import com.intellij.lang.annotation.AnnotationHolder
import com.intellij.lang.annotation.Annotator
import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import dev.mt940viewer.lang.Mt940File
import dev.mt940viewer.model.Severity

/** Reports parser problems and balance mismatches for the whole file. */
class Mt940Annotator : Annotator {
    override fun annotate(element: PsiElement, holder: AnnotationHolder) {
        if (element !is Mt940File) return
        val length = element.textLength
        for (p in element.model.problems) {
            val start = p.startOffset.coerceIn(0, length)
            val end = p.endOffset.coerceIn(start, length)
            val severity = when (p.severity) {
                Severity.ERROR -> HighlightSeverity.ERROR
                Severity.WARNING -> HighlightSeverity.WARNING
                Severity.INFO -> HighlightSeverity.WEAK_WARNING
            }
            var builder = holder.newAnnotation(severity, p.message).range(TextRange(start, end))
            if (p.replacement != null && p.fixText != null) {
                builder = builder.withFix(ReplaceTextFix(TextRange(start, end), element.text.substring(start, end), p.replacement, p.fixText))
            }
            builder.create()
        }
    }
}

class ReplaceTextFix(
    private val range: TextRange,
    private val expected: String,
    private val replacement: String,
    private val text: String,
) : IntentionAction, PriorityAction {
    override fun getText(): String = text
    override fun getFamilyName(): String = "MT940-Korrektur"
    override fun getPriority(): PriorityAction.Priority = PriorityAction.Priority.TOP
    override fun startInWriteAction(): Boolean = true

    override fun isAvailable(project: Project, editor: Editor?, file: PsiFile?): Boolean {
        val doc = file?.let { PsiDocumentManager.getInstance(project).getDocument(it) } ?: return false
        return range.endOffset <= doc.textLength && doc.getText(range) == expected
    }

    override fun invoke(project: Project, editor: Editor?, file: PsiFile?) {
        val doc = file?.let { PsiDocumentManager.getInstance(project).getDocument(it) } ?: return
        if (range.endOffset <= doc.textLength && doc.getText(range) == expected) {
            doc.replaceString(range.startOffset, range.endOffset, replacement)
        }
    }
}
