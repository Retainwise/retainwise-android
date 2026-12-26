package com.retainwise.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Personal text, built-in strings in four languages, voice note answers and contact checks. */
class TextTest {
    @Test
    fun personalTextFillsTraitsOrFallsBack() {
        val t = mapOf<String, Any?>("first_name" to "Ada", "plan" to "Scale", "seats" to 12L, "ratio" to 2.5)
        assertEquals("Hi Ada!", PersonalText.fill("Hi {{first_name | there}}!", t))
        assertEquals("Hi there!", PersonalText.fill("Hi {{first_name | there}}!", emptyMap()))
        assertEquals("Hi !", PersonalText.fill("Hi {{ first_name }}!", emptyMap()))
        assertEquals("On Scale with 12 seats (2.5)", PersonalText.fill("On {{plan}} with {{seats}} seats ({{ratio}})", t))
        assertEquals("Hi Grace", PersonalText.fill("Hi {{first_name|friend}}", mapOf("name" to "  Grace Hopper ")))
        assertEquals("Hi friend", PersonalText.fill("Hi {{first_name|friend}}", mapOf("first_name" to "")))
        assertEquals("{{Not personal}}", PersonalText.fill("{{Not personal}}", t)) // upper case is not a trait
        assertEquals("", PersonalText.fill(null, t))
    }

    @Test
    fun builtInStringsInFourLanguages() {
        assertEquals("Next", Strings.resolve("en")["next"])
        assertEquals("Suivant", Strings.resolve("fr-CA")["next"])
        assertEquals("Weiter", Strings.resolve("de")["next"])
        assertEquals("Siguiente", Strings.resolve("es-MX")["next"])
        assertEquals("Next", Strings.resolve("ja")["next"]) // English otherwise
        assertEquals("Grabar una nota de voz", Strings.resolve("es")["vRecord"])
        for (lang in listOf("fr", "de", "es")) {
            val all = Strings.resolve(lang)
            assertEquals(Strings.keys, all.keys)
        }
    }

    @Test
    fun aSurveysOwnUiStringsWin() {
        val t = Strings.resolve("de", mapOf("next" to "Los", "submit" to ""))
        assertEquals("Los", t["next"])
        assertEquals("Senden", t["submit"])
        assertEquals("noch 1:30", Strings.fill(t.getValue("vLeft"), mapOf("time" to "1:30")))
        assertEquals("Your voice note goes to Orbitly with your answer and is written out as text.", Strings.fill(Strings.resolve("en").getValue("vConsent"), mapOf("org" to "Orbitly")))
        assertEquals("{x} stays", Strings.fill("{x} stays", emptyMap()))
    }

    @Test
    fun voiceNoteAnswersAreText() {
        assertEquals("Voice note (0:12)", VoiceText.answer("", 12.4))
        assertEquals("Voice note (0:01)", VoiceText.answer("  ", 0.7))
        assertEquals("Too slow\n\nVoice note (1:05)", VoiceText.answer(" Too slow ", 65.0))
        assertEquals("Too slow", VoiceText.answer(" Too slow ", null))
        assertEquals(5000, VoiceText.answer("x".repeat(6000), null).length)
        assertEquals(4980 + 2 + "Voice note (2:00)".length, VoiceText.answer("x".repeat(6000), 120.0).length)
        assertEquals("2:00", VoiceText.clock(119.6))
        assertEquals("0:00", VoiceText.clock(-3.0))
    }

    @Test
    fun contactChecksMatchTheServer() {
        assertTrue(ContactCheck.fieldOk("email", "ada@example.com"))
        assertFalse(ContactCheck.fieldOk("email", "ada@"))
        assertFalse(ContactCheck.fieldOk("email", "ada@localhost"))
        assertTrue(ContactCheck.fieldOk("phone", "+44 (20) 7946-0958"))
        assertFalse(ContactCheck.fieldOk("phone", "12-34"))
        assertTrue(ContactCheck.fieldOk("name", "Ada"))
        assertFalse(ContactCheck.fieldOk("name", "x".repeat(121)))

        val fields = listOf("name", "email")
        assertTrue(ContactCheck.ready(fields, mapOf("name" to "", "email" to ""), required = false))
        assertFalse(ContactCheck.ready(fields, mapOf("name" to "Ada", "email" to ""), required = true))
        assertFalse(ContactCheck.ready(fields, mapOf("name" to "", "email" to "nope"), required = false))
        assertNull(ContactCheck.answer(fields, mapOf("name" to " ", "email" to "")))
        assertEquals(mapOf("email" to "ada@example.com"), ContactCheck.answer(fields, mapOf("name" to "", "email" to " ada@example.com ")))
    }

    @Test
    fun hostsAndKeys() {
        assertTrue(Config.validKey("pk_live_abc123"))
        assertTrue(Config.validKey("pk_test_abc"))
        assertFalse(Config.validKey("sk_live_abc"))
        assertFalse(Config.validKey(null))
        assertEquals("https://api.eu.retainwise.io", Config.cleanHost("https://api.eu.retainwise.io/"))
        assertEquals(Config.DEFAULT_HOST, Config.cleanHost(null))
        assertEquals("http://10.0.2.2:8080", Config.cleanHost("http://10.0.2.2:8080"))
        assertNull(Config.cleanHost("http://api.retainwise.io"))
        assertNull(Config.cleanHost("javascript:alert(1)"))
    }

    @Test
    fun colorsAndLinks() {
        assertEquals("#FFFFFF", Colors.onColor("#2846EB"))
        assertEquals("#0B0D12", Colors.onColor("#FFD400"))
        assertTrue(Links.ok("https://example.com/a?b=1"))
        assertTrue(Links.ok("/pricing"))
        assertFalse(Links.ok("//evil.example"))
        assertFalse(Links.ok("javascript:alert(1)"))
        assertTrue(Links.external("https://example.com"))
        assertFalse(Links.external("/pricing"))
    }
}
