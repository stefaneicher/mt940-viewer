package dev.mt940viewer.editor

import com.intellij.icons.AllIcons
import com.intellij.openapi.Disposable
import com.intellij.openapi.editor.ScrollType
import com.intellij.openapi.editor.event.CaretEvent
import com.intellij.openapi.editor.event.CaretListener
import com.intellij.openapi.editor.event.DocumentEvent
import com.intellij.openapi.editor.event.DocumentListener
import com.intellij.openapi.fileChooser.FileChooserFactory
import com.intellij.openapi.fileChooser.FileSaverDescriptor
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.fileEditor.FileEditor
import com.intellij.openapi.fileEditor.FileEditorState
import com.intellij.openapi.fileEditor.TextEditor
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.ComboBox
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.util.UserDataHolderBase
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.ui.DocumentAdapter
import com.intellij.ui.JBColor
import com.intellij.ui.JBSplitter
import com.intellij.ui.SearchTextField
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTabbedPane
import com.intellij.ui.table.JBTable
import com.intellij.util.Alarm
import com.intellij.util.ui.HTMLEditorKitBuilder
import com.intellij.util.ui.JBFont
import com.intellij.util.ui.JBUI
import com.intellij.util.ui.UIUtil
import dev.mt940viewer.model.Format
import dev.mt940viewer.model.Mt940Parser
import dev.mt940viewer.model.ParseResult
import dev.mt940viewer.model.Severity
import dev.mt940viewer.model.Statement
import dev.mt940viewer.model.Transaction
import java.awt.BorderLayout
import java.awt.Component
import java.awt.FlowLayout
import java.awt.GridLayout
import java.beans.PropertyChangeListener
import java.math.BigDecimal
import java.time.LocalDate
import javax.swing.Box
import javax.swing.BoxLayout
import javax.swing.JButton
import javax.swing.JComponent
import javax.swing.JEditorPane
import javax.swing.JPanel
import javax.swing.JTable
import javax.swing.ListSelectionModel
import javax.swing.RowFilter
import javax.swing.SwingConstants
import javax.swing.table.AbstractTableModel
import javax.swing.table.DefaultTableCellRenderer
import javax.swing.table.TableRowSorter

/** Structured view of an MT940 file: summary, transaction table with details, and charts. */
class Mt940StatementEditor(
    private val project: Project,
    private val file: VirtualFile,
    private val textEditor: TextEditor,
) : UserDataHolderBase(), FileEditor {

    private val document = FileDocumentManager.getInstance().getDocument(file)!!
    private val disposable: Disposable = Disposer.newDisposable("MT940 statement view")
    private val alarm = Alarm(Alarm.ThreadToUse.SWING_THREAD, disposable)

    private var model: ParseResult = Mt940Parser.parse(document.immutableCharSequence)
    private var statementIndex = 0
    private var syncing = false

    private val tableModel = TransactionTableModel()
    private val table = JBTable(tableModel)
    private val sorter = TableRowSorter(tableModel)
    private val filterCombo = ComboBox(arrayOf("Alle", "Gutschriften", "Belastungen"))
    private val search = SearchTextField(false)
    private val statementCombo = ComboBox<String>()
    private val title = JBLabel()
    private val subtitle = JBLabel()
    private val status = JBLabel()
    private val cards = JPanel(GridLayout(1, 4, JBUI.scale(8), 0))
    private val details = JEditorPane().apply {
        editorKit = HTMLEditorKitBuilder().build()
        isEditable = false
        border = JBUI.Borders.empty(8, 12)
    }
    private val chart = BalanceChart()
    private val root = JPanel(BorderLayout())

    init {
        buildUi()
        document.addDocumentListener(object : DocumentListener {
            override fun documentChanged(event: DocumentEvent) {
                alarm.cancelAllRequests()
                alarm.addRequest({ reparse() }, 300)
            }
        }, disposable)
        textEditor.editor.caretModel.addCaretListener(object : CaretListener {
            override fun caretPositionChanged(event: CaretEvent) = selectAt(event.editor.caretModel.offset)
        }, disposable)
        refresh()
    }

    private fun buildUi() {
        title.font = JBFont.h3().asBold()
        subtitle.foreground = UIUtil.getContextHelpForeground()

        val titleRow = JPanel(BorderLayout()).apply {
            isOpaque = false
            add(JPanel(FlowLayout(FlowLayout.LEFT, JBUI.scale(10), 0)).apply {
                isOpaque = false
                add(title); add(subtitle)
            }, BorderLayout.WEST)
            add(JPanel(FlowLayout(FlowLayout.RIGHT, JBUI.scale(10), 0)).apply {
                isOpaque = false
                add(status); add(statementCombo)
            }, BorderLayout.EAST)
        }
        cards.isOpaque = false

        val export = JButton("CSV exportieren", AllIcons.ToolbarDecorator.Export).apply { addActionListener { exportCsv() } }
        search.textEditor.emptyText.text = "Filtern: Text, Referenz, Betrag…"
        search.addDocumentListener(object : DocumentAdapter() {
            override fun textChanged(e: javax.swing.event.DocumentEvent) = applyFilter()
        })
        filterCombo.addActionListener { applyFilter() }
        statementCombo.addActionListener {
            if (!syncing && statementCombo.selectedIndex >= 0 && statementCombo.selectedIndex != statementIndex) {
                statementIndex = statementCombo.selectedIndex
                refresh()
            }
        }

        val toolbar = JPanel(BorderLayout()).apply {
            isOpaque = false
            add(JPanel(FlowLayout(FlowLayout.LEFT, JBUI.scale(8), 0)).apply {
                isOpaque = false
                add(filterCombo)
                search.preferredSize = JBUI.size(260, search.preferredSize.height)
                add(search)
            }, BorderLayout.WEST)
            add(export, BorderLayout.EAST)
        }

        val north = JPanel().apply {
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            border = JBUI.Borders.empty(12, 12, 8, 12)
            for (c in listOf<JComponent>(titleRow, cards, toolbar)) {
                c.alignmentX = Component.LEFT_ALIGNMENT
                add(c)
                add(Box.createVerticalStrut(JBUI.scale(10)))
            }
        }

        setupTable()

        val splitter = JBSplitter(true, 0.72f).apply {
            firstComponent = JBScrollPane(table)
            secondComponent = JBScrollPane(details)
        }
        val tabs = JBTabbedPane().apply {
            addTab("Buchungen", splitter)
            addTab("Diagramm", chart)
        }
        root.add(north, BorderLayout.NORTH)
        root.add(tabs, BorderLayout.CENTER)
    }

    private fun setupTable() {
        table.rowSorter = sorter
        table.setShowGrid(false)
        table.selectionModel.selectionMode = ListSelectionModel.SINGLE_SELECTION
        table.rowHeight = JBUI.scale(26)
        table.emptyText.text = "Keine Buchungen"
        val dateRenderer = object : DefaultTableCellRenderer() {
            override fun setValue(value: Any?) { text = (value as? LocalDate)?.let { Format.date(it) } ?: "" }
        }
        val amountRenderer = AmountRenderer(signed = true)
        val balanceRenderer = AmountRenderer(signed = false)
        val widths = intArrayOf(90, 90, 200, 260, 60, 110, 110)
        for (i in 0 until table.columnCount) {
            val col = table.columnModel.getColumn(i)
            col.preferredWidth = JBUI.scale(widths[i])
            when (i) {
                0, 1 -> col.cellRenderer = dateRenderer
                5 -> col.cellRenderer = amountRenderer
                6 -> col.cellRenderer = balanceRenderer
            }
        }
        table.selectionModel.addListSelectionListener { e ->
            if (e.valueIsAdjusting) return@addListSelectionListener
            val row = selectedRow() ?: return@addListSelectionListener
            showDetails(row)
            if (!syncing) navigate(row.transaction)
        }
    }

    private fun card(label: String, value: String, color: JBColor? = null): JComponent = JPanel(BorderLayout()).apply {
        border = JBUI.Borders.compound(JBUI.Borders.customLine(JBColor.border(), 1), JBUI.Borders.empty(6, 10))
        add(JBLabel(label).apply { foreground = UIUtil.getContextHelpForeground() }, BorderLayout.NORTH)
        add(JBLabel(value).apply {
            font = JBFont.h3().asBold()
            if (color != null) foreground = color
        }, BorderLayout.CENTER)
    }

    private fun currentStatement(): Statement? = model.statements.getOrNull(statementIndex)

    private fun reparse() {
        model = Mt940Parser.parse(document.immutableCharSequence)
        refresh()
    }

    private fun refresh() {
        if (statementIndex >= model.statements.size) statementIndex = 0
        syncing = true
        statementCombo.removeAllItems()
        model.statements.forEachIndexed { i, s -> statementCombo.addItem("Auszug ${s.statementNumber ?: (i + 1).toString()}") }
        if (model.statements.isNotEmpty()) statementCombo.selectedIndex = statementIndex
        statementCombo.isVisible = model.statements.size > 1
        syncing = false

        val s = currentStatement()
        cards.removeAll()
        if (s == null) {
            title.text = "Kein MT940-Auszug gefunden"
            subtitle.text = ""
            status.text = ""
            status.icon = null
            tableModel.setRows(emptyList())
            chart.setStatement(null)
            details.text = ""
            root.revalidate(); root.repaint()
            return
        }
        val cur = s.currency ?: ""
        title.text = "Auszug ${s.statementNumber ?: ""}"
        subtitle.text = listOf(
            "${Format.date(s.periodStart)} – ${Format.date(s.periodEnd)}", Format.account(s.account), cur,
        ).joinToString(" · ")

        val credits = s.transactions.count { it.signed.signum() > 0 }
        val debits = s.transactions.count { it.signed.signum() < 0 }
        cards.add(card("Anfangssaldo · ${Format.shortDate(s.opening?.date)}", s.opening?.let { Format.amount(it.signed) } ?: "–"))
        cards.add(card("Gutschriften · $credits", Format.signed(s.totalCredits), CREDIT_COLOR))
        cards.add(card("Belastungen · $debits", Format.signed(s.totalDebits), DEBIT_COLOR))
        cards.add(card("Schlusssaldo · ${Format.shortDate(s.closing?.date)}", s.closing?.let { Format.amount(it.signed) } ?: "–"))

        updateStatus(s)

        var balance: BigDecimal? = s.opening?.signed
        tableModel.setRows(s.transactions.map { t ->
            balance = balance?.add(t.signed)
            Row(t, balance)
        })
        chart.setStatement(s)
        details.text = "<html><body><span style='color:gray'>Buchung auswählen, um Details zu sehen.</span></body></html>"
        root.revalidate(); root.repaint()
    }

    private fun updateStatus(s: Statement) {
        val first = s.fields.firstOrNull()?.startOffset ?: 0
        val last = s.fields.lastOrNull()?.endOffset ?: 0
        val errors = model.problems.count { it.severity == Severity.ERROR && it.startOffset in first..last }
        val warnings = model.problems.count { it.severity == Severity.WARNING && it.startOffset in first..last }
        when {
            errors > 0 -> { status.icon = AllIcons.General.Error; status.text = "$errors Fehler" }
            warnings > 0 -> { status.icon = AllIcons.General.Warning; status.text = "$warnings Warnungen" }
            s.expectedClosing != null && s.closing != null -> { status.icon = AllIcons.General.InspectionsOK; status.text = "Saldo konsistent" }
            else -> { status.icon = null; status.text = "" }
        }
    }

    private fun applyFilter() {
        val mode = filterCombo.selectedIndex
        val query = search.text.trim().lowercase()
        sorter.rowFilter = object : RowFilter<TransactionTableModel, Int>() {
            override fun include(entry: Entry<out TransactionTableModel, out Int>): Boolean {
                val t = tableModel.rows[entry.identifier].transaction
                if (mode == 1 && t.signed.signum() < 0) return false
                if (mode == 2 && t.signed.signum() > 0) return false
                if (query.isEmpty()) return true
                val haystack = listOfNotNull(
                    t.counterparty, t.purpose, t.customerReference, t.bankReference, t.typeCode, t.information,
                    Format.amount(t.amount), Mt940Parser.toSwift(t.amount),
                ).joinToString(" ").lowercase()
                return haystack.contains(query)
            }
        }
    }

    private fun selectedRow(): Row? {
        val view = table.selectedRow
        if (view < 0) return null
        return tableModel.rows.getOrNull(table.convertRowIndexToModel(view))
    }

    private fun navigate(t: Transaction) {
        val editor = textEditor.editor
        syncing = true
        try {
            editor.caretModel.moveToOffset(t.field61.startOffset)
            editor.selectionModel.setSelection(t.field61.startOffset, t.field86?.endOffset ?: t.field61.endOffset)
            editor.scrollingModel.scrollToCaret(ScrollType.CENTER)
        } finally {
            syncing = false
        }
    }

    private fun selectAt(offset: Int) {
        if (syncing) return
        val t = model.transactionAt(offset) ?: return
        val idx = model.statements.indexOfFirst { s -> s.transactions.any { it === t } }
        if (idx >= 0 && idx != statementIndex) {
            statementIndex = idx
            refresh()
        }
        val modelRow = tableModel.rows.indexOfFirst { it.transaction === t }
        if (modelRow < 0) return
        val view = table.convertRowIndexToView(modelRow)
        if (view < 0) return
        syncing = true
        try {
            table.selectionModel.setSelectionInterval(view, view)
            table.scrollRectToVisible(table.getCellRect(view, 0, true))
        } finally {
            syncing = false
        }
    }

    private fun showDetails(row: Row) {
        val t = row.transaction
        fun esc(s: String?) = (s ?: "–").replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        val color = if (t.signed.signum() >= 0) "#4FA35A" else "#E0525F"
        val doc = document
        val from = doc.getLineNumber(t.field61.startOffset) + 1
        val to = doc.getLineNumber((t.field86?.endOffset ?: t.field61.endOffset).coerceAtMost(doc.textLength)) + 1
        fun cell(label: String, value: String) = "<td valign='top' style='padding-right:18px'><span style='color:gray'>$label</span><br>$value</td>"
        details.text = """
            <html><body>
            <b>Buchungsdetails</b> <span style='color:gray'>· Zeilen $from–$to</span>
            <table cellpadding='2' style='margin-top:6px'>
            <tr>${cell("Valuta", Format.date(t.valueDate))}${cell("Buchungsdatum", Format.date(t.entryDate))}${cell("Soll / Haben", "<span style='color:$color'>${t.mark.label}</span>")}${cell("Betrag", "<b>${Format.amount(t.amount)}</b>")}</tr>
            <tr>${cell("Geschäftsvorfall", "${t.typeCode} – ${esc(t.typeLabel)}")}${cell("Kundenreferenz", "<code>${esc(t.customerReference)}</code>")}${cell("Bankreferenz", "<code>${esc(t.bankReference)}</code>")}${cell("Saldo danach", row.balance?.let { Format.amount(it) } ?: "–")}</tr>
            </table>
            <div style='margin-top:6px'><span style='color:gray'>Verwendungszweck</span><br>${esc(t.information)}</div>
            </body></html>
        """.trimIndent()
        details.caretPosition = 0
    }

    private fun exportCsv() {
        val s = currentStatement() ?: return
        val descriptor = FileSaverDescriptor("CSV exportieren", "Buchungen des Auszugs als CSV speichern", "csv")
        val target = FileChooserFactory.getInstance().createSaveFileDialog(descriptor, project)
            .save(file.parent, file.nameWithoutExtension + ".csv") ?: return
        fun q(v: String?) = "\"" + (v ?: "").replace("\"", "\"\"") + "\""
        val csv = buildString {
            append("Valuta;Buchungsdatum;Soll/Haben;Betrag;Waehrung;Code;Gegenpartei;Verwendungszweck;Kundenreferenz;Bankreferenz\n")
            for (t in s.transactions) {
                append(listOf(
                    t.valueDate.toString(), t.entryDate?.toString() ?: "", t.mark.code, t.signed.toPlainString(), s.currency ?: "",
                    t.typeCode, q(t.counterparty), q(t.purpose), q(t.customerReference), q(t.bankReference),
                ).joinToString(";")).append('\n')
            }
        }
        target.file.writeText(csv, Charsets.UTF_8)
        LocalFileSystem.getInstance().refreshAndFindFileByIoFile(target.file)
    }

    // FileEditor
    override fun getComponent(): JComponent = root
    override fun getPreferredFocusedComponent(): JComponent = table
    override fun getName(): String = "Auszug"
    override fun setState(state: FileEditorState) = Unit
    override fun isModified(): Boolean = false
    override fun isValid(): Boolean = file.isValid
    override fun addPropertyChangeListener(listener: PropertyChangeListener) = Unit
    override fun removePropertyChangeListener(listener: PropertyChangeListener) = Unit
    override fun getFile(): VirtualFile = file
    override fun dispose() = Disposer.dispose(disposable)

    data class Row(val transaction: Transaction, val balance: BigDecimal?)

    class TransactionTableModel : AbstractTableModel() {
        var rows: List<Row> = emptyList()
            private set

        fun setRows(rows: List<Row>) {
            this.rows = rows
            fireTableDataChanged()
        }

        override fun getRowCount() = rows.size
        override fun getColumnCount() = COLUMNS.size
        override fun getColumnName(column: Int) = COLUMNS[column]
        override fun getColumnClass(column: Int): Class<*> = when (column) {
            0, 1 -> LocalDate::class.java
            5, 6 -> BigDecimal::class.java
            else -> String::class.java
        }

        override fun getValueAt(rowIndex: Int, columnIndex: Int): Any? {
            val r = rows[rowIndex]
            val t = r.transaction
            return when (columnIndex) {
                0 -> t.valueDate
                1 -> t.entryDate
                2 -> t.counterparty ?: ""
                3 -> t.purpose ?: ""
                4 -> t.typeCode
                5 -> t.signed
                6 -> r.balance
                else -> null
            }
        }

        companion object {
            val COLUMNS = arrayOf("Valuta", "Buchung", "Gegenpartei", "Verwendungszweck", "Code", "Betrag", "Saldo")
        }
    }

    private class AmountRenderer(private val signed: Boolean) : DefaultTableCellRenderer() {
        init { horizontalAlignment = SwingConstants.RIGHT }

        override fun getTableCellRendererComponent(table: JTable, value: Any?, isSelected: Boolean, hasFocus: Boolean, row: Int, column: Int): Component {
            val c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column)
            val v = value as? BigDecimal
            text = when {
                v == null -> ""
                signed -> Format.signed(v)
                else -> Format.amount(v)
            }
            if (!isSelected) foreground = if (signed && v != null && v.signum() > 0) CREDIT_COLOR else table.foreground
            return c
        }
    }

    companion object {
        val CREDIT_COLOR = JBColor(0x067D17, 0x5FB865)
        val DEBIT_COLOR = JBColor(0xC7222D, 0xF75464)
    }
}
