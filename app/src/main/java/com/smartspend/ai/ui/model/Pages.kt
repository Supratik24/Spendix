package com.smartspend.ai.ui.model

import android.content.Context
import com.smartspend.ai.domain.Challenge
import com.smartspend.ai.domain.ChallengeType
import java.time.LocalDate

/** Full-screen pages opened on top of the tabs. */
sealed interface Page {
    data object Subscriptions : Page
    data object YearReview : Page
    data object Tax : Page
    data object Challenges : Page
    data class Merchant(val name: String) : Page
}

/** One open page, and the transaction to go back to when it closes (if it was opened from one). */
data class PageEntry(val page: Page, val returnTo: com.smartspend.ai.data.Transaction? = null)

/** A finished challenge kept as a badge. */
data class Badge(val type: ChallengeType, val end: LocalDate, val won: Boolean)

/** Saves challenges and earned badges in the app's preferences. */
object ChallengeStore {
    private const val ACTIVE = "challenges_active"
    private const val DONE = "challenges_done"
    private fun p(c: Context) = c.getSharedPreferences("spendix_prefs", Context.MODE_PRIVATE)

    fun active(c: Context): List<Challenge> = p(c).getString(ACTIVE, "").orEmpty().split(";").mapNotNull { s ->
        val f = s.split("|")
        if (f.size < 3) return@mapNotNull null
        runCatching { Challenge(ChallengeType.valueOf(f[0]), LocalDate.parse(f[1]), f[2].toInt(), f.getOrNull(3)?.toLongOrNull()) }.getOrNull()
    }

    fun badges(c: Context): List<Badge> = p(c).getString(DONE, "").orEmpty().split(";").mapNotNull { s ->
        val f = s.split("|")
        if (f.size < 3) return@mapNotNull null
        runCatching { Badge(ChallengeType.valueOf(f[0]), LocalDate.parse(f[1]), f[2] == "1") }.getOrNull()
    }

    fun saveActive(c: Context, list: List<Challenge>) =
        p(c).edit().putString(ACTIVE, list.joinToString(";") { "${it.type}|${it.start}|${it.days}|${it.limitPaise ?: ""}" }).apply()

    fun addBadge(c: Context, b: Badge) {
        val all = (badges(c) + b).takeLast(50)
        p(c).edit().putString(DONE, all.joinToString(";") { "${it.type}|${it.end}|${if (it.won) 1 else 0}" }).apply()
    }
}
