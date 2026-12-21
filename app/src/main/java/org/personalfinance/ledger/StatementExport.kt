package org.personalfinance.ledger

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
