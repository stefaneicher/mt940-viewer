package dev.mt940viewer.lang

import com.intellij.psi.tree.IElementType

class Mt940TokenType(debugName: String) : IElementType(debugName, Mt940Language)
class Mt940ElementType(debugName: String) : IElementType(debugName, Mt940Language)

object Mt940Tokens {
    @JvmField val TAG = Mt940TokenType("TAG")
    @JvmField val VALUE = Mt940TokenType("VALUE")
    @JvmField val CREDIT = Mt940TokenType("CREDIT_MARK")
    @JvmField val DEBIT = Mt940TokenType("DEBIT_MARK")
    @JvmField val DATE = Mt940TokenType("DATE")
    @JvmField val ENTRY_DATE = Mt940TokenType("ENTRY_DATE")
    @JvmField val CURRENCY = Mt940TokenType("CURRENCY")
    @JvmField val AMOUNT = Mt940TokenType("AMOUNT")
    @JvmField val TYPE_CODE = Mt940TokenType("TYPE_CODE")
    @JvmField val REFERENCE = Mt940TokenType("REFERENCE")
    @JvmField val TEXT = Mt940TokenType("TEXT")
    @JvmField val SUBFIELD = Mt940TokenType("SUBFIELD")
    @JvmField val BLOCK = Mt940TokenType("BLOCK")

    @JvmField val FIELD = Mt940ElementType("FIELD")
    @JvmField val STATEMENT = Mt940ElementType("STATEMENT")
}
