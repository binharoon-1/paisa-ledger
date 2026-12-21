package org.personalfinance.ledger

import org.junit.Assert.*
import org.junit.Test

class RepaymentsTest {
    private fun movement(id: Long, loan: String, day: Int, amount: Long, who: String = "A",
                         side: String = "RECEIVABLE") =
        LoanMovement(loan, who, side, id, "2032-03-0$day", amount)

    private val rows = listOf(
        movement(1,"loan-a",1,10000), movement(2,"b",2,5000),
        movement(3,"loan-a",4,-7000), movement(4,"c",5,10000),
        movement(5,"d",1,9000,"B"), movement(6,"e",1,-8000,side="PAYABLE")
    )
    @Test fun reservesFutureRepaymentsAndSplitsInDateOrder() {
        val date = "2032-03-02"
        val loans = repaymentOptions(rows.reversed(), Direction.RECEIVABLE, date).getValue("A")
        assertEquals(8000.toBigInteger(), loans.available())
        assertEquals(mapOf("loan-a" to 3000L, "b" to 2000L), loans.allocate(5000, date))
        assertThrows(IllegalArgumentException::class.java) { loans.allocate(8001,date) }
    }
    @Test fun ignoresSettledLoansAndRestoresCapacityForEdits() {
        val paid = rows + movement(7,"loan-a",4,-3000)
        val date = "2032-03-04"
        assertEquals(listOf("b"), repaymentOptions(paid, Direction.RECEIVABLE, date)["A"]!!.map { it.loanId })
        assertEquals(12000.toBigInteger(), repaymentOptions(paid, Direction.RECEIVABLE, date, 3)["A"]!!.available())
        assertTrue(repaymentOptions(rows, Direction.RECEIVABLE, "2032-02-29").isEmpty())
    }
    @Test fun separatesPayablesFromReceivablesAndRespectsIntermediateBalance() {
        val later = rows + movement(8,"e",3,6000,side="PAYABLE") + movement(9,"e",4,-9000,side="PAYABLE")
        assertEquals(2000.toBigInteger(), repaymentOptions(later, Direction.PAYABLE, "2032-03-02")["A"]!!.available())
    }
}
