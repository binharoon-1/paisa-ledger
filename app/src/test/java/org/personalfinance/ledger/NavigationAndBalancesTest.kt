package org.personalfinance.ledger

import org.junit.Assert.assertEquals
import org.junit.Test

class NavigationAndBalancesTest {
    @Test fun dragStaysInsideBarWithoutRoundingAwaySmallMovements() {
        assertEquals(0f, tabDragPosition(.5f, -1f, 5), 0f)
        assertEquals(4f, tabDragPosition(3.9f, 1f, 5), 0f)
        assertEquals(1.25f, tabDragPosition(1f, .25f, 5), .001f)
    }

    @Test fun oneNetPerPersonSeparatesEqualOpenBalancesFromSettledOnes() {
        fun balance(id: String, value: Long) =
            LoanBalance("Same name", if (value < 0) "PAYABLE" else "RECEIVABLE", value, id)
        val result = loanSummaries(listOf(balance("a", 200), balance("b", 0), balance("a", -200),
            balance("c", 400), balance("c", -100), balance("d", -200)))
        assertEquals(listOf("Equal balances", "Settled", "Net owed to you", "Net you owe"), result.map { it.label })
        assertEquals(listOf(0L, 0L, 300L, -200L), result.map { it.net.longValueExact() })
    }
}
