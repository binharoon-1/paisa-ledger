package org.personalfinance.ledger

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.OutputStream

internal fun csvCell(value: String): String {
    val first = value.trimStart().firstOrNull()
    val safe = if (first in setOf('=', '+', '-', '@') || value.firstOrNull() in setOf('\t', '\r', '\n'))
        "'$value" else value
    return "\"${safe.replace("\"", "\"\"")}\""
}

internal fun writeCsv(statement: Statement, output: OutputStream) {
    val writer = output.bufferedWriter(Charsets.UTF_8)
    fun row(vararg fields: String) {
        writer.append(fields.joinToString(",")).append("\r\n")
    }
    fun metadata(label: String, value: String) =
        row(csvCell(label), csvCell(value), "", "", "", "")
    metadata("Statement", statement.title)
    metadata("Period", statement.period.label)
    metadata("Financial year start month", statement.fiscalMonth.toString())
    metadata("Coverage", statement.coverage)
    statement.opening?.let { row(csvCell("Opening balance"), "", "", "", decimal(it), "") }
    statement.closing?.let { row(csvCell("Closing balance"), "", "", "", decimal(it), "") }
    row("Date", "Type", "Details", "Note", "Movement (PKR)", "Balance (PKR)")
    for (line in statement.lines) {
        row(csvCell(line.date), csvCell(line.type), csvCell(line.details), csvCell(line.note),
            decimal(line.amount), line.balance?.let(::decimal).orEmpty())
    }
    writer.flush()
}

internal fun writePdf(statement: Statement, output: OutputStream) {
    val pdf = PdfDocument()
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        textSize = 11f
    }
    var pageNumber = 0
    fun newPage() = pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, ++pageNumber).create())
    var page = newPage()
    var y = 44f
    fun line(text: String) {
        if (y > 798f) {
            pdf.finishPage(page)
            page = newPage()
            y = 44f
            page.canvas.drawText("Statement continued · Page $pageNumber", 40f, y, paint)
            y += 24f
        }
        page.canvas.drawText(text, 40f, y, paint)
        y += 17f
    }
    fun paragraph(text: String) {
        for (source in text.lineSequence()) {
            var remaining = source
            if (remaining.isEmpty()) line("")
            while (remaining.isNotEmpty()) {
                val measured = paint.breakText(remaining, true, 515f, null).coerceAtLeast(1)
                val split = if (measured < remaining.length)
                    remaining.take(measured).lastIndexOf(' ').takeIf { it > 0 } ?: measured
                else measured
                line(remaining.take(split))
                remaining = remaining.drop(split).trimStart()
            }
        }
    }
    try {
        paragraph(statement.title)
        paragraph(statement.period.label)
        paragraph("PKR · Financial year starts in month ${statement.fiscalMonth}")
        paragraph(statement.coverage)
        statement.opening?.let { line("Opening balance: ${displayPkr(it)} PKR") }
        y += 12f
        if (statement.lines.isEmpty()) line("No movements in this period")
        statement.lines.forEach {
            val balance = it.balance?.let { value -> " · Balance ${displayPkr(value)} PKR" }.orEmpty()
            paragraph("${it.date} · ${it.type} · ${displayPkr(it.amount)} PKR$balance")
            if (it.details.isNotBlank()) paragraph(it.details)
            if (it.note.isNotBlank()) paragraph(it.note)
            y += 8f
        }
        statement.closing?.let { line("Closing balance: ${displayPkr(it)} PKR") }
        pdf.finishPage(page)
        pdf.writeTo(output)
    } finally {
        pdf.close()
    }
}
