package com.smartspend.ai.widget

import android.content.Context

/** What each placed widget shows and how it looks. Saved per widget, so two widgets can differ. */
enum class WidgetStyle(val english: String) { DARK("Dark glass"), LIGHT("Light"), CLEAR("See-through") }
enum class WidgetMain(val english: String) { TODAY("Spent today"), MONTH("Spent this month"), LEFT("Left to spend today") }

data class WidgetSettings(
    val style: WidgetStyle = WidgetStyle.DARK,
    val main: WidgetMain = WidgetMain.TODAY,
    val showQuickAdd: Boolean = true,
    val showCategories: Boolean = true,
)

object WidgetPrefs {
    private fun p(c: Context) = c.getSharedPreferences("spendix_widgets", Context.MODE_PRIVATE)

    fun load(c: Context, id: Int): WidgetSettings {
        val p = p(c)
        return WidgetSettings(
            style = runCatching { WidgetStyle.valueOf(p.getString("style_$id", null)!!) }.getOrDefault(WidgetStyle.DARK),
            main = runCatching { WidgetMain.valueOf(p.getString("main_$id", null)!!) }.getOrDefault(WidgetMain.TODAY),
            showQuickAdd = p.getBoolean("quick_$id", true),
            showCategories = p.getBoolean("cats_$id", true),
        )
    }

    fun save(c: Context, id: Int, s: WidgetSettings) {
        p(c).edit()
            .putString("style_$id", s.style.name)
            .putString("main_$id", s.main.name)
            .putBoolean("quick_$id", s.showQuickAdd)
            .putBoolean("cats_$id", s.showCategories)
            .apply()
    }

    fun delete(c: Context, id: Int) {
        p(c).edit().remove("style_$id").remove("main_$id").remove("quick_$id").remove("cats_$id").apply()
    }
}
