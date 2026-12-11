package dev.mt940viewer.editor

import com.intellij.ui.JBColor
import com.intellij.util.ui.JBFont
import com.intellij.util.ui.JBUI
import com.intellij.util.ui.UIUtil
import dev.mt940viewer.model.Format
import dev.mt940viewer.model.Statement
import java.awt.BasicStroke
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.geom.Path2D
import java.math.BigDecimal
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import javax.swing.JPanel
import javax.swing.ToolTipManager
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow

/** End-of-day balance as a step line, plus daily credits (up) and debits (down). */
class BalanceChart : JPanel() {
    private data class Day(val date: LocalDate, val balance: Double, val credits: Double, val debits: Double)

    private var days: List<Day> = emptyList()
    private var currency = ""
    private var hover = -1

    init {
        background = UIUtil.getPanelBackground()
        ToolTipManager.sharedInstance().registerComponent(this)
        val mouse = object : MouseAdapter() {
            override fun mouseMoved(e: MouseEvent) {
                val i = indexAt(e.x)
                if (i != hover) {
                    hover = i
                    toolTipText = days.getOrNull(i)?.let { d ->
                        "<html><b>${Format.date(d.date)}</b><br>Saldo ${fmt(d.balance)} $currency" +
                            (if (d.credits > 0) "<br>Gutschriften +${fmt(d.credits)}" else "") +
                            (if (d.debits > 0) "<br>Belastungen −${fmt(d.debits)}" else "") + "</html>"
                    }
                    repaint()
                }
            }

            override fun mouseExited(e: MouseEvent) {
                hover = -1
                repaint()
            }
        }
        addMouseMotionListener(mouse)
        addMouseListener(mouse)
    }

    fun setStatement(s: Statement?) {
        hover = -1
        currency = s?.currency ?: ""
        days = if (s == null) emptyList() else buildDays(s)
        repaint()
    }

    private fun buildDays(s: Statement): List<Day> {
        val txs = s.transactions.sortedBy { it.valueDate }
        val start = s.opening?.date ?: txs.firstOrNull()?.valueDate ?: return emptyList()
        val end = listOfNotNull(s.closing?.date, txs.lastOrNull()?.valueDate, start).max()
        var balance = s.opening?.signed ?: BigDecimal.ZERO
        val result = mutableListOf<Day>()
        var d = start
        var i = 0
        while (!d.isAfter(end) && result.size < 400) {
            var credits = BigDecimal.ZERO
            var debits = BigDecimal.ZERO
            while (i < txs.size && !txs[i].valueDate.isAfter(d)) {
                val v = txs[i].signed
                balance += v
                if (v.signum() > 0) credits += v else debits += v.negate()
                i++
            }
            result += Day(d, balance.toDouble(), credits.toDouble(), debits.toDouble())
            d = d.plusDays(1)
        }
        return result
    }

    private val left get() = JBUI.scale(64)
    private val right get() = JBUI.scale(20)

    private fun xOf(i: Int): Double {
        val w = width - left - right
        return left + if (days.size <= 1) w / 2.0 else i * w / (days.size - 1.0)
    }

    private fun indexAt(x: Int): Int {
        if (days.isEmpty()) return -1
        val w = width - left - right
        if (days.size == 1) return 0
        val i = Math.round((x - left) * (days.size - 1.0) / w).toInt()
        return if (i in days.indices) i else -1
    }

    override fun paintComponent(g: Graphics) {
        super.paintComponent(g)
        val g2 = g.create() as Graphics2D
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            if (days.isEmpty()) {
                g2.color = UIUtil.getContextHelpForeground()
                g2.drawString("Keine Daten", JBUI.scale(16), JBUI.scale(24))
                return
            }
            val pad = JBUI.scale(16)
            val gap = JBUI.scale(28)
            val titleH = JBUI.scale(22)
            val usable = height - 2 * pad - 2 * titleH - gap - JBUI.scale(20)
            val topH = (usable * 0.6).toInt()
            val bottomH = usable - topH
            val topY = pad + titleH
            val bottomY = topY + topH + gap + titleH
            paintBalance(g2, topY, topH)
            paintFlows(g2, bottomY, bottomH)
            paintXAxis(g2, bottomY + bottomH + JBUI.scale(16))
        } finally {
            g2.dispose()
        }
    }

    private fun paintTitle(g2: Graphics2D, text: String, y: Int) {
        g2.font = JBFont.label().asBold()
        g2.color = UIUtil.getLabelForeground()
        g2.drawString(text, left, y - JBUI.scale(8))
    }

    private fun paintBalance(g2: Graphics2D, y0: Int, h: Int) {
        paintTitle(g2, "Saldoverlauf ($currency)", y0)
        var min = days.minOf { it.balance }
        var max = days.maxOf { it.balance }
        if (min == max) { min -= 1.0; max += 1.0 }
        val step = niceStep((max - min) / 4)
        val lo = floor(min / step) * step
        val hi = ceil(max / step) * step
        fun yOf(v: Double) = y0 + h - (v - lo) / (hi - lo) * h

        g2.font = JBFont.small()
        var v = lo
        while (v <= hi + step / 2) {
            val y = yOf(v).toInt()
            g2.color = GRID
            g2.drawLine(left, y, width - right, y)
            g2.color = UIUtil.getContextHelpForeground()
            val label = compact(v)
            g2.drawString(label, left - JBUI.scale(8) - g2.fontMetrics.stringWidth(label), y + g2.fontMetrics.ascent / 2 - 1)
            v += step
        }

        val path = Path2D.Double()
        days.forEachIndexed { i, d ->
            val x = xOf(i)
            val y = yOf(d.balance)
            if (i == 0) path.moveTo(x, y) else {
                path.lineTo(x, yOf(days[i - 1].balance))
                path.lineTo(x, y)
            }
        }
        val area = Path2D.Double(path).apply {
            lineTo(xOf(days.size - 1), (y0 + h).toDouble())
            lineTo(xOf(0), (y0 + h).toDouble())
            closePath()
        }
        g2.color = JBColor(java.awt.Color(0x35, 0x74, 0xF0, 28), java.awt.Color(0x54, 0x8A, 0xF7, 30))
        g2.fill(area)
        g2.color = BLUE
        g2.stroke = BasicStroke(JBUI.scale(2f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g2.draw(path)
        g2.stroke = BasicStroke(1f)

        days.getOrNull(hover)?.let { d ->
            val x = xOf(hover).toInt()
            g2.color = UIUtil.getContextHelpForeground()
            g2.drawLine(x, y0, x, y0 + h)
            val y = yOf(d.balance).toInt()
            val r = JBUI.scale(5)
            g2.color = background
            g2.fillOval(x - r - 2, y - r - 2, 2 * r + 4, 2 * r + 4)
            g2.color = BLUE
            g2.fillOval(x - r, y - r, 2 * r, 2 * r)
        }
    }

    private fun paintFlows(g2: Graphics2D, y0: Int, h: Int) {
        paintTitle(g2, "Umsätze pro Tag", y0)
        g2.font = JBFont.small()
        val legendX = width - right
        val fm = g2.fontMetrics
        val box = JBUI.scale(9)
        var x = legendX
        for ((label, color) in listOf("Belastungen" to ORANGE, "Gutschriften" to BLUE)) {
            x -= fm.stringWidth(label)
            g2.color = UIUtil.getLabelForeground()
            g2.drawString(label, x, y0 - JBUI.scale(8))
            x -= box + JBUI.scale(5)
            g2.color = color
            g2.fillRoundRect(x, y0 - JBUI.scale(8) - box + 1, box, box, 3, 3)
            x -= JBUI.scale(14)
        }

        val maxFlow = max(1.0, days.maxOf { max(it.credits, it.debits) })
        val step = niceStep(maxFlow / 2)
        val limit = ceil(maxFlow / step) * step
        val mid = y0 + h / 2.0
        fun yOf(v: Double) = mid - v / limit * (h / 2.0)
        var v = -limit
        while (v <= limit + step / 2) {
            val y = yOf(v).toInt()
            g2.color = if (abs(v) < 1e-9) UIUtil.getContextHelpForeground() else GRID
            g2.drawLine(left, y, width - right, y)
            g2.color = UIUtil.getContextHelpForeground()
            val label = (if (v > 0) "+" else if (v < 0) "−" else "") + compact(abs(v))
            g2.drawString(label, left - JBUI.scale(8) - fm.stringWidth(label), y + fm.ascent / 2 - 1)
            v += step
        }
        val slot = (width - left - right) / max(1, days.size).toDouble()
        val bw = (slot * 0.55).coerceIn(JBUI.scale(3).toDouble(), JBUI.scale(18).toDouble())
        val minH = JBUI.scale(2).toDouble()
        days.forEachIndexed { i, d ->
            val cx = xOf(i)
            if (d.credits > 0) {
                val top = yOf(d.credits)
                val bh = max(minH, mid - top)
                g2.color = BLUE
                g2.fillRoundRect((cx - bw / 2).toInt(), (mid - bh).toInt(), bw.toInt(), bh.toInt(), 4, 4)
            }
            if (d.debits > 0) {
                val bh = max(minH, yOf(-d.debits) - mid)
                g2.color = ORANGE
                g2.fillRoundRect((cx - bw / 2).toInt(), (mid + 1).toInt(), bw.toInt(), bh.toInt(), 4, 4)
            }
        }
    }

    private fun paintXAxis(g2: Graphics2D, y: Int) {
        g2.font = JBFont.small()
        g2.color = UIUtil.getContextHelpForeground()
        val fm = g2.fontMetrics
        val total = ChronoUnit.DAYS.between(days.first().date, days.last().date).toInt() + 1
        val every = when {
            total <= 10 -> 1
            total <= 45 -> 7
            total <= 120 -> 14
            else -> 30
        }
        for (i in days.indices step every) {
            val label = Format.shortDate(days[i].date)
            g2.drawString(label, (xOf(i) - fm.stringWidth(label) / 2).toInt(), y)
        }
    }

    private fun niceStep(raw: Double): Double {
        if (raw <= 0) return 1.0
        val mag = 10.0.pow(floor(log10(raw)))
        val n = raw / mag
        return mag * when {
            n <= 1 -> 1.0
            n <= 2 -> 2.0
            n <= 2.5 -> 2.5
            n <= 5 -> 5.0
            else -> 10.0
        }
    }

    private fun compact(v: Double): String = when {
        abs(v) >= 1_000_000 -> trim(v / 1_000_000) + "M"
        abs(v) >= 1_000 -> trim(v / 1_000) + "k"
        else -> trim(v)
    }

    private fun trim(v: Double): String = if (v == floor(v)) v.toLong().toString() else "%.1f".format(v)

    private fun fmt(v: Double) = Format.amount(BigDecimal.valueOf(v))

    companion object {
        private val BLUE = JBColor(0x3574F0, 0x548AF7)
        private val ORANGE = JBColor(0xC46A2F, 0xD9804C)
        private val GRID = JBColor(0xEBECF0, 0x393B40)
    }
}
