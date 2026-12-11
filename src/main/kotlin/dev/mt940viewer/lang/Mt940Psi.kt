package dev.mt940viewer.lang

import com.intellij.extapi.psi.ASTWrapperPsiElement
import com.intellij.extapi.psi.PsiFileBase
import com.intellij.lang.ASTNode
import com.intellij.lang.ParserDefinition
import com.intellij.lang.PsiBuilder
import com.intellij.lang.PsiParser
import com.intellij.lexer.Lexer
import com.intellij.openapi.fileTypes.FileType
import com.intellij.openapi.project.Project
import com.intellij.psi.FileViewProvider
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.tree.IElementType
import com.intellij.psi.tree.IFileElementType
import com.intellij.psi.tree.TokenSet
import com.intellij.psi.util.CachedValueProvider
import com.intellij.psi.util.CachedValuesManager
import dev.mt940viewer.model.Field
import dev.mt940viewer.model.Mt940Parser
import dev.mt940viewer.model.ParseResult

class Mt940File(viewProvider: FileViewProvider) : PsiFileBase(viewProvider, Mt940Language) {
    override fun getFileType(): FileType = Mt940FileType.INSTANCE
    override fun toString(): String = "MT940 File"

    /** Parsed model, cached until the file changes. */
    val model: ParseResult
        get() = CachedValuesManager.getCachedValue(this) {
            CachedValueProvider.Result.create(Mt940Parser.parse(text), this)
        }
}

/** One `:tag:` field including its continuation lines. */
class Mt940FieldElement(node: ASTNode) : ASTWrapperPsiElement(node) {
    val tag: String get() = firstChild?.text?.trim(':') ?: ""

    /** The matching model field, located by offset. */
    val field: Field?
        get() {
            val file = containingFile as? Mt940File ?: return null
            val start = textRange.startOffset
            return file.model.statements.asSequence().flatMap { it.fields }.firstOrNull { it.startOffset == start }
        }
}

/** A statement block, from `:20:` up to the next `:20:` or block end. */
class Mt940StatementElement(node: ASTNode) : ASTWrapperPsiElement(node) {
    val fields: List<Mt940FieldElement> get() = children.filterIsInstance<Mt940FieldElement>()
}

class Mt940Parser_ : PsiParser {
    override fun parse(root: IElementType, builder: PsiBuilder): ASTNode {
        val rootMarker = builder.mark()
        var statement: PsiBuilder.Marker? = null
        var field: PsiBuilder.Marker? = null
        while (!builder.eof()) {
            when (builder.tokenType) {
                Mt940Tokens.TAG -> {
                    field?.done(Mt940Tokens.FIELD)
                    field = null
                    if (statement == null || builder.tokenText == ":20:") {
                        statement?.done(Mt940Tokens.STATEMENT)
                        statement = builder.mark()
                    }
                    field = builder.mark()
                }
                Mt940Tokens.BLOCK -> {
                    field?.done(Mt940Tokens.FIELD)
                    field = null
                    statement?.done(Mt940Tokens.STATEMENT)
                    statement = null
                }
            }
            builder.advanceLexer()
        }
        field?.done(Mt940Tokens.FIELD)
        statement?.done(Mt940Tokens.STATEMENT)
        rootMarker.done(root)
        return builder.treeBuilt
    }
}

class Mt940ParserDefinition : ParserDefinition {
    override fun createLexer(project: Project?): Lexer = Mt940Lexer()
    override fun createParser(project: Project?): PsiParser = Mt940Parser_()
    override fun getFileNodeType(): IFileElementType = FILE
    override fun getCommentTokens(): TokenSet = TokenSet.EMPTY
    override fun getStringLiteralElements(): TokenSet = TokenSet.EMPTY
    override fun createElement(node: ASTNode): PsiElement = when (node.elementType) {
        Mt940Tokens.FIELD -> Mt940FieldElement(node)
        Mt940Tokens.STATEMENT -> Mt940StatementElement(node)
        else -> ASTWrapperPsiElement(node)
    }
    override fun createFile(viewProvider: FileViewProvider): PsiFile = Mt940File(viewProvider)

    companion object {
        val FILE = IFileElementType(Mt940Language)
    }
}
