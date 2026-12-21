package org.personalfinance.ledger

import android.content.Context
import androidx.room.*
import java.util.UUID
import kotlinx.coroutines.flow.Flow

@Entity
data class Bucket(@PrimaryKey val id: String, val kind: String)

@Entity(foreignKeys = [ForeignKey(entity = Bucket::class, parentColumns = ["id"], childColumns = ["id"])])
data class Account(@PrimaryKey val id: String, val name: String, val type: String, val archived: Boolean = false)

@Entity
data class Category(@PrimaryKey val id: String, val name: String, val kind: String, val archived: Boolean = false)

@Entity
data class Person(@PrimaryKey val id: String, val name: String, val archived: Boolean = false)

@Entity(
    foreignKeys = [
        ForeignKey(entity = Person::class, parentColumns = ["id"], childColumns = ["personId"]),
        ForeignKey(entity = Bucket::class, parentColumns = ["id"], childColumns = ["id"])
    ],
    indices = [Index("personId")]
)
data class Loan(@PrimaryKey val id: String, val personId: String, val direction: String)

@Entity(
    foreignKeys = [ForeignKey(entity = Category::class, parentColumns = ["id"], childColumns = ["categoryId"])],
    indices = [Index(value = ["date", "id"]), Index("categoryId")]
)
data class JournalEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: String,
    val kind: String,
    val createdAt: Long,
    val categoryId: String? = null,
    val note: String = ""
)

@Entity(
    primaryKeys = ["entryId", "bucketId"],
    foreignKeys = [
        ForeignKey(entity = JournalEntry::class, parentColumns = ["id"], childColumns = ["entryId"]),
        ForeignKey(entity = Bucket::class, parentColumns = ["id"], childColumns = ["bucketId"])
    ],
    indices = [Index("bucketId")]
)
data class Posting(val entryId: Long, val bucketId: String, val amount: Long)

@Entity
data class LedgerSettings(
    @PrimaryKey val id: String = "ledger",
    val date: String,
    val fiscalMonth: Int,
    val currency: String = "PKR"
)

data class AccountBalance(val name: String, val amount: Long, val id: String)
data class HistoryRow(
    val id: Long, val date: String, val kind: String, val note: String, val amount: Long,
    val account: String, val destination: String?, val category: String?, val person: String?
)
data class LoanBalance(val name: String, val direction: String, val amount: Long, val personId: String)

@Dao
interface LedgerDao {
    @Query("SELECT * FROM LedgerSettings WHERE id = 'ledger'")
    fun observeSettings(): Flow<LedgerSettings?>

    @Query("SELECT * FROM LedgerSettings WHERE id = 'ledger'")
    suspend fun settings(): LedgerSettings?

    @Query("""
        SELECT a.id, a.name, COALESCE(SUM(p.amount), 0) AS amount
        FROM Account a LEFT JOIN Posting p ON p.bucketId = a.id
        GROUP BY a.id ORDER BY a.name
    """)
    fun accounts(): Flow<List<AccountBalance>>

    @Query("""
        SELECT person.name, l.personId, l.direction, COALESCE(SUM(p.amount), 0) AS amount
        FROM Loan l JOIN Person person ON person.id = l.personId
        LEFT JOIN Posting p ON p.bucketId = l.id
        GROUP BY l.id ORDER BY person.name, l.id
    """)
    fun loans(): Flow<List<LoanBalance>>

    @Query("SELECT * FROM Account ORDER BY name")
    fun allAccounts(): Flow<List<Account>>
    @Query("SELECT * FROM Category ORDER BY kind, name")
    fun allCategories(): Flow<List<Category>>
    @Query("SELECT * FROM Person ORDER BY name")
    fun allPeople(): Flow<List<Person>>
    @Query("UPDATE Account SET name = :name, archived = :archived WHERE id = :id")
    suspend fun updateAccount(id: String, name: String, archived: Boolean)
    @Query("UPDATE Category SET name = :name, archived = :archived WHERE id = :id")
    suspend fun updateCategory(id: String, name: String, archived: Boolean)
    @Query("UPDATE Person SET name = :name, archived = :archived WHERE id = :id")
    suspend fun updatePerson(id: String, name: String, archived: Boolean)
    @Query("DELETE FROM Account WHERE id = :id AND NOT EXISTS (SELECT 1 FROM Posting WHERE bucketId = :id)")
    suspend fun deleteAccount(id: String): Int
    @Query("DELETE FROM Bucket WHERE id = :id")
    suspend fun deleteBucket(id: String)
    @Query("DELETE FROM Category WHERE id = :id AND NOT EXISTS (SELECT 1 FROM JournalEntry WHERE categoryId = :id)")
    suspend fun deleteCategory(id: String): Int
    @Query("DELETE FROM Person WHERE id = :id AND NOT EXISTS (SELECT 1 FROM Loan WHERE personId = :id)")
    suspend fun deletePerson(id: String): Int

    @Query("SELECT * FROM Account WHERE archived = 0 ORDER BY name")
    fun activeAccounts(): Flow<List<Account>>
    @Query("SELECT * FROM Category WHERE archived = 0 ORDER BY name")
    fun activeCategories(): Flow<List<Category>>
    @Query("SELECT * FROM Person WHERE archived = 0 ORDER BY name")
    fun people(): Flow<List<Person>>
    @Query("SELECT * FROM Loan")
    fun activeLoans(): Flow<List<Loan>>
    @Query("""
        SELECT DISTINCT e.id, e.date, e.kind, e.note, p.amount, a.name AS account,
               destination.name AS destination, c.name AS category, person.name AS person
        FROM JournalEntry e JOIN Posting p ON p.entryId = e.id
        JOIN Account a ON a.id = p.bucketId
        JOIN Posting counter ON counter.entryId = e.id AND counter.bucketId != p.bucketId
        LEFT JOIN Account destination ON destination.id = counter.bucketId
        LEFT JOIN Category c ON c.id = e.categoryId
        LEFT JOIN Loan loan ON loan.id = counter.bucketId
        LEFT JOIN Person person ON person.id = loan.personId
        WHERE e.kind NOT IN ('OPENING', 'SUBMISSION') AND (e.kind != 'TRANSFER' OR p.amount < 0)
        ORDER BY e.date DESC, e.id DESC
    """)
    fun history(): Flow<List<HistoryRow>>

    @Query("SELECT * FROM Account WHERE id = :id AND archived = 0")
    suspend fun account(id: String): Account?
    @Query("SELECT * FROM Category WHERE id = :id AND archived = 0")
    suspend fun category(id: String): Category?
    @Query("SELECT * FROM Person WHERE id = :id AND archived = 0")
    suspend fun activePerson(id: String): Person?
    @Query("SELECT * FROM Loan WHERE id = :id")
    suspend fun findLoan(id: String): Loan?
    @Query("""
        SELECT l.id AS loanId, l.personId, l.direction, p.entryId, e.date, p.amount
        FROM Loan l JOIN Posting p ON p.bucketId=l.id JOIN JournalEntry e ON e.id=p.entryId
    """)
    fun loanMovements(): Flow<List<LoanMovement>>

    @Query("""
        SELECT l.id AS loanId, l.personId, l.direction, p.entryId, e.date, p.amount
        FROM Loan l JOIN Posting p ON p.bucketId=l.id JOIN JournalEntry e ON e.id=p.entryId
        WHERE l.personId=:personId
    """)
    suspend fun personMovements(personId: String): List<LoanMovement>
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun ensureBucket(row: Bucket)
    @Query("SELECT * FROM JournalEntry WHERE note = :marker AND kind = 'SUBMISSION'")
    suspend fun submission(marker: String): JournalEntry?

    @Query("SELECT * FROM JournalEntry WHERE id = :id")
    suspend fun findEntry(id: Long): JournalEntry?
    @Query("SELECT * FROM Posting WHERE entryId = :id")
    suspend fun entryPostings(id: Long): List<Posting>
    @Query("SELECT COUNT(*) FROM Posting WHERE bucketId = :id")
    suspend fun postingCount(id: String): Int
    @Query("SELECT id FROM Account WHERE id = :id")
    suspend fun accountId(id: String): String?
    @Query("UPDATE JournalEntry SET note = :note WHERE id = :id")
    suspend fun updateNote(id: Long, note: String)
    @Query("DELETE FROM Posting WHERE entryId = :id")
    suspend fun deletePostings(id: Long)
    @Query("DELETE FROM JournalEntry WHERE id = :id")
    suspend fun deleteEntry(id: Long)
    @Query("DELETE FROM Loan WHERE id = :id")
    suspend fun deleteLoan(id: String)

    @Query("""
        SELECT e.id, e.date, e.kind, e.note, p.bucketId, b.kind AS bucketKind,
            COALESCE(a.name, person.name, b.kind) AS label, COALESCE(c.name, '') AS category,
            p.amount, e.categoryId, e.createdAt, a.type AS accountType
        FROM JournalEntry e JOIN Posting p ON p.entryId = e.id JOIN Bucket b ON b.id = p.bucketId
        LEFT JOIN Account a ON a.id = b.id LEFT JOIN Loan l ON l.id = b.id
        LEFT JOIN Person person ON person.id = l.personId LEFT JOIN Category c ON c.id = e.categoryId
        ORDER BY e.date, e.id, p.bucketId
    """)
    fun reportPostings(): Flow<List<ReportPosting>>

    // Home only needs the account side of cash-flow entries in the selected period.
    @Query("""
        SELECT e.id, e.date, e.kind, '' AS note, p.bucketId, 'ACCOUNT' AS bucketKind,
               '' AS label, COALESCE(c.name, '') AS category, p.amount, e.categoryId,
               e.createdAt, a.type AS accountType
        FROM JournalEntry e JOIN Posting p ON e.id=p.entryId
        JOIN Account a ON a.id=p.bucketId LEFT JOIN Category c ON e.categoryId=c.id
        WHERE e.date >= :start AND e.date < :end AND e.kind IN ('INCOME', 'EXPENSE')
    """)
    fun cashFlow(start: String, end: String): Flow<List<ReportPosting>>

    @Query("SELECT MAX(date) FROM JournalEntry WHERE kind != 'SUBMISSION'")
    fun lastEntryDate(): Flow<String?>

    @Query("""
        SELECT id, name AS label, 'ACCOUNT' AS kind FROM Account
        UNION ALL
        SELECT l.id, p.name || CASE l.direction WHEN 'RECEIVABLE' THEN ' · Owed to you' ELSE ' · You owe' END
            || ' · ' || COALESCE((SELECT MIN(e.date) FROM Posting x JOIN JournalEntry e ON e.id=x.entryId
                WHERE x.bucketId=l.id), 'Opening') || ' · #' ||
                (SELECT MIN(x.entryId) FROM Posting x WHERE x.bucketId=l.id), l.direction
        FROM Loan l JOIN Person p ON p.id = l.personId
        ORDER BY label
    """)
    fun statementTargets(): Flow<List<StatementTarget>>

    @Query("UPDATE LedgerSettings SET fiscalMonth = :month WHERE id = 'ledger'")
    suspend fun updateFiscalMonth(month: Int)

    @Insert suspend fun buckets(rows: List<Bucket>)
    @Insert suspend fun accounts(rows: List<Account>)
    @Insert suspend fun categories(rows: List<Category>)
    @Insert suspend fun person(row: Person)
    @Insert suspend fun loan(row: Loan)
    @Insert suspend fun entry(row: JournalEntry): Long
    @Insert suspend fun postings(rows: List<Posting>)
    @Insert suspend fun settings(row: LedgerSettings)
}

@Database(
    entities = [Bucket::class, Account::class, Category::class, Person::class,
        Loan::class, JournalEntry::class, Posting::class, LedgerSettings::class],
    version = 1,
    exportSchema = true
)
abstract class LedgerDatabase : RoomDatabase() {
    abstract fun ledger(): LedgerDao

    companion object {
        @Volatile private var instance: LedgerDatabase? = null

        fun open(context: Context): LedgerDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, LedgerDatabase::class.java, "finance.db")
                .build().also { instance = it }
        }
    }
}

class LedgerRepository(private val database: LedgerDatabase) {
    internal suspend fun backupSnapshot() = LedgerBackup.snapshot(database)
    internal suspend fun restoreBackup(snapshot: BackupSnapshot) = LedgerBackup.restore(database, snapshot)
    internal suspend fun validateBackup(context: Context, snapshot: BackupSnapshot) {
        val staging = Room.inMemoryDatabaseBuilder(context.applicationContext, LedgerDatabase::class.java).build()
        try { LedgerBackup.restore(staging, snapshot) } finally { staging.close() }
    }
    private val dao = database.ledger()
    val settings = dao.observeSettings()
    val accounts = dao.accounts()
    val loans = dao.loans()

    suspend fun openLedger(draft: OpeningDraft) = database.withTransaction {
        if (dao.settings() != null) return@withTransaction
        val plan = reviewOpening(draft)
        dao.buckets(listOf(Bucket(OPENING_EQUITY, "EQUITY")))
        plan.accounts.forEach { opening ->
            val id = newId()
            dao.buckets(listOf(Bucket(id, "ACCOUNT")))
            dao.accounts(listOf(Account(id, opening.name, opening.type)))
            postOpening(plan.date.toString(), id, opening.amount)
        }
        val people = mutableMapOf<String, String>()
        plan.loans.forEach { principal ->
            val personId = people.getOrPut(principal.name) {
                newId().also { dao.person(Person(it, principal.name)) }
            }
            val loanId = newId()
            dao.buckets(listOf(Bucket(loanId, principal.direction.name)))
            dao.loan(Loan(loanId, personId, principal.direction.name))
            postOpening(plan.date.toString(), loanId, signedPrincipal(principal))
        }
        dao.settings(LedgerSettings(date = plan.date.toString(), fiscalMonth = plan.fiscalMonth))
    }

    val reportPostings = dao.reportPostings()
    val lastEntryDate = dao.lastEntryDate()
    fun cashFlow(period: ReportPeriod) = dao.cashFlow(period.start.toString(), period.end.toString())
    val statementTargets = dao.statementTargets()

    suspend fun setFiscalMonth(month: Int) {
        require(month in 1..12)
        dao.updateFiscalMonth(month)
    }

    val activeAccounts = dao.activeAccounts()
    val activeCategories = dao.activeCategories()
    val people = dao.people()
    val activeLoans = dao.activeLoans()
    val loanMovements = dao.loanMovements()
    val history = dao.history()

    val allAccounts = dao.allAccounts()
    val allCategories = dao.allCategories()
    val allPeople = dao.allPeople()

    suspend fun addLookup(group: LookupGroup, name: String, type: String, openingBalance: String = "") =
        database.withTransaction {
            val label = name.trim()
            require(label.isNotEmpty()) { "Enter a name." }
            val id = newId()
            when (group) {
                LookupGroup.ACCOUNT -> {
                    val amount = parsePaisa(openingBalance.ifBlank { "0" })
                    val settings = requireNotNull(dao.settings()) { "Open the ledger first." }
                    val openingDate = maxOf(java.time.LocalDate.now().toString(), settings.date)
                    dao.buckets(listOf(Bucket(id, "ACCOUNT")))
                    dao.accounts(listOf(Account(id, label, type)))
                    if (amount != 0L) {
                        dao.ensureBucket(Bucket(OPENING_EQUITY, "EQUITY"))
                        postOpening(openingDate, id, amount)
                    }
                }
                LookupGroup.CATEGORY -> dao.categories(listOf(Category(id, label, type)))
                LookupGroup.PERSON -> dao.person(Person(id, label))
            }
            id
        }

    suspend fun updateLookup(group: LookupGroup, id: String, name: String, archived: Boolean) {
        val label = name.trim()
        require(label.isNotEmpty()) { "Enter a name." }
        when (group) {
            LookupGroup.ACCOUNT -> dao.updateAccount(id, label, archived)
            LookupGroup.CATEGORY -> dao.updateCategory(id, label, archived)
            LookupGroup.PERSON -> dao.updatePerson(id, label, archived)
        }
    }

    suspend fun deleteLookup(group: LookupGroup, id: String) = database.withTransaction {
        val affected = when (group) {
            LookupGroup.ACCOUNT -> dao.deleteAccount(id).also { if (it != 0) dao.deleteBucket(id) }
            LookupGroup.CATEGORY -> dao.deleteCategory(id)
            LookupGroup.PERSON -> dao.deletePerson(id)
        }
        require(affected == 1) { "This record has history. Archive it to retain past entries." }
    }

    suspend fun addPerson(name: String) {
        require(name.isNotBlank()) { "Enter a person's name." }
        dao.person(Person(newId(), name.trim()))
    }

    suspend fun loadTransaction(id: Long): TransactionRequest = database.withTransaction { readTransaction(id) }

    private suspend fun readTransaction(id: Long): TransactionRequest {
        val entry = requireNotNull(dao.findEntry(id))
        val kind = TransactionKind.valueOf(entry.kind)
        val postings = dao.entryPostings(id)
        val account = postings.first { posting ->
            dao.accountId(posting.bucketId) != null &&
                (kind != TransactionKind.TRANSFER || posting.amount < 0)
        }
        val counter = postings.first { it.bucketId != account.bucketId }
        val other = when (kind) {
            TransactionKind.LEND, TransactionKind.BORROW,
            TransactionKind.RECEIVE_REPAYMENT, TransactionKind.MAKE_REPAYMENT -> requireNotNull(dao.findLoan(counter.bucketId)).personId
            else -> entry.categoryId ?: counter.bucketId
        }
        return TransactionRequest(newId(), entry.date, kind, account.bucketId, other,
            formatPkr(kotlin.math.abs(account.amount)), entry.note, id)
    }

    suspend fun voidTransaction(id: Long) = database.withTransaction { removeTransaction(id) }

    private suspend fun removeTransaction(id: Long) {
        val entry = requireNotNull(dao.findEntry(id)) { "Transaction no longer exists." }
        val kind = TransactionKind.valueOf(entry.kind)
        val createdLoan = when (kind) {
            TransactionKind.LEND, TransactionKind.BORROW -> dao.entryPostings(id)
                .firstNotNullOf { dao.findLoan(it.bucketId) }
            else -> null
        }
        if (createdLoan != null) {
            require(dao.postingCount(createdLoan.id) == 1) {
                "This loan has repayments. Correct or void those repayments first."
            }
        }
        dao.deletePostings(id)
        dao.deleteEntry(id)
        if (createdLoan != null) {
            dao.deleteLoan(createdLoan.id)
            dao.deleteBucket(createdLoan.id)
        }
    }

    suspend fun saveTransaction(request: TransactionRequest) = database.withTransaction {
        if (dao.submission(request.token) != null) return@withTransaction
        request.replaces?.let { id ->
            val original = readTransaction(id)
            // A description edit must not move payments between loans or orphan repayments.
            if (original.copy(token = request.token, note = request.note) ==
                request.copy(amount = formatPkr(parsePaisa(request.amount)))) {
                dao.updateNote(id, request.note.trim())
                dao.entry(JournalEntry(date = request.date, kind = "SUBMISSION",
                    createdAt = System.currentTimeMillis(), note = request.token))
                return@withTransaction
            }
            removeTransaction(id)
        }
        val settings = requireNotNull(dao.settings()) { "Open the ledger first." }
        val date = runCatching { java.time.LocalDate.parse(request.date) }.getOrNull()
        require(date != null && date.year in 1..9999 && request.date >= settings.date) {
            "Enter a valid date on or after the opening date."
        }
        val amount = parsePaisa(request.amount)
        require(amount > 0) { "Enter an amount greater than zero." }
        val account = requireNotNull(dao.account(request.account)) { "Select an account." }
        val kind = request.kind
        var categoryId: String? = null
        val (offsets, change) = when (kind) {
            TransactionKind.INCOME, TransactionKind.EXPENSE -> {
                val category = requireNotNull(dao.category(request.other)) { "Select a category." }
                require(category.kind == kind.name) { "Select a category for this transaction type." }
                categoryId = category.id
                val bucket = "internal:${kind.name}"
                dao.ensureBucket(Bucket(bucket, kind.name))
                mapOf(bucket to amount) to if (kind == TransactionKind.INCOME) amount else -amount
            }
            TransactionKind.TRANSFER -> {
                val destination = requireNotNull(dao.account(request.other)) { "Select a destination." }
                require(destination.id != account.id) { "Select two different accounts." }
                mapOf(destination.id to amount) to -amount
            }
            TransactionKind.LEND, TransactionKind.BORROW -> {
                val person = requireNotNull(dao.activePerson(request.other)) { "Select a person." }
                val direction = if (kind == TransactionKind.LEND) Direction.RECEIVABLE else Direction.PAYABLE
                val id = newId()
                dao.buckets(listOf(Bucket(id, direction.name)))
                dao.loan(Loan(id, person.id, direction.name))
                mapOf(id to amount) to if (direction == Direction.RECEIVABLE) -amount else amount
            }
            TransactionKind.RECEIVE_REPAYMENT, TransactionKind.MAKE_REPAYMENT -> {
                val direction = requireNotNull(kind.repaymentDirection)
                val options = repaymentOptions(dao.personMovements(request.other), direction, request.date)
                val parts = options[request.other].orEmpty().allocate(amount, request.date)
                parts to if (direction == Direction.RECEIVABLE) amount else -amount
            }
            TransactionKind.MAHAANA_GAIN, TransactionKind.MAHAANA_LOSS -> {
                require(account.type == "SAVINGS" || account.id == "mahaana") { "Select a savings account for a valuation change." }
                val bucket = "internal:valuation"
                dao.ensureBucket(Bucket(bucket, "VALUATION"))
                mapOf(bucket to amount) to if (kind == TransactionKind.MAHAANA_GAIN) amount else -amount
            }
        }
        val now = System.currentTimeMillis()
        val entry = dao.entry(JournalEntry(date = request.date, kind = kind.name,
            createdAt = now, categoryId = categoryId, note = request.note.trim()))
        val counters = offsets.map { (loanId, part) ->
            Posting(entry, loanId, if (change > 0) -part else part)
        }
        dao.postings(listOf(Posting(entry, account.id, change)) + counters)
        dao.entry(JournalEntry(date = request.date, kind = "SUBMISSION", createdAt = now, note = request.token))
    }

    private suspend fun postOpening(date: String, bucketId: String, amount: Long) {
        if (amount == 0L) return
        val entry = dao.entry(JournalEntry(date = date, kind = "OPENING", createdAt = System.currentTimeMillis()))
        dao.postings(listOf(Posting(entry, bucketId, amount), Posting(entry, OPENING_EQUITY, Math.negateExact(amount))))
    }

    private fun newId(): String = UUID.randomUUID().toString()

    private companion object {
        const val OPENING_EQUITY = "opening-equity"
    }
}
