package dev.mt940viewer

import com.intellij.codeInsight.daemon.impl.HighlightInfo
import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import dev.mt940viewer.lang.Mt940FileType
import dev.mt940viewer.lang.Mt940Lexer
import dev.mt940viewer.lang.Mt940Tokens

class Mt940PluginTest : BasePlatformTestCase() {
    fun testFileTypeIsRegistered() {
        val file = myFixture.configureByText("a.sta", ":20:X\n")
        assertEquals(Mt940FileType.INSTANCE, file.virtualFile.fileType)
    }

    fun testLexerCoversEveryCharacter() {
        val text = javaClass.getResource("/kontoauszug_2026-11.sta")!!.readText()
        val lexer = Mt940Lexer()
        lexer.start(text)
        var expected = 0
        val types = mutableListOf<Any>()
        while (lexer.tokenType != null) {
            assertEquals(expected, lexer.tokenStart)
            assertTrue(lexer.tokenEnd > lexer.tokenStart)
            types += lexer.tokenType!!
            expected = lexer.tokenEnd
            lexer.advance()
        }
        assertEquals(text.length, expected)
        assertTrue(Mt940Tokens.AMOUNT in types)
        assertTrue(Mt940Tokens.CREDIT in types)
        assertTrue(Mt940Tokens.DEBIT in types)
        assertTrue(Mt940Tokens.TYPE_CODE in types)
    }

    fun testBalanceMismatchIsHighlightedAndFixed() {
        myFixture.configureByText(
            "b.sta",
            ":20:X\n:25:CH9300762011623852957\n:28C:1\n:60F:C261031CHF100,00\n:61:2611181118C50,00NTRFREF\n:62F:C261130<caret>CHF140,00\n",
        )
        val errors: List<HighlightInfo> = myFixture.doHighlighting(HighlightSeverity.ERROR)
        assertEquals(1, errors.size)
        val fix = myFixture.findSingleIntention("Schlusssaldo auf C 150,00 korrigieren")
        myFixture.launchAction(fix)
        assertTrue(myFixture.editor.document.text.contains(":62F:C261130CHF150,00"))
        assertEmpty(myFixture.doHighlighting(HighlightSeverity.ERROR))
    }

    fun testQuickDocumentationDecodesStatementLine() {
        myFixture.configureByText("c.sta", ":20:X\n:61:2611181118C12600,00NT<caret>RFINV-2026-124\n")
        val element = myFixture.file.findElementAt(myFixture.caretOffset)
        val provider = dev.mt940viewer.ide.Mt940DocumentationProvider()
        val offset = myFixture.caretOffset
        val target = provider.getCustomDocumentationElement(myFixture.editor, myFixture.file, myFixture.file.findElementAt(offset), offset)
        val doc = provider.generateDoc(target, element)!!
        assertTrue(doc, doc.contains("Umsatzzeile"))
        assertTrue(doc, doc.contains("12&#39;600.00") || doc.contains("12'600.00"))
        assertTrue(doc, doc.contains("Überweisung"))
    }

    fun testStructureViewIsAvailable() {
        myFixture.configureByText("d.sta", javaClass.getResource("/kontoauszug_2026-11.sta")!!.readText())
        val builder = dev.mt940viewer.ide.Mt940StructureViewFactory().getStructureViewBuilder(myFixture.file)
            as com.intellij.ide.structureView.TreeBasedStructureViewBuilder
        val model = builder.createStructureViewModel(myFixture.editor)
        try {
            val statements = model.root.children
            assertEquals(1, statements.size)
            assertEquals("Auszug 00218/001", statements[0].presentation.presentableText)
            val fields = (statements[0] as com.intellij.ide.util.treeView.smartTree.TreeElement).children
            assertTrue(fields.any { it.presentation.presentableText!!.contains("Helvetia Logistik AG") })
        } finally {
            com.intellij.openapi.util.Disposer.dispose(model)
        }
    }
}
