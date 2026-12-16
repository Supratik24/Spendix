package com.smartspend.ai.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * A manual transaction that adds itself every month (rent paid in cash, maid salary, pocket money).
 * [nextDate] is the epoch day of the next entry to add.
 */
@Entity(tableName = "scheduled_txns")
data class ScheduledTxn(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String,
    val amountPaise: Long,
    val type: TransactionType = TransactionType.DEBIT,
    val category: Category,
    val customCategory: String? = null,
    val paymentMode: PaymentMode = PaymentMode.CASH,
    val dayOfMonth: Int,          // 1..28
    val intervalMonths: Int = 1,  // 1 = monthly, 3 = quarterly, 12 = yearly
    val nextDate: Long,           // epoch day
    val active: Boolean = true
)

enum class IouDirection { LENT, BORROWED }

/** Money lent to or borrowed from someone, outside of bill splits. */
@Entity(tableName = "ious")
data class Iou(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val person: String,
    val direction: IouDirection,
    val amountPaise: Long,
    val repaidPaise: Long = 0,
    val note: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val dueDate: Long? = null
) {
    val outstandingPaise: Long get() = (amountPaise - repaidPaise).coerceAtLeast(0)
    val isSettled: Boolean get() = outstandingPaise == 0L
}

/** A loan with EMIs (home, car, personal, education, no-cost EMI on a card). */
@Entity(tableName = "loans")
data class Loan(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val principalPaise: Long,
    val annualRateBps: Int,       // 10.5% = 1050
    val tenureMonths: Int,
    val firstEmiDate: Long,       // epoch day of the first EMI
    val emiPaise: Long,           // as given by the lender (may differ slightly from the formula)
    val prepaidPaise: Long = 0    // extra principal paid
)

enum class AssetKind(private val english: String, val isLiability: Boolean = false) {
    BANK("Bank account"), INVESTMENT("Investments"), GOLD("Gold"), PROPERTY("Property"),
    VEHICLE("Vehicle"), OTHER("Other asset"), OTHER_DEBT("Other debt", isLiability = true);
    val label: String get() = com.smartspend.ai.i18n.tr(english)
}

/** Something you own (or owe) that the app can't see from SMS, with a value you keep up to date. */
@Entity(tableName = "assets")
data class Asset(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val kind: AssetKind,
    val valuePaise: Long,
    val updatedAt: Long = System.currentTimeMillis()
)

/** One-tap entry such as "Chai ₹20" or "Metro ₹40". */
@Entity(tableName = "quick_templates")
data class QuickTemplate(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String,
    val amountPaise: Long,
    val type: TransactionType = TransactionType.DEBIT,
    val category: Category,
    val customCategory: String? = null,
    val paymentMode: PaymentMode = PaymentMode.CASH,
    val useCount: Int = 0
)

@Dao
interface MoneyDao {
    @Query("SELECT * FROM scheduled_txns ORDER BY nextDate") fun observeScheduled(): Flow<List<ScheduledTxn>>
    @Query("SELECT * FROM scheduled_txns") suspend fun getScheduled(): List<ScheduledTxn>
    @Upsert suspend fun upsertScheduled(s: ScheduledTxn): Long
    @Query("DELETE FROM scheduled_txns WHERE id = :id") suspend fun deleteScheduled(id: Long)

    @Query("SELECT * FROM ious ORDER BY createdAt DESC") fun observeIous(): Flow<List<Iou>>
    @Query("SELECT * FROM ious") suspend fun getIous(): List<Iou>
    @Upsert suspend fun upsertIou(i: Iou): Long
    @Query("DELETE FROM ious WHERE id = :id") suspend fun deleteIou(id: Long)

    @Query("SELECT * FROM loans ORDER BY firstEmiDate") fun observeLoans(): Flow<List<Loan>>
    @Query("SELECT * FROM loans") suspend fun getLoans(): List<Loan>
    @Upsert suspend fun upsertLoan(l: Loan): Long
    @Query("DELETE FROM loans WHERE id = :id") suspend fun deleteLoan(id: Long)

    @Query("SELECT * FROM assets ORDER BY valuePaise DESC") fun observeAssets(): Flow<List<Asset>>
    @Query("SELECT * FROM assets") suspend fun getAssets(): List<Asset>
    @Upsert suspend fun upsertAsset(a: Asset): Long
    @Query("DELETE FROM assets WHERE id = :id") suspend fun deleteAsset(id: Long)

    @Query("SELECT * FROM quick_templates ORDER BY useCount DESC, id") fun observeTemplates(): Flow<List<QuickTemplate>>
    @Query("SELECT * FROM quick_templates ORDER BY useCount DESC, id") suspend fun getTemplates(): List<QuickTemplate>
    @Query("SELECT * FROM quick_templates WHERE id = :id") suspend fun getTemplate(id: Long): QuickTemplate?
    @Upsert suspend fun upsertTemplate(t: QuickTemplate): Long
    @Query("UPDATE quick_templates SET useCount = useCount + 1 WHERE id = :id") suspend fun bumpTemplate(id: Long)
    @Query("DELETE FROM quick_templates WHERE id = :id") suspend fun deleteTemplate(id: Long)
    @Query("UPDATE scheduled_txns SET customCategory = :newName WHERE customCategory = :oldName") suspend fun renameScheduledCustomCategory(oldName: String, newName: String)
    @Query("UPDATE scheduled_txns SET customCategory = NULL WHERE customCategory = :name") suspend fun clearScheduledCustomCategory(name: String)
    @Query("UPDATE quick_templates SET customCategory = :newName WHERE customCategory = :oldName") suspend fun renameTemplateCustomCategory(oldName: String, newName: String)
    @Query("UPDATE quick_templates SET customCategory = NULL WHERE customCategory = :name") suspend fun clearTemplateCustomCategory(name: String)
}
