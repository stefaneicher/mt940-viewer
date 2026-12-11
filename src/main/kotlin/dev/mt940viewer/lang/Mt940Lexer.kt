package dev.mt940viewer.lang

import com.intellij.lexer.LexerBase
import com.intellij.psi.TokenType
import com.intellij.psi.tree.IElementType

/**
 * Line-oriented lexer. Lines starting with a tag or a block marker are restart points (state 0);
 * every other token carries a non-zero state so the editor highlighter only restarts there.
 */
class Mt940Lexer : LexerBase() {
    private enum class Kind { NONE, TEXT, STATEMENT_LINE, OTHER }

    private data class Tok(val start: Int, val end: Int, val type: IElementType, val state: Int)

    private var buffer: CharSequence = ""
    private var endOffset = 0
    private var pos = 0
    private var kind = Kind.NONE
    private val queue = ArrayDeque<Tok>()
    private var current: Tok? = null

    override fun start(buffer: CharSequence, startOffset: Int, endOffset: Int, initialState: Int) {
        this.buffer = buffer
        this.endOffset = endOffset
        this.pos = startOffset
        this.kind = when (initialState) {
            STATE_TEXT -> Kind.TEXT
            STATE_61 -> Kind.STATEMENT_LINE
            STATE_OTHER -> Kind.OTHER
            else -> Kind.NONE
        }
        queue.clear()
        current = null
        advance()
    }

    override fun getState(): Int = current?.state ?: 0
    override fun getTokenType(): IElementType? = current?.type
    override fun getTokenStart(): Int = current?.start ?: endOffset
    override fun getTokenEnd(): Int = current?.end ?: endOffset
    override fun getBufferSequence(): CharSequence = buffer
    override fun getBufferEnd(): Int = endOffset

    override fun advance() {
        if (queue.isEmpty()) lexNext()
        current = queue.removeFirstOrNull()
    }

    private fun lexNext() {
        if (pos >= endOffset) return
        if (buffer[pos] == '\n') {
            queue.add(Tok(pos, pos + 1, TokenType.WHITE_SPACE, STATE_MID))
            pos++
            return
        }
        var lineEnd = pos
        while (lineEnd < endOffset && buffer[lineEnd] != '\n') lineEnd++
        val line = buffer.subSequence(pos, lineEnd).toString()
        val start = pos
        pos = lineEnd

        val tag = TAG.find(line)
        if (tag != null) {
            add(start, start + tag.value.length, Mt940Tokens.TAG, 0)
            val code = tag.groupValues[1]
            kind = when (code) {
                "86" -> Kind.TEXT
                "61" -> Kind.STATEMENT_LINE
                else -> Kind.OTHER
            }
            lexValue(code, line.substring(tag.value.length), start + tag.value.length)
            return
        }
        if (line.startsWith("{") || line.startsWith("-")) {
            kind = Kind.NONE
            val block4 = line.indexOf("{4:")
            if (block4 >= 0 && block4 + 3 < line.length) {
                add(start, start + block4 + 3, Mt940Tokens.BLOCK, 0)
                add(start + block4 + 3, lineEnd, Mt940Tokens.VALUE, STATE_MID)
            } else {
                add(start, lineEnd, Mt940Tokens.BLOCK, 0)
            }
            return
        }
        val firstState = when (kind) {
            Kind.TEXT -> STATE_TEXT
            Kind.STATEMENT_LINE -> STATE_61
            else -> STATE_OTHER
        }
        when (kind) {
            Kind.TEXT -> lexText(line, start, firstState)
            Kind.STATEMENT_LINE -> add(start, lineEnd, Mt940Tokens.TEXT, firstState)
            else -> add(start, lineEnd, Mt940Tokens.VALUE, firstState)
        }
    }

    private fun lexValue(code: String, value: String, offset: Int) {
        if (value.isEmpty()) return
        when (code) {
            "60F", "60M", "62F", "62M", "64", "65" -> {
                val m = BALANCE.find(value)
                if (m == null) add(offset, offset + value.length, Mt940Tokens.VALUE, STATE_MID)
                else groups(m, value, offset, listOf(markType(m.groupValues[1]), Mt940Tokens.DATE, Mt940Tokens.CURRENCY, Mt940Tokens.AMOUNT))
            }
            "61" -> {
                val m = LINE61.find(value)
                if (m == null) add(offset, offset + value.length, Mt940Tokens.VALUE, STATE_MID)
                else groups(
                    m, value, offset,
                    listOf(
                        Mt940Tokens.DATE, Mt940Tokens.ENTRY_DATE, markType(m.groupValues[3]), Mt940Tokens.CURRENCY,
                        Mt940Tokens.AMOUNT, Mt940Tokens.TYPE_CODE, Mt940Tokens.REFERENCE,
                    ),
                )
            }
            "86" -> lexText(value, offset, STATE_MID)
            else -> add(offset, offset + value.length, Mt940Tokens.VALUE, STATE_MID)
        }
    }

    /** Emits one token per non-empty regex group, filling gaps with VALUE. */
    private fun groups(m: MatchResult, value: String, offset: Int, types: List<IElementType>) {
        var cursor = 0
        val present = types.withIndex().mapNotNull { (i, type) ->
            m.groups[i + 1]?.takeIf { it.value.isNotEmpty() }?.let { it to type }
        }
        for ((g, type) in present) {
            if (g.range.first > cursor) add(offset + cursor, offset + g.range.first, Mt940Tokens.VALUE, STATE_MID)
            add(offset + g.range.first, offset + g.range.last + 1, type, STATE_MID)
            cursor = g.range.last + 1
        }
        if (cursor < value.length) add(offset + cursor, offset + value.length, Mt940Tokens.VALUE, STATE_MID)
    }

    /** `:86:` text, highlighting German `?NN` subfield markers. */
    private fun lexText(text: String, offset: Int, firstState: Int) {
        var cursor = 0
        var state = firstState
        for (m in SUBFIELD.findAll(text)) {
            if (m.range.first > cursor) {
                add(offset + cursor, offset + m.range.first, Mt940Tokens.TEXT, state)
                state = STATE_MID
            }
            add(offset + m.range.first, offset + m.range.last + 1, Mt940Tokens.SUBFIELD, state)
            state = STATE_MID
            cursor = m.range.last + 1
        }
        if (cursor < text.length) add(offset + cursor, offset + text.length, Mt940Tokens.TEXT, state)
    }

    private fun markType(mark: String): IElementType =
        if (mark == "C" || mark == "RD") Mt940Tokens.CREDIT else Mt940Tokens.DEBIT

    private fun add(start: Int, end: Int, type: IElementType, state: Int) {
        if (end > start) queue.add(Tok(start, end, type, state))
    }

    companion object {
        const val STATE_MID = 1
        const val STATE_TEXT = 2
        const val STATE_61 = 3
        const val STATE_OTHER = 4

        private val TAG = Regex("^:(\\d{2}[A-Z]?):")
        private val BALANCE = Regex("^(C|D)(\\d{6})([A-Z]{3})(\\d{1,15}(?:,\\d{0,2})?)")
        private val LINE61 = Regex("^(\\d{6})(\\d{4})?(RC|RD|C|D)([A-Z])?(\\d{1,15},\\d{0,2})([NSF][A-Z0-9]{3})(.*)$")
        private val SUBFIELD = Regex("\\?\\d{2}")
    }
}
