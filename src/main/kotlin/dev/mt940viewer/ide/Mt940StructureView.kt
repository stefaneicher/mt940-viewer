package dev.mt940viewer.ide

import com.intellij.ide.structureView.StructureViewBuilder
import com.intellij.ide.structureView.StructureViewModel
import com.intellij.ide.structureView.StructureViewModelBase
import com.intellij.ide.structureView.StructureViewTreeElement
import com.intellij.ide.structureView.TreeBasedStructureViewBuilder
import com.intellij.ide.structureView.impl.common.PsiTreeElementBase
import com.intellij.lang.PsiStructureViewFactory
import com.intellij.openapi.editor.Editor
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import dev.mt940viewer.lang.Mt940FieldElement
import dev.mt940viewer.lang.Mt940File
import dev.mt940viewer.lang.Mt940Icons
import dev.mt940viewer.lang.Mt940StatementElement
import dev.mt940viewer.model.Format
import dev.mt940viewer.model.Tags
import javax.swing.Icon

class Mt940StructureViewFactory : PsiStructureViewFactory {
    override fun getStructureViewBuilder(psiFile: PsiFile): StructureViewBuilder? {
        if (psiFile !is Mt940File) return null
        return object : TreeBasedStructureViewBuilder() {
            override fun createStructureViewModel(editor: Editor?): StructureViewModel =
                object : StructureViewModelBase(psiFile, editor, FileNode(psiFile)), StructureViewModel.ElementInfoProvider {
                    override fun isAlwaysShowsPlus(element: StructureViewTreeElement) = false
                    override fun isAlwaysLeaf(element: StructureViewTreeElement) = element is FieldNode
                }.withSuitableClasses(Mt940StatementElement::class.java, Mt940FieldElement::class.java)
        }
    }
}

private class FileNode(file: Mt940File) : PsiTreeElementBase<Mt940File>(file) {
    override fun getChildrenBase(): Collection<StructureViewTreeElement> =
        element?.children?.filterIsInstance<Mt940StatementElement>()?.map { StatementNode(it) } ?: emptyList()
    override fun getPresentableText(): String? = element?.name
    override fun getIcon(open: Boolean): Icon = Mt940Icons.FILE
}

private class StatementNode(el: Mt940StatementElement) : PsiTreeElementBase<Mt940StatementElement>(el) {
    override fun getChildrenBase(): Collection<StructureViewTreeElement> =
        element?.fields?.filter { it.tag != "86" }?.map { FieldNode(it) } ?: emptyList()

    override fun getPresentableText(): String {
        val el = element ?: return "Auszug"
        val number = el.fields.firstOrNull { it.tag.startsWith("28") }?.field?.value?.trim()
        return "Auszug " + (number ?: "")
    }

    override fun getLocationString(): String? = element?.fields?.firstOrNull { it.tag == "20" }?.field?.value?.trim()
}

private class FieldNode(el: Mt940FieldElement) : PsiTreeElementBase<Mt940FieldElement>(el) {
    override fun getChildrenBase(): Collection<StructureViewTreeElement> = emptyList()

    override fun getPresentableText(): String {
        val el = element ?: return ""
        val file = el.containingFile as? Mt940File
        val f = el.field ?: return ":${el.tag}:"
        val model = file?.model
        return when (f.tag) {
            "61" -> model?.transactions?.firstOrNull { it.field61.startOffset == f.startOffset }?.let { t ->
                "${Format.shortDate(t.valueDate)}  ${Format.signed(t.signed)}  ${t.counterparty ?: t.typeLabel}"
            } ?: ":61:"
            "25" -> "Konto  " + Format.account(f.value.trim())
            else -> (Tags.info(f.tag)?.name ?: ":${f.tag}:") + "  " + f.value.substringBefore('\n').trim()
        }
    }

    override fun getLocationString(): String = ":${element?.tag}:"
}
