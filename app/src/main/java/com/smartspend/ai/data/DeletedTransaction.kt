package com.smartspend.ai.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query

/**
 * Remembers a transaction the user deleted, so re-scanning SMS or re-importing a statement
 * doesn't bring it back. Matched by fingerprint, by UPI/bank reference, or by the same
 * amount and type within a minute (another SMS about the same payment).
 */
@Entity(tableName = "deleted_transactions")
data class DeletedTransaction(
    @PrimaryKey val fingerprint: String,
    val refId: String?,
    val amountPaise: Long,
    val type: TransactionType,
    val occurredAt: Long,
    val deletedAt: Long = System.currentTimeMillis(),
)

@Dao
interface DeletedTransactionDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAll(rows: List<DeletedTransaction>)
    @Query("SELECT * FROM deleted_transactions") suspend fun getAll(): List<DeletedTransaction>
    @Query("DELETE FROM deleted_transactions WHERE fingerprint IN (:fingerprints)") suspend fun forget(fingerprints: List<String>)
}

/** Fast lookups over the deleted list, used while importing. */
class DeletedIndex(rows: List<DeletedTransaction>) {
    private val fingerprints = rows.mapTo(HashSet()) { it.fingerprint }
    private val refs = rows.mapNotNullTo(HashSet()) { it.refId?.takeIf { r -> r.isNotBlank() } }
    private val minuteKeys = rows.mapTo(HashSet()) { key(it.amountPaise, it.type, it.occurredAt / 60_000L) }

    fun matches(t: Transaction): Boolean =
        t.fingerprint in fingerprints ||
            (t.refId != null && t.refId in refs) ||
            (-1..1).any { key(t.amountPaise, t.type, t.occurredAt / 60_000L + it) in minuteKeys }

    private fun key(amount: Long, type: TransactionType, minute: Long) = "$amount|$type|$minute"
}

fun Transaction.toDeleted() = DeletedTransaction(fingerprint, refId, amountPaise, type, occurredAt)
