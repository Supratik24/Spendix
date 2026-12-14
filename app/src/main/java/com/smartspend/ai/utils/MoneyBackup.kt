package com.smartspend.ai.utils

import com.smartspend.ai.data.*
import org.json.JSONArray
import org.json.JSONObject

/**
 * Backup of scheduled entries, IOUs, loans, net-worth items and quick-add shortcuts.
 * Restore merges: a row that already exists (same identifying fields) is not added again.
 */
internal object MoneyBackup {
    suspend fun export(dao: MoneyDao): JSONObject = JSONObject()
        .put("scheduled", JSONArray().apply {
            dao.getScheduled().forEach {
                put(JSONObject().put("label", it.label).put("amountPaise", it.amountPaise).put("type", it.type.name)
                    .put("category", it.category.name).putOpt("customCategory", it.customCategory).put("paymentMode", it.paymentMode.name)
                    .put("dayOfMonth", it.dayOfMonth).put("intervalMonths", it.intervalMonths).put("nextDate", it.nextDate).put("active", it.active))
            }
        })
        .put("ious", JSONArray().apply {
            dao.getIous().forEach {
                put(JSONObject().put("person", it.person).put("direction", it.direction.name).put("amountPaise", it.amountPaise)
                    .put("repaidPaise", it.repaidPaise).putOpt("note", it.note).put("createdAt", it.createdAt).putOpt("dueDate", it.dueDate))
            }
        })
        .put("loans", JSONArray().apply {
            dao.getLoans().forEach {
                put(JSONObject().put("name", it.name).put("principalPaise", it.principalPaise).put("annualRateBps", it.annualRateBps)
                    .put("tenureMonths", it.tenureMonths).put("firstEmiDate", it.firstEmiDate).put("emiPaise", it.emiPaise).put("prepaidPaise", it.prepaidPaise))
            }
        })
        .put("assets", JSONArray().apply {
            dao.getAssets().forEach {
                put(JSONObject().put("name", it.name).put("kind", it.kind.name).put("valuePaise", it.valuePaise).put("updatedAt", it.updatedAt))
            }
        })
        .put("templates", JSONArray().apply {
            dao.getTemplates().forEach {
                put(JSONObject().put("label", it.label).put("amountPaise", it.amountPaise).put("type", it.type.name)
                    .put("category", it.category.name).putOpt("customCategory", it.customCategory).put("paymentMode", it.paymentMode.name)
                    .put("useCount", it.useCount))
            }
        })

    suspend fun restore(dao: MoneyDao, root: JSONObject) {
        val scheduled = dao.getScheduled()
        root.optJSONArray("scheduled").objects().forEach { o ->
            val s = ScheduledTxn(
                label = o.getString("label"), amountPaise = o.getLong("amountPaise"), type = enumOr(o, "type", TransactionType.DEBIT),
                category = enumOr(o, "category", Category.OTHER), customCategory = o.str("customCategory"),
                paymentMode = enumOr(o, "paymentMode", PaymentMode.CASH), dayOfMonth = o.getInt("dayOfMonth"),
                intervalMonths = o.optInt("intervalMonths", 1), nextDate = o.getLong("nextDate"), active = o.optBoolean("active", true)
            )
            if (scheduled.none { it.label == s.label && it.amountPaise == s.amountPaise && it.dayOfMonth == s.dayOfMonth }) dao.upsertScheduled(s)
        }
        val ious = dao.getIous()
        root.optJSONArray("ious").objects().forEach { o ->
            val i = Iou(
                person = o.getString("person"), direction = enumOr(o, "direction", IouDirection.LENT), amountPaise = o.getLong("amountPaise"),
                repaidPaise = o.optLong("repaidPaise"), note = o.str("note"), createdAt = o.getLong("createdAt"),
                dueDate = if (o.has("dueDate")) o.getLong("dueDate") else null
            )
            if (ious.none { it.person == i.person && it.createdAt == i.createdAt }) dao.upsertIou(i)
        }
        val loans = dao.getLoans()
        root.optJSONArray("loans").objects().forEach { o ->
            val l = Loan(
                name = o.getString("name"), principalPaise = o.getLong("principalPaise"), annualRateBps = o.getInt("annualRateBps"),
                tenureMonths = o.getInt("tenureMonths"), firstEmiDate = o.getLong("firstEmiDate"), emiPaise = o.getLong("emiPaise"),
                prepaidPaise = o.optLong("prepaidPaise")
            )
            if (loans.none { it.name == l.name && it.firstEmiDate == l.firstEmiDate }) dao.upsertLoan(l)
        }
        val assets = dao.getAssets()
        root.optJSONArray("assets").objects().forEach { o ->
            val a = Asset(name = o.getString("name"), kind = enumOr(o, "kind", AssetKind.OTHER), valuePaise = o.getLong("valuePaise"), updatedAt = o.optLong("updatedAt"))
            if (assets.none { it.name == a.name && it.kind == a.kind }) dao.upsertAsset(a)
        }
        val templates = dao.getTemplates()
        root.optJSONArray("templates").objects().forEach { o ->
            val t = QuickTemplate(
                label = o.getString("label"), amountPaise = o.getLong("amountPaise"), type = enumOr(o, "type", TransactionType.DEBIT),
                category = enumOr(o, "category", Category.OTHER), customCategory = o.str("customCategory"),
                paymentMode = enumOr(o, "paymentMode", PaymentMode.CASH), useCount = o.optInt("useCount")
            )
            if (templates.none { it.label == t.label && it.amountPaise == t.amountPaise }) dao.upsertTemplate(t)
        }
    }

    private fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).map { getJSONObject(it) }
    private fun JSONObject.str(key: String): String? = if (has(key) && !isNull(key)) getString(key) else null
    private inline fun <reified E : Enum<E>> enumOr(o: JSONObject, key: String, default: E): E =
        o.str(key)?.let { v -> enumValues<E>().firstOrNull { it.name == v } } ?: default
}
