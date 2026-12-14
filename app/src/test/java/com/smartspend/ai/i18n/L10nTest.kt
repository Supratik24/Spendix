package com.smartspend.ai.i18n

import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class L10nTest {
    private val PH = Regex("%(\\d+)" + "\\" + Char(36) + "s")
    @After fun reset() = L10n.setStringsForTest("en", emptyMap())

    @Test fun englishPassesThroughAndFormats() {
        L10n.setStringsForTest("en", emptyMap())
        assertEquals("Spent ₹500 of ₹1,000", tr("Spent ₹%1\$s of ₹%2\$s", "500", "1,000"))
        assertEquals("Budget alerts (80% / 100%)", tr("Budget alerts (80% / 100%)"))
    }

    @Test fun translationCanReorderArgs() {
        L10n.setStringsForTest("hi", mapOf("Spent ₹%1\$s of ₹%2\$s" to "₹%2\$s में से ₹%1\$s खर्च"))
        assertEquals("₹1,000 में से ₹500 खर्च", tr("Spent ₹%1\$s of ₹%2\$s", "500", "1,000"))
        assertEquals("Untranslated", tr("Untranslated"))
    }

    @Test fun brokenTranslationFallsBackToEnglish() {
        L10n.setStringsForTest("hi", mapOf("%1\$s selected" to "%d चुने"))
        assertEquals("3 selected", tr("%1\$s selected", "3"))
    }

    @Test fun everyHindiStringFormatsWithItsPlaceholders() {
        val file = listOf("src/main/assets/i18n/hi.json", "app/src/main/assets/i18n/hi.json").map(::File).first { it.exists() }
        val o = JSONObject(file.readText())
        val keys = o.keys().asSequence().toList()
        assertTrue(keys.size > 500)
        keys.forEach { k ->
            val v = o.getString(k)
            val n = PH.findAll(k).maxOfOrNull { it.groupValues[1].toInt() } ?: 0
            PH.findAll(v).forEach { m ->
                assertTrue("\"$v\" uses a placeholder its English text doesn't have", m.groupValues[1].toInt() <= n)
            }
            if (n > 0) {
                val args = Array<Any?>(n) { "X${it + 1}" }
                String.format(java.util.Locale.ROOT, v, *args) // throws on a bad format
                // every real value (not the plural "s") should still appear
                PH.findAll(k).map { it.groupValues[1].toInt() }.distinct().forEach { i ->
                    val before = k.substring(0, k.indexOf("%$i\$s"))
                    val isPluralS = k.substring(k.indexOf("%$i\$s") + "%$i\$s".length).let { after -> before.matches(Regex(".*[a-z]$", RegexOption.DOT_MATCHES_ALL)) && (after.isEmpty() || !after.first().isLetter()) }
                    if (!isPluralS) assertTrue("\"$v\" drops %$i\$s", v.contains("%$i\$s"))
                }
            }
        }
    }
}
