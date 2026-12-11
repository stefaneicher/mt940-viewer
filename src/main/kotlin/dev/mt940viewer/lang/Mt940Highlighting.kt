package dev.mt940viewer.lang

import com.intellij.lexer.Lexer
import com.intellij.openapi.editor.DefaultLanguageHighlighterColors as D
import com.intellij.openapi.editor.HighlighterColors
import com.intellij.openapi.editor.colors.TextAttributesKey
import com.intellij.openapi.editor.colors.TextAttributesKey.createTextAttributesKey
import com.intellij.openapi.fileTypes.SyntaxHighlighter
import com.intellij.openapi.fileTypes.SyntaxHighlighterBase
import com.intellij.openapi.fileTypes.SyntaxHighlighterFactory
import com.intellij.openapi.options.colors.AttributesDescriptor
import com.intellij.openapi.options.colors.ColorDescriptor
import com.intellij.openapi.options.colors.ColorSettingsPage
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.tree.IElementType
import javax.swing.Icon

object Mt940Colors {
    @JvmField val TAG = createTextAttributesKey("MT940_TAG", D.KEYWORD)
    @JvmField val VALUE = createTextAttributesKey("MT940_VALUE", D.STRING)
    @JvmField val CREDIT = createTextAttributesKey("MT940_CREDIT")
    @JvmField val DEBIT = createTextAttributesKey("MT940_DEBIT")
    @JvmField val DATE = createTextAttributesKey("MT940_DATE", D.NUMBER)
    @JvmField val ENTRY_DATE = createTextAttributesKey("MT940_ENTRY_DATE", D.NUMBER)
    @JvmField val CURRENCY = createTextAttributesKey("MT940_CURRENCY", D.CONSTANT)
    @JvmField val AMOUNT = createTextAttributesKey("MT940_AMOUNT")
    @JvmField val TYPE_CODE = createTextAttributesKey("MT940_TYPE_CODE", D.INSTANCE_FIELD)
    @JvmField val REFERENCE = createTextAttributesKey("MT940_REFERENCE", D.STRING)
    @JvmField val TEXT = createTextAttributesKey("MT940_TEXT", D.IDENTIFIER)
    @JvmField val SUBFIELD = createTextAttributesKey("MT940_SUBFIELD", D.DOC_COMMENT_TAG)
    @JvmField val BLOCK = createTextAttributesKey("MT940_BLOCK", D.LINE_COMMENT)
    @JvmField val BAD = createTextAttributesKey("MT940_BAD", HighlighterColors.BAD_CHARACTER)
}

class Mt940SyntaxHighlighter : SyntaxHighlighterBase() {
    override fun getHighlightingLexer(): Lexer = Mt940Lexer()

    override fun getTokenHighlights(tokenType: IElementType?): Array<TextAttributesKey> = pack(
        when (tokenType) {
            Mt940Tokens.TAG -> Mt940Colors.TAG
            Mt940Tokens.VALUE -> Mt940Colors.VALUE
            Mt940Tokens.CREDIT -> Mt940Colors.CREDIT
            Mt940Tokens.DEBIT -> Mt940Colors.DEBIT
            Mt940Tokens.DATE -> Mt940Colors.DATE
            Mt940Tokens.ENTRY_DATE -> Mt940Colors.ENTRY_DATE
            Mt940Tokens.CURRENCY -> Mt940Colors.CURRENCY
            Mt940Tokens.AMOUNT -> Mt940Colors.AMOUNT
            Mt940Tokens.TYPE_CODE -> Mt940Colors.TYPE_CODE
            Mt940Tokens.REFERENCE -> Mt940Colors.REFERENCE
            Mt940Tokens.TEXT -> Mt940Colors.TEXT
            Mt940Tokens.SUBFIELD -> Mt940Colors.SUBFIELD
            Mt940Tokens.BLOCK -> Mt940Colors.BLOCK
            else -> null
        }
    )
}

class Mt940SyntaxHighlighterFactory : SyntaxHighlighterFactory() {
    override fun getSyntaxHighlighter(project: Project?, virtualFile: VirtualFile?): SyntaxHighlighter = Mt940SyntaxHighlighter()
}

class Mt940ColorSettingsPage : ColorSettingsPage {
    override fun getIcon(): Icon = Mt940Icons.FILE
    override fun getHighlighter(): SyntaxHighlighter = Mt940SyntaxHighlighter()
    override fun getDemoText(): String = """
        {1:F01BANKCHZZAXXX0000000000}{2:I940BANKCHZZXXXXN}{4:
        :20:STMT2611-0042
        :25:CH9300762011623852957
        :28C:00218/001
        :60F:C261031CHF48250,00
        :61:2611181118C12600,00NTRFINV-2026-124
        :86:Helvetia Logistik AG / INV-2026-124
        :61:2611251125D18640,00NTRFSAL-2611//B26112500042
        :86:166?00GUTSCHRIFT?20Löhne November?32Sammelauftrag
        :62F:C261130CHF42210,00
        -}
    """.trimIndent()

    override fun getAdditionalHighlightingTagToDescriptorMap(): Map<String, TextAttributesKey>? = null
    override fun getAttributeDescriptors(): Array<AttributesDescriptor> = DESCRIPTORS
    override fun getColorDescriptors(): Array<ColorDescriptor> = ColorDescriptor.EMPTY_ARRAY
    override fun getDisplayName(): String = "MT940"

    companion object {
        private val DESCRIPTORS = arrayOf(
            AttributesDescriptor("Feld-Tag (:61:)", Mt940Colors.TAG),
            AttributesDescriptor("Wert", Mt940Colors.VALUE),
            AttributesDescriptor("Haben-Kennzeichen (C)", Mt940Colors.CREDIT),
            AttributesDescriptor("Soll-Kennzeichen (D)", Mt940Colors.DEBIT),
            AttributesDescriptor("Datum", Mt940Colors.DATE),
            AttributesDescriptor("Buchungsdatum", Mt940Colors.ENTRY_DATE),
            AttributesDescriptor("Währung", Mt940Colors.CURRENCY),
            AttributesDescriptor("Betrag", Mt940Colors.AMOUNT),
            AttributesDescriptor("Buchungsschlüssel", Mt940Colors.TYPE_CODE),
            AttributesDescriptor("Referenz", Mt940Colors.REFERENCE),
            AttributesDescriptor("Verwendungszweck", Mt940Colors.TEXT),
            AttributesDescriptor("Subfeld (?20)", Mt940Colors.SUBFIELD),
            AttributesDescriptor("SWIFT-Block", Mt940Colors.BLOCK),
        )
    }
}
