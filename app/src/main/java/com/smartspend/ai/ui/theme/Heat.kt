package com.smartspend.ai.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color

/**
 * Colour scale for "how much did I spend that day" maps.
 *
 * Days are put into 4 levels by rank among the days that had spending (quartiles), not by
 * fraction of the biggest day: one large purchase would otherwise push every other day into
 * the lowest shade and the map would look flat.
 *
 * Light mode goes pale → deep; dark mode goes dim → bright, so busy days glow against the
 * dark card instead of disappearing into it.
 */
object HeatScale {
    private val light = listOf(Color(0xFFFED7AA), Color(0xFFFDA65D), Color(0xFFF97316), Color(0xFFC2410C))
    private val dark = listOf(Color(0xFF7A4318), Color(0xFFC0601C), Color(0xFFF59243), Color(0xFFFFD6A8))

    /** Returns a function giving 0 (no spend) or 1..4 for an amount, based on [values]. */
    fun levels(values: Collection<Long>): (Long) -> Int {
        val sorted = values.filter { it > 0 }.sorted()
        if (sorted.isEmpty()) return { 0 }
        fun q(p: Double) = sorted[((sorted.size - 1) * p).toInt()]
        val q1 = q(0.25); val q2 = q(0.5); val q3 = q(0.8)
        return { v ->
            when {
                v <= 0 -> 0
                sorted.size < 4 -> if (v >= sorted.last()) 4 else 2
                v <= q1 -> 1
                v <= q2 -> 2
                v <= q3 -> 3
                else -> 4
            }
        }
    }

    fun color(level: Int, darkTheme: Boolean): Color = (if (darkTheme) dark else light)[(level - 1).coerceIn(0, 3)]

    /** Text colour that reads on [level]'s cell. */
    fun ink(level: Int, darkTheme: Boolean): Color = when {
        darkTheme -> if (level >= 3) Color(0xFF2A1406) else Color.White
        else -> if (level >= 4) Color.White else Color(0xFF431407)
    }

    @Composable @ReadOnlyComposable
    fun empty(): Color = if (isAppDark()) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.06f)
}
