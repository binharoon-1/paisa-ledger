package org.personalfinance.ledger

enum class TransactionKind(val label: String) {
    INCOME("Income"), EXPENSE("Expense"), TRANSFER("Transfer"),
    LEND("Lend"), BORROW("Borrow"),
    RECEIVE_REPAYMENT("Receive repayment"), MAKE_REPAYMENT("Make repayment"),
    MAHAANA_GAIN("Savings valuation gain"), MAHAANA_LOSS("Savings valuation loss")
}

data class TransactionRequest(
    val token: String,
    val date: String,
    val kind: TransactionKind,
    val account: String,
    val other: String,
    val amount: String,
    val note: String,
    val replaces: Long? = null
)
