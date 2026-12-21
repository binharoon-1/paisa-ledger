package org.personalfinance.ledger

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class PdfRowsTest {
    private val date = "2032-03-12"
    private val period = ReportPeriod(LocalDate.parse(date), LocalDate.parse("2032-04-01"))
    private val settings = LedgerSettings(date = date, fiscalMonth = 7)
    private val expense = ReportPosting(2, date, "EXPENSE", "Fixture", "a", "ACCOUNT", "Cash", "Supplies", -12345)

    @Test fun separatesOpeningFromCashFlowAndMapsColumns() {
        val opening = expense.copy(id = 1, kind = "OPENING", amount = 1234567, note = "", category = "")
        val report = buildStatement(listOf(opening, expense), period, settings)
        assertEquals(listOf("Cash", "3", "03/12/32", "Income", "General", "Opening Balance", "PKR  12,345.67"),
            report.pdfOpenings.single().pdfCells())
        assertEquals(listOf("Cash", "3", "03/12/32", "Expense", "Supplies", "Fixture", "PKR  (123.45)"),
            report.lines.single().pdfCells())
        val account = buildStatement(listOf(opening, expense), period, settings, StatementTarget("a", "Cash", "ACCOUNT"))
        assertEquals(1222222.toBigInteger(), account.closing)
        assertEquals(1, account.pdfOpenings.size)
    }

    @Test fun keepsLoanPersonAndNoteAndTransferDestination() {
        val loan = expense.copy(kind = "LEND", category = "", note = "Bus fare")
        val person = loan.copy(bucketId = "l", bucketKind = "RECEIVABLE", label = "Person A", amount = 12345)
        val cells = buildStatement(listOf(loan, person), period, settings).lines.single().pdfCells()
        assertEquals(listOf("Loans", "Loans Given", "Person A · Bus fare"), cells.subList(3, 6))
        val transfer = loan.copy(kind = "TRANSFER")
        val dest = transfer.copy(bucketId = "b", label = "Wallet", amount = 12345)
        val row = buildStatement(listOf(dest, transfer), period, settings).lines.single().pdfCells()
        assertEquals("Cash", row[0])
        assertEquals("To Wallet", row[4])
    }
}
