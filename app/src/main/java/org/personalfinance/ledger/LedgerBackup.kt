package org.personalfinance.ledger

import android.content.ContentValues
import android.database.Cursor
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import java.io.InputStream
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import org.json.JSONArray
import org.json.JSONObject

private val tables = listOf("Bucket", "Account", "Category", "Person", "Loan", "JournalEntry", "Posting", "LedgerSettings")
private val signature = "PFBACKUP1".toByteArray(Charsets.US_ASCII)
private const val LIMIT = 32 * 1024 * 1024

internal class BackupSnapshot internal constructor(internal val rows: JSONObject) {
    val accounts get() = rows.getJSONArray("Account").length()
    val loans get() = rows.getJSONArray("Loan").length()
    val entries get() = rows.getJSONArray("JournalEntry").let { entries ->
        (0 until entries.length()).count { entries.getJSONObject(it).getString("kind") != "SUBMISSION" }
    }
}

internal object LedgerBackup {
    suspend fun snapshot(database: LedgerDatabase): BackupSnapshot = database.withTransaction {
        val db = database.openHelper.writableDatabase
        val data = JSONObject()
        for (table in tables) {
            val rows = JSONArray()
            db.query("SELECT * FROM \"$table\"").use { cursor ->
                while (cursor.moveToNext()) {
                    val row = JSONObject()
                    for (column in cursor.columnNames.indices) {
                        val value = when (cursor.getType(column)) {
                            Cursor.FIELD_TYPE_INTEGER -> cursor.getLong(column)
                            Cursor.FIELD_TYPE_STRING -> cursor.getString(column)
                            Cursor.FIELD_TYPE_NULL -> JSONObject.NULL
                            else -> error("Unsupported ledger field")
                        }
                        row.put(cursor.getColumnName(column), value)
                    }
                    rows.put(row)
                }
            }
            data.put(table, rows)
        }
        BackupSnapshot(data)
    }

    fun encrypt(snapshot: BackupSnapshot, password: String): ByteArray {
        require(password.length >= 8) { "Use a password with at least eight characters." }
        val random = SecureRandom()
        val salt = ByteArray(16).also(random::nextBytes)
        val nonce = ByteArray(12).also(random::nextBytes)
        val header = signature + salt + nonce
        val plain = snapshot.rows.toString().toByteArray(Charsets.UTF_8)
        require(plain.size <= LIMIT - header.size - 16) { "This ledger exceeds the backup size limit." }
        return header + cipher(Cipher.ENCRYPT_MODE, password, salt, nonce, header).doFinal(plain)
    }

    fun read(input: InputStream, password: String): BackupSnapshot {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            require(output.size() + count <= LIMIT) { "Backup exceeds the size limit." }
            output.write(buffer, 0, count)
        }
        val bytes = output.toByteArray()
        val headerSize = signature.size + 28
        require(bytes.size in (headerSize + 16)..LIMIT && bytes.copyOfRange(0, signature.size).contentEquals(signature)) {
            "Unsupported or invalid backup."
        }
        val header = bytes.copyOfRange(0, headerSize)
        val salt = header.copyOfRange(signature.size, signature.size + 16)
        val nonce = header.copyOfRange(signature.size + 16, headerSize)
        val plain = cipher(Cipher.DECRYPT_MODE, password, salt, nonce, header)
            .doFinal(bytes, headerSize, bytes.size - headerSize)
        return BackupSnapshot(JSONObject(plain.toString(Charsets.UTF_8))).also {
            require(it.rows.keys().asSequence().toSet() == tables.toSet())
            tables.forEach(it.rows::getJSONArray)
        }
    }

    private fun cipher(mode: Int, password: String, salt: ByteArray, nonce: ByteArray, header: ByteArray): Cipher {
        val spec = PBEKeySpec(password.toCharArray(), salt, 600_000, 256)
        val key = try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally { spec.clearPassword() }
        return try {
            Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
                updateAAD(header)
            }
        } finally { key.fill(0) }
    }

    suspend fun restore(database: LedgerDatabase, snapshot: BackupSnapshot) = database.withTransaction {
        val db = database.openHelper.writableDatabase
        for (table in tables.asReversed()) db.execSQL("DELETE FROM \"$table\"")
        for (table in tables) {
            val columns = db.query("SELECT * FROM \"$table\" LIMIT 0").use { it.columnNames.toSet() }
            val rows = snapshot.rows.getJSONArray(table)
            for (index in 0 until rows.length()) {
                val row = rows.getJSONObject(index)
                require(row.keys().asSequence().toSet() == columns) { "Backup schema mismatch." }
                val values = ContentValues()
                for (column in columns) {
                    when (val value = row.get(column)) {
                        JSONObject.NULL -> values.putNull(column)
                        is String -> values.put(column, value)
                        is Int -> values.put(column, value)
                        is Long -> values.put(column, value)
                        else -> error("Invalid backup field.")
                    }
                }
                check(db.insert(table, android.database.sqlite.SQLiteDatabase.CONFLICT_ABORT, values) >= 0L)
            }
        }
        validate(db)
    }

    private fun validateDate(value: String) {
        val date = java.time.LocalDate.parse(value)
        require(date.year in 1..9999 && date.toString() == value) { "Backup contains an invalid date." }
    }

    private fun validate(db: SupportSQLiteDatabase) {
        fun reject(sql: String) {
            db.query(sql).use { require(!it.moveToFirst()) { "Backup ledger failed validation." } }
        }
        reject("PRAGMA foreign_key_check")
        db.query("SELECT date FROM LedgerSettings").use {
            require(it.moveToFirst()) { "Backup has no opening date." }
            validateDate(it.getString(0))
        }
        val kinds = TransactionKind.entries.map { it.name }.toSet() + setOf("OPENING", "SUBMISSION")
        db.query("SELECT date, kind FROM JournalEntry").use {
            while (it.moveToNext()) {
                validateDate(it.getString(0))
                require(it.getString(1) in kinds) { "Backup contains an unknown transaction type." }
            }
        }
        reject("SELECT entryId FROM Posting WHERE typeof(amount) != 'integer'")
        reject("SELECT id FROM Account WHERE id NOT IN (SELECT id FROM Bucket WHERE kind='ACCOUNT')")
        reject("""
            SELECT l.id FROM Loan l JOIN Bucket b ON l.id=b.id
            WHERE l.direction!=b.kind OR b.kind NOT IN ('RECEIVABLE','PAYABLE')
        """)
        reject("""
            SELECT e.id FROM JournalEntry e LEFT JOIN Posting p ON p.entryId=e.id
            GROUP BY e.id HAVING (e.kind='SUBMISSION' AND COUNT(p.entryId)!=0) OR
            (e.kind!='SUBMISSION' AND (COUNT(p.entryId)<2 OR
             (COUNT(p.entryId)>2 AND e.kind NOT IN ('RECEIVE_REPAYMENT','MAKE_REPAYMENT')) OR
             SUM(p.amount)!=0 OR MIN(ABS(p.amount))=0))
        """)
        // A repayment can settle several loans, but only for one person and direction.
        reject("""
            SELECT e.id FROM JournalEntry e JOIN Posting p ON p.entryId=e.id
            LEFT JOIN Account a ON a.id=p.bucketId LEFT JOIN Loan l ON l.id=p.bucketId
            WHERE e.kind IN ('RECEIVE_REPAYMENT','MAKE_REPAYMENT')
            GROUP BY e.id HAVING COUNT(a.id)!=1 OR COUNT(l.id)!=COUNT(*)-1 OR
                COUNT(DISTINCT l.personId)!=1 OR
                SUM(CASE WHEN e.kind='RECEIVE_REPAYMENT' AND
                    ((a.id IS NOT NULL AND p.amount>0) OR (l.direction='RECEIVABLE' AND p.amount<0)) THEN 0
                    WHEN e.kind='MAKE_REPAYMENT' AND
                    ((a.id IS NOT NULL AND p.amount<0) OR (l.direction='PAYABLE' AND p.amount>0)) THEN 0
                    ELSE 1 END)>0
        """)
        reject("""
            SELECT id FROM LedgerSettings WHERE id!='ledger' OR currency!='PKR' OR fiscalMonth NOT BETWEEN 1 AND 12
        """)
        reject("""
            SELECT id FROM JournalEntry WHERE NOT EXISTS (SELECT 1 FROM LedgerSettings WHERE id='ledger' AND JournalEntry.date >= LedgerSettings.date)
        """)
        db.query("""
            SELECT p.bucketId, b.kind, p.amount
            FROM Posting p JOIN Bucket b ON b.id=p.bucketId JOIN JournalEntry e ON e.id=p.entryId
            WHERE b.kind IN ('RECEIVABLE','PAYABLE') ORDER BY p.bucketId,e.date,e.id
        """).use { cursor ->
            var last = ""
            var balance = java.math.BigInteger.ZERO
            while (cursor.moveToNext()) {
                val id = cursor.getString(0)
                if (id != last) {
                    last = id
                    balance = java.math.BigInteger.ZERO
                }
                balance += cursor.getLong(2).toBigInteger()
                val direction = if (cursor.getString(1) == "RECEIVABLE") 1 else -1
                require(balance.signum() * direction >= 0) { "Backup contains an overpaid loan." }
            }
        }
    }
}
