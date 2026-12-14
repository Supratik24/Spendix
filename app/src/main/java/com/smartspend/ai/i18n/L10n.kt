package com.smartspend.ai.i18n

import android.content.Context
import org.json.JSONObject
import java.util.Locale

/**
 * App translations, gettext style: UI text is written in English inside tr("…"), and each
 * language is a JSON file in assets/i18n/<code>.json mapping the English text to the translation.
 * Anything without a translation shows in English, so a partly translated language still works.
 *
 * Text with values uses numbered placeholders: tr("Spent ₹%1\$s of ₹%2\$s", a, b). A translation
 * may reorder them.
 *
 * To add a language: add a LanguageOption below and an assets/i18n/<code>.json file.
 */
object L10n {
    data class LanguageOption(val code: String, val nativeName: String, val englishName: String)

    val languages = listOf(
        LanguageOption("en", "English", "English"),
        LanguageOption("hi", "हिन्दी", "Hindi"),
    )

    private const val PREF = "app_language"
    @Volatile private var strings: Map<String, String> = emptyMap()
    @Volatile var language: String = "en"
        private set
    @Volatile private var initialised = false

    /** Loads the saved language (or the phone's language, if we have it). Cheap to call again. */
    fun init(context: Context) {
        if (initialised) return
        synchronized(this) {
            if (initialised) return
            val prefs = context.getSharedPreferences("spendix_prefs", Context.MODE_PRIVATE)
            val saved = prefs.getString(PREF, null)
            val system = Locale.getDefault().language
            load(context.applicationContext, saved ?: system.takeIf { s -> languages.any { it.code == s } } ?: "en")
            initialised = true
        }
    }

    /** null = follow the phone's language. */
    fun savedChoice(context: Context): String? =
        context.getSharedPreferences("spendix_prefs", Context.MODE_PRIVATE).getString(PREF, null)

    fun setLanguage(context: Context, code: String?) {
        context.getSharedPreferences("spendix_prefs", Context.MODE_PRIVATE).edit().apply {
            if (code == null) remove(PREF) else putString(PREF, code)
        }.apply()
        val system = Locale.getDefault().language
        load(context.applicationContext, code ?: system.takeIf { s -> languages.any { it.code == s } } ?: "en")
        initialised = true
    }

    private fun load(context: Context, code: String) {
        language = code
        strings = if (code == "en") emptyMap() else runCatching {
            val json = context.assets.open("i18n/$code.json").bufferedReader().use { it.readText() }
            val o = JSONObject(json)
            buildMap { o.keys().forEach { k -> put(k, o.getString(k)) } }
        }.getOrDefault(emptyMap())
    }

    internal fun lookup(english: String): String = strings[english] ?: english

    /** For tests. */
    internal fun setStringsForTest(code: String, map: Map<String, String>) { language = code; strings = map; initialised = true }
}

/** Translates [english] into the app language; fills %1$s… placeholders with [args]. */
fun tr(english: String, vararg args: Any?): String {
    val text = L10n.lookup(english)
    if (args.isEmpty()) return text.replace("%%", "%")
    return runCatching { String.format(Locale.ROOT, text, *args) }
        .getOrElse { String.format(Locale.ROOT, english, *args) }
}
