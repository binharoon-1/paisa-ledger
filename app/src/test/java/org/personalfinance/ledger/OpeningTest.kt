package org.personalfinance.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class OpeningTest {
    @Test fun reconcilesAccountsReceivablesAndPayables() {
        val opening = reviewOpening(OpeningDraft(
            accounts = listOf(OpeningAccount("Cash", "CASH", "1500.25"), OpeningAccount("Savings", "SAVINGS", "4000.10")),
            loans = listOf(
                OpeningLoan("Person A", Direction.RECEIVABLE, "200.05"),
                OpeningLoan("Person B", Direction.PAYABLE, "700.15")
            )
        ))
        assertEquals("5000.25", formatPkr(opening.netWorth))
        assertEquals(2, opening.accounts.size)
        assertEquals(1, opening.fiscalMonth)
    }

    @Test fun rejectsInvalidMoneyAndOpeningLoans() {
        assertEquals(-1L, parsePaisa("-0.01"))
        assertThrows(IllegalArgumentException::class.java) { parsePaisa("0.001") }
        assertThrows(ArithmeticException::class.java) { parsePaisa("92233720368547758.08") }
        assertThrows(IllegalArgumentException::class.java) {
            reviewOpening(OpeningDraft(loans = listOf(OpeningLoan("Person A", amount = "0"))))
        }
    }

    @Test fun displayGroupsPkrWithoutChangingTheStoredPrecision() {
        assertEquals("5,000.25", displayPkr(500025L))
        assertEquals("-1,234,567.89", displayPkr((-123456789L).toBigInteger()))
        assertEquals("0.01", displayPkr(1L))
        val grouped = moneyGrouping.filter(androidx.compose.ui.text.AnnotatedString("-1234.50"))
        assertEquals("-1,234.50", grouped.text.text)
        assertEquals(9, grouped.offsetMapping.originalToTransformed(8))
        assertEquals(8, grouped.offsetMapping.transformedToOriginal(9))
    }
}
