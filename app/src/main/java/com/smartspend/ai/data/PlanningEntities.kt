package com.smartspend.ai.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** Monthly spending limit for one category. */
@Entity(tableName = "budgets")
data class Budget(
    @PrimaryKey val category: Category,
    val limitPaise: Long
)

/** A savings goal, e.g. "Goa trip ₹30,000 by March". */
@Entity(tableName = "goals")
data class Goal(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val targetPaise: Long,
    val savedPaise: Long = 0,
    val deadline: Long? = null,
    val createdAt: Long = System.currentTimeMillis()
)

/** Learned "this merchant is always this category" rule. merchantKey is lowercase/trimmed. */
@Entity(tableName = "merchant_rules")
data class MerchantRule(
    @PrimaryKey val merchantKey: String,
    val category: Category,
    val customCategory: String? = null,
    val type: TransactionType? = null
)

/** A credit card statement parsed from SMS: amount due and due date. */
@Entity(tableName = "card_bills", indices = [Index(value = ["fingerprint"], unique = true)])
data class CardBill(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val cardLabel: String,
    val amountDuePaise: Long,
    val minDuePaise: Long? = null,
    val dueDate: Long,
    val receivedAt: Long,
    val fingerprint: String,
    val isPaid: Boolean = false
)

fun merchantKey(merchant: String?): String? =
    merchant?.trim()?.lowercase()?.replace(Regex("\\s+"), " ")?.takeIf { it.isNotBlank() }

private val vpaHandleExtractRegex = Regex("(?:to|from|by|towards|at|vpa)?\\s*([A-Za-z0-9._\\-]{3,}@[A-Za-z]{2,})", RegexOption.IGNORE_CASE)

fun extractVpaHandle(rawBody: String?): String? {
    if (rawBody.isNullOrBlank()) return null
    return vpaHandleExtractRegex.find(rawBody)?.groupValues?.getOrNull(1)?.lowercase()?.trim()
}

/** Rule key prefers explicit shop name, falling back to unique QR/UPI VPA handle when unnamed. */
fun ruleKeyFor(merchant: String?, rawBody: String?): String? {
    val isGenericQr = merchant.equals(com.smartspend.ai.sms.Categorizer.QR_MERCHANT, ignoreCase = true)
    if (!isGenericQr) merchantKey(merchant)?.let { return it }
    return extractVpaHandle(rawBody)?.let { "vpa:$it" }
}

@Dao
interface PlanningDao {
    // Budgets
    @Query("SELECT * FROM budgets") fun observeBudgets(): Flow<List<Budget>>
    @Query("SELECT * FROM budgets") suspend fun getBudgets(): List<Budget>
    @Upsert suspend fun upsertBudget(budget: Budget)
    @Query("DELETE FROM budgets WHERE category = :category") suspend fun deleteBudget(category: Category)

    // Goals
    @Query("SELECT * FROM goals ORDER BY createdAt DESC") fun observeGoals(): Flow<List<Goal>>
    @Query("SELECT * FROM goals") suspend fun getGoals(): List<Goal>
    @Upsert suspend fun upsertGoal(goal: Goal)
    @Query("DELETE FROM goals WHERE id = :id") suspend fun deleteGoal(id: Long)

    // Merchant rules
    @Query("SELECT * FROM merchant_rules") suspend fun getRules(): List<MerchantRule>
    @Query("SELECT * FROM merchant_rules WHERE merchantKey = :key") suspend fun getRule(key: String): MerchantRule?
    @Upsert suspend fun upsertRule(rule: MerchantRule)
    @Query("UPDATE merchant_rules SET customCategory = :newName WHERE customCategory = :oldName") suspend fun renameCustomCategory(oldName: String, newName: String)
    @Query("UPDATE merchant_rules SET customCategory = NULL WHERE customCategory = :name") suspend fun clearCustomCategory(name: String)

    // Card bills
    @Query("SELECT * FROM card_bills ORDER BY dueDate DESC") fun observeCardBills(): Flow<List<CardBill>>
    @Query("SELECT * FROM card_bills") suspend fun getCardBills(): List<CardBill>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertCardBill(bill: CardBill): Long
    @Query("UPDATE card_bills SET isPaid = :paid WHERE id = :id") suspend fun setCardBillPaid(id: Long, paid: Boolean)
    @Query("DELETE FROM card_bills WHERE id = :id") suspend fun deleteCardBill(id: Long)
}
