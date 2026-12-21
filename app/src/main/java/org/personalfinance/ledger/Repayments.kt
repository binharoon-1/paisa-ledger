package org.personalfinance.ledger

import java.math.BigInteger

data class LoanMovement(
    val loanId: String, val personId: String, val direction: String,
    val entryId: Long, val date: String, val amount: Long
)

internal val TransactionKind.repaymentDirection: Direction?
    get() = when (this) {
        TransactionKind.RECEIVE_REPAYMENT -> Direction.RECEIVABLE
        TransactionKind.MAKE_REPAYMENT -> Direction.PAYABLE
        else -> null
    }

internal data class Capacity(val loanId: String, val amount: BigInteger)

// A new entry sorts after other entries on its date. Reserve any principal
// already required by subsequent payments, even when entering a past date.
internal fun repaymentOptions(
    rows: List<LoanMovement>, direction: Direction, date: String, replacing: Long? = null
): Map<String, List<Capacity>> {
    val ordered = rows.filter { it.direction == direction.name && it.entryId != replacing }
        .sortedWith(compareBy({ it.date }, { it.entryId }, { it.loanId }))
    return ordered.groupBy { it.personId }.mapValues { (_, movements) ->
        movements.groupBy { it.loanId }.mapNotNull { (id, history) ->
            var balance = BigInteger.ZERO
            var limit: BigInteger? = null
            for (row in history) {
                if (row.date > date && limit == null) limit = balance
                val change = row.amount.toBigInteger()
                balance += if (direction == Direction.RECEIVABLE) change else -change
                limit = limit?.min(balance)
            }
            val available = limit ?: balance
            if (available.signum() > 0) Capacity(id, available) else null
        }
    }.filterValues { it.isNotEmpty() }
}

internal fun List<Capacity>.available() = fold(BigInteger.ZERO) { sum, loan -> sum + loan.amount }

internal fun List<Capacity>.allocate(amount: Long, date: String): Map<String, Long> {
    val maximum = available()
    require(amount > 0 && amount.toBigInteger() <= maximum) {
        "Available on $date: PKR ${displayPkr(maximum)} after later repayments. Check the person, date or amount."
    }
    var remaining = amount.toBigInteger()
    return buildMap {
        for (loan in this@allocate) {
            val part = remaining.min(loan.amount)
            put(loan.loanId, part.longValueExact())
            remaining -= part
            if (remaining.signum() == 0) break
        }
    }
}
