package com.retainwise.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueTest {
    @Test
    fun callsRunInTheOrderTheyWereMade() {
        val h = Harness()
        h.engine.identify("user_42", mapOf("name" to "Ada"), null)
        h.engine.group("acc_7", mapOf("name" to "Orbitly"))
        h.engine.track("export_done", mapOf("format" to "csv"))
        h.engine.screen("Settings")
        h.run()
        assertEquals(listOf("identify", "group", "track", "surveys/eligible", "surveys/eligible"), h.http.paths())
    }

    @Test
    fun identifyReachesTheServerBeforeTheFirstEligibilityCheck() {
        val h = Harness()
        // As Retainwise.configure does: calls queued before start() go first.
        h.engine.identify("user_42", emptyMap(), null)
        h.engine.start()
        h.run()
        assertEquals(listOf("identify", "surveys/eligible"), h.http.paths())
        assertEquals("user_42", h.http.bodies("surveys/eligible")[0].getString("user_id"))
    }

    @Test
    fun whoIsAskingIsStampedWhenTheCallIsMade() {
        val h = Harness()
        h.engine.track("before_login", null)
        h.engine.identify("user_42", emptyMap(), "a".repeat(64))
        h.engine.track("after_login", null)
        h.engine.reset()
        h.engine.track("after_logout", null)
        h.run()
        val tracks = h.http.bodies("track")
        assertFalse(tracks[0].has("user_id"))
        assertEquals("user_42", tracks[1].getString("user_id"))
        assertEquals("a".repeat(64), tracks[1].getString("user_hash"))
        assertFalse(tracks[2].has("user_id"))
        assertEquals(tracks[0].getString("anonymous_id"), tracks[1].getString("anonymous_id"))
        assertNotEquals(tracks[1].getString("anonymous_id"), tracks[2].getString("anonymous_id"))
    }

    @Test
    fun everyRequestCarriesTheKeyAndClientHeaders() {
        val h = Harness()
        h.engine.track("x", null)
        h.run()
        for (r in h.http.requests) {
            assertEquals("pk_test_abc123", r.headers["X-Retainwise-Key"])
            assertEquals("android/0.1.0", r.headers["X-Retainwise-Client"])
            assertEquals("application/json", r.headers["Content-Type"])
            assertTrue(r.url.startsWith("https://api.retainwise.io/api/v1/"))
        }
    }

    @Test
    fun everyCallCarriesTheAppFactsAndTheCurrentScreen() {
        val h = Harness()
        h.engine.identify("u1", emptyMap(), null)
        h.engine.screen("Settings")
        h.engine.track("x", null)
        h.engine.group("acc", null)
        h.run()
        for (r in h.http.requests) {
            assertEquals("android", r.body.getString("platform"))
            assertEquals("4.2.0", r.body.getString("app_version"))
            assertEquals("14", r.body.getString("os_version"))
            assertEquals("phone", r.body.getString("device"))
        }
        assertFalse(h.http.bodies("identify")[0].has("screen")) // no screen named yet
        assertEquals("Settings", h.http.bodies("track")[0].getString("screen"))
        assertEquals("Settings", h.http.bodies("group")[0].getString("screen"))
    }

    @Test
    fun identifySplitsEmailAndNameFromAttributesAndKeepsOnlyFlatValues() {
        val h = Harness()
        h.engine.identify(
            "u1",
            mapOf("email" to "ada@example.com", "name" to "Ada", "plan" to "Scale", "seats" to 12, "nested" to mapOf("a" to 1), "id" to "u1"),
            null,
        )
        h.run()
        val b = h.http.bodies("identify")[0]
        assertEquals("ada@example.com", b.getString("email"))
        assertEquals("Ada", b.getString("name"))
        val attrs = b.getJSONObject("attributes")
        assertEquals("Scale", attrs.getString("plan"))
        assertEquals(12, attrs.getInt("seats"))
        assertFalse(attrs.has("nested"))
        assertFalse(attrs.has("id"))
        assertFalse(attrs.has("email"))
    }

    @Test
    fun groupAndTrackBodies() {
        val h = Harness()
        h.engine.group("acc_7", mapOf("id" to "x", "name" to "Orbitly"))
        h.engine.track("export_done", mapOf("format" to "csv", "long" to "x".repeat(600)))
        h.run()
        val g = h.http.bodies("group")[0]
        assertEquals("acc_7", g.getString("account_id"))
        assertFalse(g.getJSONObject("traits").has("id"))
        val t = h.http.bodies("track")[0]
        assertEquals("export_done", t.getString("event"))
        assertEquals(500, t.getJSONObject("properties").getString("long").length)
        assertFalse(t.has("url")) // apps send no url
        val e = h.http.bodies("surveys/eligible")[0]
        assertEquals("export_done", e.getString("event"))
        assertEquals("csv", e.getJSONObject("properties").getString("format"))
    }

    @Test
    fun emptyNamesAreIgnored() {
        val h = Harness()
        h.engine.track("", null)
        h.engine.screen("   ")
        h.engine.group("", null)
        h.engine.show("", false)
        h.run()
        assertTrue(h.http.requests.isEmpty())
    }
}
