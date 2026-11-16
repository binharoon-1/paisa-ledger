package org.personalfinance.ledger

import android.app.Activity
import android.app.Instrumentation
import android.os.Bundle
import androidx.room.Room
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

class LedgerSmokeTest : Instrumentation() {
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        start()
    }

    override fun onStart() {
        val output = Bundle()
        try {
            runBlocking { exerciseLedger() }
            output.putString("stream", "\nLedger, reports, exports, and recovery smoke test passed.\n")
            finish(Activity.RESULT_OK, output)
        } catch (failure: Throwable) {
            android.util.Log.e("FinanceRecoveryTest", "Test failed", failure)
            output.putString("stream", "\n" + failure.stackTraceToString())
            finish(Activity.RESULT_CANCELED, output)
        }
    }

    private suspend fun exerciseLedger() {
        val database = Room.inMemoryDatabaseBuilder(targetContext, LedgerDatabase::class.java).build()
        try {
            val ledger = LedgerRepository(database)
            val empty = Room.inMemoryDatabaseBuilder(targetContext, LedgerDatabase::class.java).build()
            try {
                val fresh = LedgerRepository(empty)
                fresh.openLedger(OpeningDraft())
                check(fresh.accounts.first().isEmpty())
                check(fresh.activeCategories.first().isEmpty())
                check(fresh.people.first().isEmpty())
                check(fresh.history.first().isEmpty())
                fresh.addLookup(LookupGroup.ACCOUNT, "Opening balance fixture", "BANK", "1234.56")
                check(fresh.accounts.first().single().amount == 123456L)
                check(fresh.history.first().isEmpty())
                check(fresh.reportPostings.first().all { it.kind == "OPENING" })
            } finally { empty.close() }
            ledger.openLedger(OpeningDraft(date = "2027-01-01", fiscalMonth = "8",
                accounts = listOf(OpeningAccount("Cash", "CASH", "1000"), OpeningAccount("Savings", "SAVINGS"))))
            ledger.addLookup(LookupGroup.CATEGORY, "Test income", "INCOME")
            ledger.addLookup(LookupGroup.CATEGORY, "Test expense", "EXPENSE")
            val cashId = ledger.activeAccounts.first().single { it.name == "Cash" }.id
            val savingsId = ledger.activeAccounts.first().single { it.name == "Savings" }.id
            ledger.addPerson("Test person")
            val person = ledger.people.first().single()
            fun request(kind: TransactionKind, other: String, amount: String, date: String = "2027-01-01",
                account: String = cashId) =
                TransactionRequest(UUID.randomUUID().toString(), date, kind, account, other, amount, "Fixture")

            val transfer = request(TransactionKind.TRANSFER, savingsId, "200")
            ledger.saveTransaction(transfer)
            ledger.saveTransaction(transfer)
            check(ledger.history.first().size == 1)
            check(ledger.accounts.first().single { it.name == "Savings" }.amount == 20_000L)
            check(runCatching { ledger.saveTransaction(request(TransactionKind.TRANSFER, cashId, "1")) }.isFailure)
            ledger.saveTransaction(request(TransactionKind.MAHAANA_GAIN, "", "25", account = savingsId))

            val income = ledger.activeCategories.first().first { it.kind == "INCOME" }
            val expense = ledger.activeCategories.first().first { it.kind == "EXPENSE" }
            ledger.saveTransaction(request(TransactionKind.INCOME, income.id, "75"))
            ledger.saveTransaction(request(TransactionKind.EXPENSE, expense.id, "20"))
            val expenseEntry = ledger.history.first().first { it.kind == "EXPENSE" }
            ledger.saveTransaction(ledger.loadTransaction(expenseEntry.id).copy(amount = "10"))
            check(ledger.history.first().single { it.kind == "EXPENSE" }.amount == -1_000L)
            check(runCatching { ledger.deleteLookup(LookupGroup.CATEGORY, expense.id) }.isFailure)
            ledger.updateLookup(LookupGroup.CATEGORY, expense.id, expense.name, true)
            check(ledger.activeCategories.first().none { it.id == expense.id })

            ledger.saveTransaction(request(TransactionKind.LEND, person.id, "100"))
            val receivable = ledger.activeLoans.first().single()
            ledger.saveTransaction(request(TransactionKind.RECEIVE_REPAYMENT, receivable.id, "70", "2027-01-03"))
            check(runCatching {
                ledger.saveTransaction(request(TransactionKind.RECEIVE_REPAYMENT, receivable.id, "31", "2027-01-02"))
            }.isFailure)
            ledger.saveTransaction(request(TransactionKind.RECEIVE_REPAYMENT, receivable.id, "30", "2027-01-03"))
            check(ledger.loans.first().single().amount == 0L)
            val lending = ledger.history.first().single { it.kind == "LEND" }
            check(runCatching { ledger.voidTransaction(lending.id) }.isFailure)
            val lastRepayment = ledger.history.first().first { it.kind == "RECEIVE_REPAYMENT" }
            ledger.voidTransaction(lastRepayment.id)
            check(ledger.loans.first().single().amount == 3_000L)
            ledger.saveTransaction(request(TransactionKind.BORROW, person.id, "50"))
            val payable = ledger.activeLoans.first().single { it.direction == Direction.PAYABLE.name }
            ledger.saveTransaction(request(TransactionKind.MAKE_REPAYMENT, payable.id, "15"))
            check(ledger.loans.first().single { it.direction == Direction.PAYABLE.name }.amount == -3_500L)
            check(ledger.accounts.first().single { it.name == "Cash" }.amount == 87_000L)
            check(ledger.accounts.first().single { it.name == "Savings" }.amount == 22_500L)
            val settings = requireNotNull(ledger.settings.first())
            val rows = ledger.reportPostings.first()
            val date = java.time.LocalDate.parse("2027-01-01")
            val period = reportPeriod(PeriodMode.FISCAL, date, date, settings.fiscalMonth)
            check(period.label == "2026-08-01 to 2027-07-31")
            val values = totals(rows, period)
            check(decimal(values.income) == "75.00")
            check(decimal(values.expense) == "10.00")
            check(decimal(values.transfers) == "200.00")
            check(decimal(values.netWorth) == "1090.00")
            check(decimal(values.savingsContributions) == "200.00")
            check(decimal(values.valuation) == "25.00")
            val targets = ledger.statementTargets.first()
            val cash = buildStatement(rows, period, settings, targets.single { it.id == cashId })
            check(cash.coverage == "Ledger coverage starts 2027-01-01")
            check(cash.opening == zero && decimal(requireNotNull(cash.closing)) == "870.00")
            val loan = buildStatement(rows, period, settings, targets.single { it.id == payable.id })
            check(decimal(requireNotNull(loan.closing)) == "35.00")
            val transactions = buildStatement(rows, period, settings)
            check(transactions.lines.count { it.type == "Transfer" } == 1)
            val output = java.io.ByteArrayOutputStream()
            writeCsv(cash.copy(lines = cash.lines + cash.lines.last().copy(note = "=1+1, \"quoted\"")), output)
            val csv = output.toString("UTF-8")
            check(csv.contains("Closing balance") && csv.contains("870.00"))
            check(csv.contains("'=1+1, \"\"quoted\"\""))
            val file = java.io.File.createTempFile("statement", ".pdf", targetContext.cacheDir)
            try {
                file.outputStream().use { writePdf(cash.copy(lines = List(120) { cash.lines.last() }), it) }
                android.os.ParcelFileDescriptor.open(file, android.os.ParcelFileDescriptor.MODE_READ_ONLY).let {
                    android.graphics.pdf.PdfRenderer(it).use { renderer -> check(renderer.pageCount > 1) }
                }
            } finally { file.delete() }
            ledger.setFiscalMonth(7)
            check(ledger.settings.first()?.fiscalMonth == 7)
            val password = "Synthetic recovery passphrase"
            android.util.Log.i("FinanceRecoveryTest", "Snapshot")
            val snapshot = ledger.backupSnapshot()
            android.util.Log.i("FinanceRecoveryTest", "Encrypt")
            val encrypted = LedgerBackup.encrypt(snapshot, password)
            android.util.Log.i("FinanceRecoveryTest", "Encrypted")
            fun decode(bytes: ByteArray, secret: String = password) =
                LedgerBackup.read(bytes.inputStream(), secret)
            check(!encrypted.contentEquals(LedgerBackup.encrypt(snapshot, password)))
            android.util.Log.i("FinanceRecoveryTest", "Wrong password")
            check(runCatching { decode(encrypted, "Incorrect password") }.exceptionOrNull()
                is javax.crypto.AEADBadTagException)
            android.util.Log.i("FinanceRecoveryTest", "Tamper")
            val damaged = encrypted.copyOf()
            damaged[damaged.lastIndex] = (damaged.last().toInt() xor 1).toByte()
            check(runCatching { decode(damaged) }.exceptionOrNull() is javax.crypto.AEADBadTagException)
            android.util.Log.i("FinanceRecoveryTest", "Version")
            val unsupported = encrypted.copyOf()
            unsupported[8] = '9'.code.toByte()
            check(runCatching { decode(unsupported) }.isFailure)

            android.util.Log.i("FinanceRecoveryTest", "Open fresh DB")
            val fresh = Room.inMemoryDatabaseBuilder(targetContext, LedgerDatabase::class.java).build()
            try {
                val restored = LedgerRepository(fresh)
                android.util.Log.i("FinanceRecoveryTest", "Decode")
            val decoded = decode(encrypted)
                android.util.Log.i("FinanceRecoveryTest", "Validate")
            restored.validateBackup(targetContext, decoded)
                android.util.Log.i("FinanceRecoveryTest", "Read empty ledger")
            check(restored.settings.first() == null)
                android.util.Log.i("FinanceRecoveryTest", "Restore")
            restored.restoreBackup(decoded)
                android.util.Log.i("FinanceRecoveryTest", "Read restored ledger")
            check(restored.settings.first() == ledger.settings.first())
                check(restored.reportPostings.first() == rows)
                check(totals(restored.reportPostings.first(), period) == values)
                restored.addPerson("Replacement fixture")
                check(restored.people.first().size == 2)
                val invalid = decode(encrypted)
                invalid.rows.getJSONArray("Posting").getJSONObject(0).put("amount", 42)
                check(runCatching { restored.restoreBackup(invalid) }.isFailure)
                check(restored.people.first().size == 2)
                check(restored.reportPostings.first() == rows)
                restored.restoreBackup(decoded)
                check(restored.people.first().size == 1)
                check(restored.reportPostings.first() == rows)
            } finally { fresh.close() }


        } finally {
            database.close()
        }
    }
}
