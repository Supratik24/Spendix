package com.smartspend.ai.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.Instant

@Entity(tableName = "transactions", indices = [Index(value = ["fingerprint"], unique = true)])
data class Transaction(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val amountPaise: Long,
    val type: TransactionType,
    val category: Category,
    val customCategory: String? = null,
    val merchant: String?,
    val occurredAt: Long = java.time.Instant.now().toEpochMilli(),
    val source: TransactionSource = TransactionSource.SMS,
    val sender: String?,
    val fingerprint: String,
    val isCreditCard: Boolean = false,
    val refId: String? = null,
    val rawBody: String? = null,
    val notes: String? = null,
    val tags: String? = null,       // comma-separated tags e.g. "Rent,Office"
    val splitInfo: String? = null,  // "name1:amount1[:S],name2:amount2" (":S" = settled)
    val receiptPath: String? = null, // file name inside filesDir/receipts
    val originalCurrency: String? = null, // e.g. "USD" when entered in a foreign currency
    val originalAmountMinor: Long? = null // amount in that currency's minor units (cents)
)

enum class TransactionType { DEBIT, CREDIT }
enum class TransactionSource { SMS, MANUAL }
enum class Category { FOOD, GROCERIES, TRAVEL, SHOPPING, BILLS, TRANSFER, HEALTH, ENTERTAINMENT, INVESTMENT, CASH, INCOME, REFUND, OTHER }

data class SplitEntry(val name: String, val amountPaise: Long, val settled: Boolean = false)

fun parseSplitInfo(raw: String?): List<SplitEntry> {
    if (raw.isNullOrBlank()) return emptyList()
    return raw.split(",").mapNotNull {
        val parts = it.split(":")
        if (parts.size == 2 || parts.size == 3) SplitEntry(
            parts[0].trim(),
            parts[1].trim().toLongOrNull() ?: 0L,
            settled = parts.getOrNull(2)?.trim() == "S"
        )
        else null
    }
}

fun encodeSplitInfo(entries: List<SplitEntry>): String? =
    entries.joinToString(",") { e -> "${e.name}:${e.amountPaise}" + if (e.settled) ":S" else "" }.ifBlank { null }
