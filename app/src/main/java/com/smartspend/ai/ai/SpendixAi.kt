package com.smartspend.ai.ai

import android.content.Context
import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.errors.AnthropicIoException
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.PermissionDeniedException
import com.anthropic.errors.RateLimitException
import com.anthropic.errors.UnauthorizedException
import com.anthropic.models.beta.AnthropicBeta
import com.anthropic.models.beta.messages.BetaOutputConfig
import com.anthropic.models.beta.messages.MessageCreateParams
import com.smartspend.ai.data.Budget
import com.smartspend.ai.data.Transaction
import com.smartspend.ai.data.isIncome
import com.smartspend.ai.data.isSpend
import com.smartspend.ai.domain.BudgetMath
import com.smartspend.ai.domain.RecurringDetector
import com.smartspend.ai.domain.ownSharePaise
import com.smartspend.ai.domain.yearMonth
import com.smartspend.ai.ui.components.formatMoney
import com.smartspend.ai.ui.components.label
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.YearMonth

/**
 * Opt-in AI chat backed by Claude. The user supplies their own API key.
 *
 * Privacy: only an aggregated summary (monthly totals, category totals, budgets, detected
 * subscriptions) is sent — never raw SMS text, account numbers, notes or individual transactions.
 */
object SpendixAi {
    private const val PREFS = "spendix_prefs"
    private const val KEY_API = "claude_api_key"
    private const val MODEL = "claude-opus-5-5"

    fun apiKey(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_API, null)?.takeIf { it.isNotBlank() }

    fun setApiKey(context: Context, key: String?) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply {
            if (key.isNullOrBlank()) remove(KEY_API) else putString(KEY_API, key.trim())
        }.apply()
        cachedClient = null
    }

    fun isEnabled(context: Context) = apiKey(context) != null

    @Volatile private var cachedClient: Pair<String, AnthropicClient>? = null
    private fun client(key: String): AnthropicClient =
        cachedClient?.takeIf { it.first == key }?.second
            ?: AnthropicOkHttpClient.builder().apiKey(key).build().also { cachedClient = key to it }

    /** Builds the anonymous summary that is the only financial data sent to the model. */
    fun buildSummary(txns: List<Transaction>, budgets: List<Budget>, userName: String?): String {
        val now = com.smartspend.ai.domain.BillingCycle.current()
        val sb = StringBuilder()
        sb.appendLine("User's first name: ${userName?.split(" ")?.firstOrNull() ?: "unknown"}")
        sb.appendLine("Currency: Indian Rupees (₹). Today: ${java.time.LocalDate.now()}")
        sb.appendLine()
        sb.appendLine("Monthly totals (last 6 months; transfers between own accounts and ATM withdrawals excluded; own share after splits; credit card spends included in spending):")
        for (i in 5 downTo 0) {
            val m = now.minusMonths(i.toLong())
            val monthTxns = txns.filter { it.yearMonth() == m }
            val spent = monthTxns.filter { it.isSpend }.sumOf { it.ownSharePaise() }
            val earned = monthTxns.filter { it.isIncome }.sumOf { it.ownSharePaise() }
            sb.appendLine("- $m: spent ₹${formatMoney(spent)}, received ₹${formatMoney(earned)}, ${monthTxns.size} transactions")
        }
        sb.appendLine()
        sb.appendLine("Spending by category this month ($now):")
        BudgetMath.spendByCategory(txns, now).entries.sortedByDescending { it.value }.forEach { (cat, v) ->
            sb.appendLine("- ${cat.label()}: ₹${formatMoney(v)}")
        }
        sb.appendLine()
        sb.appendLine("Spending by category last month (${now.minusMonths(1)}):")
        BudgetMath.spendByCategory(txns, now.minusMonths(1)).entries.sortedByDescending { it.value }.forEach { (cat, v) ->
            sb.appendLine("- ${cat.label()}: ₹${formatMoney(v)}")
        }
        if (budgets.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("Budgets this month:")
            BudgetMath.statuses(budgets, txns, now).forEach {
                sb.appendLine("- ${it.category.label()}: spent ₹${formatMoney(it.spentPaise)} of ₹${formatMoney(it.limitPaise)}")
            }
        }
        val recurring = RecurringDetector.detect(txns)
        if (recurring.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("Detected recurring payments:")
            recurring.take(15).forEach {
                sb.appendLine("- ${it.merchant}: ~₹${formatMoney(it.typicalAmountPaise)} ${it.frequencyLabel.lowercase()}, next around ${java.time.Instant.ofEpochMilli(it.nextExpectedAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate()}")
            }
        }
        return sb.toString()
    }

    private fun systemPrompt(summary: String) = """
        You are Spendix AI, a friendly personal-finance assistant inside an Indian expense-tracking app.
        Answer using the user's data summary below. Be concise (under 150 words), concrete and warm; use ₹ and Indian number formatting.
        If the summary does not contain what is needed, say what is missing instead of guessing.
        You give general budgeting guidance only, not personalized investment, tax or legal advice; for those, suggest a qualified advisor.

        <data_summary>
        $summary
        </data_summary>
    """.trimIndent()

    /**
     * Sends the conversation and returns Claude's reply (or a readable error message).
     * [history] is a list of (question, answer) pairs from earlier in this chat.
     */
    suspend fun ask(context: Context, question: String, history: List<Pair<String, String>>, summary: String): String =
        withContext(Dispatchers.IO) {
            val key = apiKey(context) ?: return@withContext "Add your Claude API key in Account → AI assistant to use AI answers."
            val builder = MessageCreateParams.builder()
                .model(MODEL)
                .maxTokens(4000L)
                .system(systemPrompt(summary))
                .outputConfig(BetaOutputConfig.builder().effort(BetaOutputConfig.Effort.LOW).build())
                // Server-side fallback if the request is declined by a safety classifier
                .addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01)
                .fallbacksDefault()
            history.takeLast(6).forEach { (q, a) ->
                builder.addUserMessage(q)
                builder.addAssistantMessage(a)
            }
            builder.addUserMessage(question)

            try {
                val response = client(key).beta().messages().create(builder.build())
                if (response.stopReason().map { it.toString() }.orElse("") == "refusal") {
                    return@withContext "Sorry, I can't help with that one. Try asking about your spending, budgets or savings."
                }
                response.content().mapNotNull { block -> block.text().map { it.text() }.orElse(null) }
                    .joinToString("\n").trim()
                    .ifBlank { "I couldn't come up with an answer. Please try rephrasing." }
            } catch (e: UnauthorizedException) {
                "Your Claude API key was rejected. Check it in Account → AI assistant."
            } catch (e: PermissionDeniedException) {
                "This API key isn't allowed to use the model. Check your Claude Console settings."
            } catch (e: RateLimitException) {
                "Too many requests right now. Please wait a moment and try again."
            } catch (e: AnthropicServiceException) {
                "The AI service returned an error (${e.statusCode()}). Please try again later."
            } catch (e: AnthropicIoException) {
                "Couldn't reach the AI service. Check your internet connection."
            }
        }
}
