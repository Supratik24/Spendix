package com.smartspend.ai.utils

import android.content.Context
import android.net.Uri
import android.util.Base64
import androidx.room.withTransaction
import com.smartspend.ai.data.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Full backup to a single JSON file the user picks (local storage, Google Drive, etc. via the
 * system file picker). Restore merges: transactions already present (same fingerprint) are skipped.
 */
object BackupManager {
    private const val FORMAT = "spendix-backup"
    private const val VERSION = 1
    private val prefKeysToBackup = listOf("custom_spend_categories", "custom_credit_categories", "custom_tags", "user_name", "account_nicknames")

    data class RestoreResult(val transactionsAdded: Int, val transactionsSkipped: Int, val budgets: Int, val goals: Int)

    suspend fun export(context: Context, target: Uri): Int {
        val db = SmartSpendDatabase.get(context)
        val txns = db.transactions().getAll()
        val planning = db.planning()
        val prefs = context.getSharedPreferences("spendix_prefs", Context.MODE_PRIVATE)

        val root = JSONObject()
            .put("format", FORMAT)
            .put("version", VERSION)
            .put("exportedAt", System.currentTimeMillis())
            .put("transactions", JSONArray().apply { txns.forEach { put(it.toJson(context)) } })
            .put("budgets", JSONArray().apply { planning.getBudgets().forEach { put(JSONObject().put("category", it.category.name).put("limitPaise", it.limitPaise)) } })
            .put("goals", JSONArray().apply {
                planning.getGoals().forEach {
                    put(JSONObject().put("name", it.name).put("targetPaise", it.targetPaise).put("savedPaise", it.savedPaise)
                        .putOpt("deadline", it.deadline).put("createdAt", it.createdAt))
                }
            })
            .put("merchantRules", JSONArray().apply {
                planning.getRules().forEach { put(JSONObject().put("merchantKey", it.merchantKey).put("category", it.category.name).putOpt("customCategory", it.customCategory).putOpt("type", it.type?.name)) }
            })
            .put("cardBills", JSONArray().apply {
                planning.getCardBills().forEach {
                    put(JSONObject().put("cardLabel", it.cardLabel).put("amountDuePaise", it.amountDuePaise).putOpt("minDuePaise", it.minDuePaise)
                        .put("dueDate", it.dueDate).put("receivedAt", it.receivedAt).put("fingerprint", it.fingerprint).put("isPaid", it.isPaid))
                }
            })
            .put("money", MoneyBackup.export(db.money()))
            .put("prefs", JSONObject().apply {
                prefKeysToBackup.forEach { k -> prefs.getString(k, null)?.let { put(k, it) } }
                put(com.smartspend.ai.domain.BillingCycle.PREF_KEY, prefs.getInt(com.smartspend.ai.domain.BillingCycle.PREF_KEY, 1))
                if (prefs.contains("cash_adjust_paise")) put("cash_adjust_paise", prefs.getLong("cash_adjust_paise", 0L))
                if (prefs.contains(com.smartspend.ai.work.BudgetPrefs.BASE)) put(com.smartspend.ai.work.BudgetPrefs.BASE, prefs.getLong(com.smartspend.ai.work.BudgetPrefs.BASE, 0L))
                put(com.smartspend.ai.work.BudgetPrefs.ROLLOVER, prefs.getBoolean(com.smartspend.ai.work.BudgetPrefs.ROLLOVER, false))
                put(com.smartspend.ai.domain.ExpensePolicy.PREF_INCLUDE_CREDIT_CARD, prefs.getBoolean(com.smartspend.ai.domain.ExpensePolicy.PREF_INCLUDE_CREDIT_CARD, false))
            })

        context.contentResolver.openOutputStream(target, "wt")?.use { it.write(root.toString().toByteArray()) }
            ?: error("Could not open the backup file")
        return txns.size
    }

    suspend fun restore(context: Context, source: Uri): RestoreResult {
        val text = context.contentResolver.openInputStream(source)?.use { it.readBytes().toString(Charsets.UTF_8) }
            ?: error("Could not read the backup file")
        val root = JSONObject(text)
        require(root.optString("format") == FORMAT) { "This is not a Spendix backup file" }

        val db = SmartSpendDatabase.get(context)
        val dao = db.transactions()
        val planning = db.planning()
        var added = 0
        var skipped = 0
        var budgets = 0
        var goals = 0

        db.withTransaction {
            val arr = root.optJSONArray("transactions") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val txn = o.toTransaction()
                val newId = dao.insert(txn)
                if (newId == -1L) { skipped++; continue }
                added++
                o.optStringOrNull("receiptData")?.let { b64 ->
                    val name = "receipt_${newId}_${System.currentTimeMillis()}.jpg"
                    File(ReceiptStore.dir(context), name).writeBytes(Base64.decode(b64, Base64.NO_WRAP))
                    dao.updateReceipt(newId, name)
                }
            }
            root.optJSONArray("budgets")?.forEachObject { o ->
                runCatching { Category.valueOf(o.getString("category")) }.getOrNull()?.let {
                    planning.upsertBudget(Budget(it, o.getLong("limitPaise"))); budgets++
                }
            }
            val existingGoals = planning.getGoals().map { it.name to it.createdAt }.toSet()
            root.optJSONArray("goals")?.forEachObject { o ->
                val g = Goal(
                    name = o.getString("name"), targetPaise = o.getLong("targetPaise"), savedPaise = o.optLong("savedPaise"),
                    deadline = if (o.has("deadline")) o.getLong("deadline") else null, createdAt = o.optLong("createdAt", System.currentTimeMillis())
                )
                if ((g.name to g.createdAt) !in existingGoals) { planning.upsertGoal(g); goals++ }
            }
            root.optJSONArray("merchantRules")?.forEachObject { o ->
                runCatching { Category.valueOf(o.getString("category")) }.getOrNull()?.let {
                    val ruleType = o.optStringOrNull("type")?.let { t -> runCatching { TransactionType.valueOf(t) }.getOrNull() }
                    planning.upsertRule(MerchantRule(o.getString("merchantKey"), it, o.optStringOrNull("customCategory"), ruleType))
                }
            }
            root.optJSONArray("cardBills")?.forEachObject { o ->
                planning.insertCardBill(
                    CardBill(
                        cardLabel = o.getString("cardLabel"), amountDuePaise = o.getLong("amountDuePaise"),
                        minDuePaise = if (o.has("minDuePaise")) o.getLong("minDuePaise") else null,
                        dueDate = o.getLong("dueDate"), receivedAt = o.getLong("receivedAt"),
                        fingerprint = o.getString("fingerprint"), isPaid = o.optBoolean("isPaid")
                    )
                )
            }
        }
        root.optJSONObject("prefs")?.let { p ->
            val edit = context.getSharedPreferences("spendix_prefs", Context.MODE_PRIVATE).edit()
            prefKeysToBackup.forEach { k -> p.optStringOrNull(k)?.let { edit.putString(k, it) } }
            if (p.has(com.smartspend.ai.domain.BillingCycle.PREF_KEY)) edit.putInt(com.smartspend.ai.domain.BillingCycle.PREF_KEY, p.getInt(com.smartspend.ai.domain.BillingCycle.PREF_KEY))
            if (p.has("cash_adjust_paise")) edit.putLong("cash_adjust_paise", p.getLong("cash_adjust_paise"))
            if (p.has(com.smartspend.ai.work.BudgetPrefs.BASE)) edit.putLong(com.smartspend.ai.work.BudgetPrefs.BASE, p.getLong(com.smartspend.ai.work.BudgetPrefs.BASE))
            if (p.has(com.smartspend.ai.work.BudgetPrefs.ROLLOVER)) edit.putBoolean(com.smartspend.ai.work.BudgetPrefs.ROLLOVER, p.getBoolean(com.smartspend.ai.work.BudgetPrefs.ROLLOVER))
            if (p.has(com.smartspend.ai.domain.ExpensePolicy.PREF_INCLUDE_CREDIT_CARD)) edit.putBoolean(com.smartspend.ai.domain.ExpensePolicy.PREF_INCLUDE_CREDIT_CARD, p.getBoolean(com.smartspend.ai.domain.ExpensePolicy.PREF_INCLUDE_CREDIT_CARD))
            edit.apply()
        }
        root.optJSONObject("money")?.let { MoneyBackup.restore(db.money(), it) }
        com.smartspend.ai.domain.ExpensePolicy.load(context)
        com.smartspend.ai.data.TransactionRepository.from(context).reclassify()
        com.smartspend.ai.domain.BillingCycle.load(context)
        return RestoreResult(added, skipped, budgets, goals)
    }

    private fun Transaction.toJson(context: Context) = JSONObject()
        .put("amountPaise", amountPaise)
        .put("type", type.name)
        .put("category", category.name)
        .putOpt("customCategory", customCategory)
        .putOpt("merchant", merchant)
        .put("occurredAt", occurredAt)
        .put("source", source.name)
        .putOpt("sender", sender)
        .put("fingerprint", fingerprint)
        .put("isCreditCard", isCreditCard)
        .putOpt("refId", refId)
        .putOpt("rawBody", rawBody)
        .putOpt("notes", notes)
        .putOpt("tags", tags)
        .putOpt("splitInfo", splitInfo)
        .putOpt("originalCurrency", originalCurrency)
        .putOpt("originalAmountMinor", originalAmountMinor)
        .put("isTransfer", isTransfer)
        .put("transferManual", transferManual)
        .putOpt("paymentMode", paymentMode?.name)
        .putOpt("accountSuffix", accountSuffix)
        .putOpt("receiptData", ReceiptStore.file(context, receiptPath)?.readBytes()?.let { Base64.encodeToString(it, Base64.NO_WRAP) })

    private fun JSONObject.toTransaction() = Transaction(
        amountPaise = getLong("amountPaise"),
        type = TransactionType.valueOf(getString("type")),
        category = runCatching { Category.valueOf(getString("category")) }.getOrDefault(Category.OTHER),
        customCategory = optStringOrNull("customCategory"),
        merchant = optStringOrNull("merchant"),
        occurredAt = getLong("occurredAt"),
        source = runCatching { TransactionSource.valueOf(getString("source")) }.getOrDefault(TransactionSource.MANUAL),
        sender = optStringOrNull("sender"),
        fingerprint = getString("fingerprint"),
        isCreditCard = optBoolean("isCreditCard"),
        refId = optStringOrNull("refId"),
        rawBody = optStringOrNull("rawBody"),
        notes = optStringOrNull("notes"),
        tags = optStringOrNull("tags"),
        splitInfo = optStringOrNull("splitInfo"),
        originalCurrency = optStringOrNull("originalCurrency"),
        originalAmountMinor = if (has("originalAmountMinor")) getLong("originalAmountMinor") else null,
        isTransfer = optBoolean("isTransfer"),
        transferManual = optBoolean("transferManual"),
        paymentMode = optStringOrNull("paymentMode")?.let { runCatching { com.smartspend.ai.data.PaymentMode.valueOf(it) }.getOrNull() },
        accountSuffix = optStringOrNull("accountSuffix")
    )

    private fun JSONObject.optStringOrNull(key: String): String? = if (has(key) && !isNull(key)) getString(key) else null
    private inline fun JSONArray.forEachObject(block: (JSONObject) -> Unit) {
        for (i in 0 until length()) block(getJSONObject(i))
    }
}
