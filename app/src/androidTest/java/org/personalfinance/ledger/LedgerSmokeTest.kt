package org.personalfinance.ledger

import android.app.Activity
import android.app.Instrumentation
import android.os.Bundle
import androidx.room.Room
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

class LedgerSmokeTest : Instrumentation() {
    private var preview = false
    private var focused = false

    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        preview = arguments?.getString("preview") == "true"
        focused = arguments?.getString("repayments") == "true"
        start()
    }

    override fun onStart() {
        val output = Bundle()
        try {
            runBlocking {
                exerciseRepayments()
                if (!focused) exerciseLedger()
            }
            output.putString("stream", if (focused) "Repayments passed." else if (preview) "PDF preview test passed." else "\nLedger, reports, exports, and recovery smoke test passed.\n")
            finish(Activity.RESULT_OK, output)
        } catch (failure: Throwable) {
            android.util.Log.e("FinanceRecoveryTest", "Test failed", failure)
            output.putString("stream", "\n" + failure.stackTraceToString())
            finish(Activity.RESULT_CANCELED, output)
        }
    }

    private suspend fun exerciseRepayments() {
        val db = Room.inMemoryDatabaseBuilder(targetContext, LedgerDatabase::class.java).build()
        val restored = Room.inMemoryDatabaseBuilder(targetContext, LedgerDatabase::class.java).build()
        try {
            val ledger = LedgerRepository(db)
            ledger.openLedger(OpeningDraft(date = "2026-08-01",
                accounts = listOf(OpeningAccount("Cash", "CASH", "500")),
                loans = listOf(OpeningLoan("Test", Direction.RECEIVABLE, "50"),
                    OpeningLoan("Test", Direction.PAYABLE, "60"))))
            val person = ledger.people.first().single()
            val cash = ledger.activeAccounts.first().single()
            fun request(kind: TransactionKind, amount: String, day: Int) =
                TransactionRequest(UUID.randomUUID().toString(), "2026-08-0$day", kind, cash.id, person.id, amount, "")
            ledger.saveTransaction(request(TransactionKind.LEND, "40", 2))
            ledger.saveTransaction(request(TransactionKind.BORROW, "30", 2))
            ledger.saveTransaction(request(TransactionKind.RECEIVE_REPAYMENT, "20", 4))
            val payment = request(TransactionKind.RECEIVE_REPAYMENT, "65", 3)
            ledger.saveTransaction(payment)
            ledger.saveTransaction(payment)
            val id = ledger.history.first().single { it.amount == 6500L }.id
            check(db.ledger().entryPostings(id).size == 3)
            val edit = ledger.loadTransaction(id)
            check(edit.other == person.id)
            check(runCatching { ledger.saveTransaction(edit.copy(amount = "71")) }.isFailure)
            check(ledger.history.first().single { it.id == id }.amount == 6500L)
            ledger.saveTransaction(edit.copy(amount = "70"))
            ledger.saveTransaction(request(TransactionKind.MAKE_REPAYMENT, "90", 3))
            check(ledger.loans.first().all { it.amount == 0L })
            check(ledger.history.first().size == 5)
            check(ledger.accounts.first().single().amount == 49000L)
            val before = ledger.history.first()
            for (row in before.filter { it.kind == "LEND" || it.kind == "MAKE_REPAYMENT" }) {
                val postings = db.ledger().entryPostings(row.id)
                ledger.saveTransaction(ledger.loadTransaction(row.id).copy(note = "Corrected"))
                check(db.ledger().entryPostings(row.id) == postings)
                check(ledger.history.first().single { it.id == row.id }.note == "Corrected")
            }
            val copy = LedgerRepository(restored)
            copy.restoreBackup(ledger.backupSnapshot())
            check(copy.reportPostings.first() == ledger.reportPostings.first())
            val split = copy.history.first().single { it.amount == -9000L }
            copy.voidTransaction(split.id)
            check(copy.loans.first().sumOf { it.amount } == -9000L)
        } finally {
            restored.close()
            db.close()
        }
    }

    private fun progress(step: String) {
        sendStatus(1, Bundle().apply { putString("stream", "\n$step\n") })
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
            check(ledger.activeLoans.first().size == 1)
            ledger.saveTransaction(request(TransactionKind.RECEIVE_REPAYMENT, person.id, "70", "2027-01-03"))
            check(runCatching {
                ledger.saveTransaction(request(TransactionKind.RECEIVE_REPAYMENT, person.id, "31", "2027-01-02"))
            }.isFailure)
            ledger.saveTransaction(request(TransactionKind.RECEIVE_REPAYMENT, person.id, "30", "2027-01-03"))
            check(ledger.loans.first().single().amount == 0L)
            val lending = ledger.history.first().single { it.kind == "LEND" }
            check(runCatching { ledger.voidTransaction(lending.id) }.isFailure)
            val lastRepayment = ledger.history.first().first { it.kind == "RECEIVE_REPAYMENT" }
            ledger.voidTransaction(lastRepayment.id)
            check(ledger.loans.first().single().amount == 3_000L)
            ledger.saveTransaction(request(TransactionKind.BORROW, person.id, "50"))
            val payable = ledger.activeLoans.first().single { it.direction == Direction.PAYABLE.name }
            ledger.saveTransaction(request(TransactionKind.MAKE_REPAYMENT, person.id, "15"))
            check(ledger.loans.first().single { it.direction == Direction.PAYABLE.name }.amount == -3_500L)
            check(ledger.accounts.first().single { it.name == "Cash" }.amount == 87_000L)
            check(ledger.accounts.first().single { it.name == "Savings" }.amount == 22_500L)
            val settings = requireNotNull(ledger.settings.first())
            val rows = ledger.reportPostings.first()
            val date = java.time.LocalDate.parse("2027-01-01")
            val period = reportPeriod(PeriodMode.FISCAL, date, date, settings.fiscalMonth)
            check(period.label == "2026-08-01 to 2027-07-31")
            val values = totals(rows, period)
            val cashFlow = ledger.cashFlow(period).first()
            check(cashFlow.size == 2 && cashFlow.all { it.bucketKind == "ACCOUNT" })
            check(ledger.lastEntryDate.first() == "2027-01-03")
            val dashboard = summarizeCashFlow(DashboardRequest(HomePeriod.ALL, period.start, date), period, cashFlow)
            check(dashboard.income == values.income && dashboard.expenses == values.expense)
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
                file.outputStream().use { writePdf(cash.copy(lines = List(120) { cash.lines.last() }), it, targetContext) }
                android.os.ParcelFileDescriptor.open(file, android.os.ParcelFileDescriptor.MODE_READ_ONLY).let {
                    android.graphics.pdf.PdfRenderer(it).use { renderer -> check(renderer.pageCount > 1) }
                }
            } finally { file.delete() }
            if (preview) {
                // Only synthetic, in-memory test entries are used for visual regression checks.
                val sample = transactions.copy(lines = transactions.lines + List(25) { transactions.lines.last() } +
                    transactions.lines.last().copy(note = "Long description ".repeat(140)))
                targetContext.cacheDir.resolve("preview.pdf").outputStream().use {
                    writePdf(sample, it, targetContext)
                }
                return
            }
            ledger.setFiscalMonth(7)
            check(ledger.settings.first()?.fiscalMonth == 7)
            val password = "Synthetic recovery passphrase"
            progress("Snapshot")
            val snapshot = ledger.backupSnapshot()
            progress("Encrypt")
            val encrypted = LedgerBackup.encrypt(snapshot, password)
            progress("Encrypted")
            fun decode(bytes: ByteArray, secret: String = password) =
                LedgerBackup.read(bytes.inputStream(), secret)
            check(!encrypted.contentEquals(LedgerBackup.encrypt(snapshot, password)))
            progress("Wrong password")
            check(runCatching { decode(encrypted, "Incorrect password") }.exceptionOrNull()
                is javax.crypto.AEADBadTagException)
            progress("Tamper")
            val damaged = encrypted.copyOf()
            damaged[damaged.lastIndex] = (damaged.last().toInt() xor 1).toByte()
            check(runCatching { decode(damaged) }.exceptionOrNull() is javax.crypto.AEADBadTagException)
            progress("Version")
            val unsupported = encrypted.copyOf()
            unsupported[8] = '9'.code.toByte()
            check(runCatching { decode(unsupported) }.isFailure)

            progress("Open fresh DB")
            val fresh = Room.inMemoryDatabaseBuilder(targetContext, LedgerDatabase::class.java).build()
            try {
                val restored = LedgerRepository(fresh)
                progress("Decode")
                val decoded = decode(encrypted)
                progress("Validate")
                restored.validateBackup(targetContext, decoded)
                progress("Read empty ledger")
                check(restored.settings.first() == null)
                progress("Restore")
                restored.restoreBackup(decoded)
                progress("Read restored ledger")
                check(restored.settings.first() == ledger.settings.first())
                check(restored.reportPostings.first() == rows)
                check(totals(restored.reportPostings.first(), period) == values)
                progress("Add replacement")
                restored.addPerson("Replacement fixture")
                check(restored.people.first().size == 2)
                progress("Check invalid backup rollback")
                val invalid = decode(encrypted)
                invalid.rows.getJSONArray("Posting").getJSONObject(0).put("amount", 42)
                check(runCatching { restored.restoreBackup(invalid) }.isFailure)
                progress("Read rollback")
                check(restored.people.first().size == 2)
                check(restored.reportPostings.first() == rows)
                progress("Restore again")
                restored.restoreBackup(decoded)
                check(restored.people.first().size == 1)
                check(restored.reportPostings.first() == rows)
            } finally { fresh.close() }


        } finally {
            database.close()
        }
    }
}
