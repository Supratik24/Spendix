package com.smartspend.ai.domain

import android.content.Context

/**
 * Controls whether credit card purchases/credits count toward Expenses, Income, Balance, and Budgets.
 * Defaults to false so only bank-account debits and credits count toward Expenses, while credit card
 * transactions still appear in the transaction list with full merchant/category tracking.
 */
object ExpensePolicy {
    const val PREF_INCLUDE_CREDIT_CARD = "include_credit_card_in_expenses"

    @Volatile
    var includeCreditCard: Boolean = false
        private set

    fun load(context: Context) {
        includeCreditCard = context.getSharedPreferences("spendix_prefs", Context.MODE_PRIVATE)
            .getBoolean(PREF_INCLUDE_CREDIT_CARD, false)
    }

    fun save(context: Context, include: Boolean) {
        includeCreditCard = include
        context.getSharedPreferences("spendix_prefs", Context.MODE_PRIVATE)
            .edit()
            .putBoolean(PREF_INCLUDE_CREDIT_CARD, include)
            .apply()
    }

    internal fun setForTest(include: Boolean) {
        includeCreditCard = include
    }
}
