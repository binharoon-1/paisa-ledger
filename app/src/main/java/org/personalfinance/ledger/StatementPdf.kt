package org.personalfinance.ledger

import android.content.Context
import android.graphics.*
import android.graphics.pdf.PdfDocument
import java.io.OutputStream
import java.time.Month
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val headings = listOf("Account", "Month", "Date", "Type", "Category", "Description", "Amount")
private val left = intArrayOf(38, 151, 199, 269, 348, 479, 674)
private val widths = intArrayOf(103, 36, 61, 70, 120, 184, 130)
private val dateLabel = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.US)
private const val ink = 0xFF17223A.toInt()
private const val muted = 0xFF435371.toInt()
private const val mint = 0xFF89ECD5.toInt()
private const val green = 0xFF006B4D.toInt()
private const val red = 0xFFA1203D.toInt()
private const val purple = 0xFF6938A7.toInt()
private const val blue = 0xFF1459A3.toInt()

private class Table {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    lateinit var canvas: Canvas

    fun box(x: Int, y: Int, w: Int, h: Int, radius: Int, color: Int) {
        paint.color = color
        canvas.drawRoundRect(x.toFloat(), y.toFloat(), (x+w).toFloat(), (y+h).toFloat(),
            radius.toFloat(), radius.toFloat(), paint)
    }

    fun text(value: String, x: Int, y: Int, size: Float, color: Int, bold: Boolean = false,
             align: Paint.Align = Paint.Align.LEFT, maxWidth: Int = 842) {
        paint.color = color
        paint.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        paint.textAlign = align
        paint.textSize = size
        val width = paint.measureText(value)
        if (width > maxWidth) paint.textSize = size * maxWidth / width
        canvas.drawText(value, x.toFloat(), y.toFloat(), paint)
    }

    fun wrap(value: String, width: Int): List<String> = buildList {
        paint.typeface = Typeface.DEFAULT
        paint.textSize = 10f
        for (part in value.replace('\t', ' ').lineSequence()) {
            var pos = 0
            do {
                var end = pos + paint.breakText(part, pos, part.length, true, width.toFloat(), null)
                if (end < part.length) {
                    val space = part.lastIndexOf(' ', end)
                    if (space > pos) end = space
                    if (end > pos && part[end].isLowSurrogate()) end--
                }
                if (end == pos && pos < part.length) end = part.offsetByCodePoints(pos, 1)
                add(part.substring(pos, end))
                pos = end
                while (pos < part.length && part[pos] == ' ') pos++
            } while (pos < part.length)
        }
    }

    fun header(s: Statement, context: Context, count: Int, number: Int) {
        paint.shader = LinearGradient(24f, 18f, 818f, 96f,
            intArrayOf(0xFF101529.toInt(), 0xFF192C46.toInt(), 0xFF30284B.toInt()), null, Shader.TileMode.CLAMP)
        box(24, 18, 794, 78, 16, Color.WHITE)
        paint.shader = null
        context.getDrawable(R.drawable.ic_brand_mark)?.mutate()?.apply {
            setBounds(16, 16, 98, 98)
            draw(canvas)
        }
        text("PAISA LEDGER", 89, 44, 10f, mint, true)
        text(s.title, 89, 73, 21f, Color.WHITE, true, maxWidth = 432)
        val dates = s.period.start.format(dateLabel) + "  –  " + s.period.end.minusDays(1).format(dateLabel)
        text(dates, 798, 48, 14f, Color.WHITE, true, Paint.Align.RIGHT)
        val info = if (s.opening != null && s.closing != null)
            "Opening  ${accounting(s.opening)}    /    Closing  ${accounting(s.closing)}"
            else "$count ${if (count == 1) "entry" else "entries"}    /    Pakistani rupees"
        text(info, 798, 70, 10f, mint, true, Paint.Align.RIGHT, 264)
        box(24, 107, 794, 27, 8, 0xFFE7EDFA.toInt())
        headings.forEachIndexed { i, label ->
            text(label, if (i == 6) 804 else left[i], 125, 10f, ink, true,
                if (i == 6) Paint.Align.RIGHT else Paint.Align.LEFT)
        }
        box(24, 555, 794, 1, 0, 0xFFDCE3F2.toInt())
        val month = Month.of(s.fiscalMonth).getDisplayName(TextStyle.FULL, Locale.US)
        text("${s.coverage}    /    Financial year starts in $month    /    Dates in MM/DD/YY", 30, 576, 9f, muted)
        text("Page $number", 812, 576, 10f, ink, true, Paint.Align.RIGHT)
    }

    fun row(cells: List<List<String>>, index: Int, top: Int, offset: Int, length: Int, negative: Boolean) {
        val height = 12 + 13 * length
        if (index % 2 == 1) box(24, top, 794, height, 6, 0xFFF5F7FF.toInt())
        val label = cells[3].first()
        val (color, background) = when (label) {
            "Loans" -> purple to 0xFFEFE7FF.toInt()
            "Transfer" -> blue to 0xFFE1EFFF.toInt()
            "Expense" -> red to 0xFFFFE8EF.toInt()
            else -> green to 0xFFD9F8EF.toInt()
        }
        val baseline = top + 16
        for (i in listOf(0, 4, 5)) {
            for (j in 0 until length) {
                val part = cells[i].getOrNull(offset + j) ?: break
                text(part, left[i], baseline + j * 13, 10f, if (i == 4) muted else ink, maxWidth = widths[i])
            }
        }
        if (offset > 0) {
            text("Continued", left[3], baseline, 9f, muted)
            return
        }
        text(cells[1].first(), 166, baseline, 10f, muted, align = Paint.Align.CENTER)
        text(cells[2].first(), left[2], baseline, 10f, muted)
        box(left[3], top + 4, 62, 17, 8, background)
        text(label, left[3] + 31, baseline, 9f, color, true, Paint.Align.CENTER, 56)
        text(cells[6].first(), 804, baseline, 10.5f, if (negative) red else color, true,
            Paint.Align.RIGHT, widths[6])
    }
}

internal fun writePdf(statement: Statement, output: OutputStream, context: Context) {
    val rows = (statement.lines + statement.pdfOpenings)
        .sortedWith(compareBy({ it.date }, { it.entryId }))
    val table = Table()
    val pdf = PdfDocument()
    try {
        var number = 0
        var y = 0
        var page: PdfDocument.Page? = null
        fun nextPage() {
            page?.let(pdf::finishPage)
            val next = pdf.startPage(PdfDocument.PageInfo.Builder(842, 595, ++number).create())
            page = next
            table.canvas = next.canvas
            table.header(statement, context, rows.size, number)
            y = 136
        }
        try {
            nextPage()
            if (rows.isEmpty()) table.text("No entries for this period", 421, 191, 13f, muted, align = Paint.Align.CENTER)
            rows.forEachIndexed { index, line ->
                val cells = line.pdfCells().mapIndexed { i, value ->
                    if (i == 0 || i == 4 || i == 5) table.wrap(value, widths[i]) else listOf(value)
                }
                val lines = cells.maxOf { it.size }
                if (y > 136 && y + 12 + 13 * lines > 548) nextPage()
                var offset = 0
                while (offset < lines) {
                    val length = minOf(lines - offset, (548 - y - 12) / 13)
                    table.row(cells, index, y, offset, length, line.amount.signum() < 0)
                    y += 12 + 13 * length
                    offset += length
                    if (offset < lines) nextPage()
                }
            }
        } finally {
            page?.let(pdf::finishPage)
        }
        pdf.writeTo(output)
    } finally {
        pdf.close()
    }
}
