package com.retainwise.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IdsTest {
    // Validate::UUID_RE in app/lib/Validate.php: what the server accepts for response and display ids.
    private val serverUuid = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$")
    // Validate::ID_RE: anonymous_id.
    private val serverId = Regex("^[A-Za-z0-9_\\-]{8,64}$")

    @Test
    fun anonymousIdIsAPlus32LowercaseHex() {
        repeat(50) {
            val id = Ids.anonymous()
            assertTrue(id, Regex("^a_[0-9a-f]{32}$").matches(id))
            assertTrue(serverId.matches(id))
        }
    }

    @Test
    fun uuidsAreV4AndAcceptedByTheServer() {
        repeat(50) { assertTrue(serverUuid.matches(Ids.uuid())) }
    }

    @Test
    fun anonymousIdSurvivesARestartAndChangesOnReset() {
        val store = MemoryStore()
        val first = Harness(store)
        first.engine.track("a", null)
        first.run()
        val anon = first.http.bodies("track")[0].getString("anonymous_id")
        assertEquals(anon, store.get(Visitor.K_ANON))

        val second = Harness(store) // the app restarted
        second.engine.track("b", null)
        second.engine.reset()
        second.engine.track("c", null)
        second.run()
        val bodies = second.http.bodies("track")
        assertEquals(anon, bodies[0].getString("anonymous_id"))
        assertNotEquals(anon, bodies[1].getString("anonymous_id"))
        assertEquals(bodies[1].getString("anonymous_id"), store.get(Visitor.K_ANON))
    }

    @Test
    fun userIdIsStoredUntilReset() {
        val store = MemoryStore()
        val h = Harness(store)
        h.engine.identify("user_42", emptyMap(), "AB".repeat(32))
        h.run()
        assertEquals("user_42", store.get(Visitor.K_USER))
        assertEquals("AB".repeat(32), store.get(Visitor.K_HASH))

        val restarted = Harness(store)
        restarted.engine.track("x", null)
        restarted.engine.reset()
        restarted.run()
        assertEquals("user_42", restarted.http.bodies("track")[0].getString("user_id"))
        assertNull(store.get(Visitor.K_USER))
        assertNull(store.get(Visitor.K_HASH))
    }

    @Test
    fun aMalformedUserHashIsNotSent() {
        val h = Harness()
        h.engine.identify("user_42", emptyMap(), "not-a-hash")
        h.engine.track("x", null)
        h.run()
        val t = h.http.bodies("track")[0]
        assertEquals("user_42", t.getString("user_id"))
        assertFalse(t.has("user_hash"))
    }

    @Test
    fun userHashCanComeFromTraitsLikeTheWidget() {
        val h = Harness()
        h.engine.identify("user_42", mapOf("user_hash" to "f".repeat(64)), null)
        h.engine.track("x", null)
        h.run()
        assertEquals("f".repeat(64), h.http.bodies("track")[0].getString("user_hash"))
        assertFalse(h.http.bodies("identify")[0].getJSONObject("attributes").has("user_hash"))
    }

    @Test
    fun longUserIdsAreCut() {
        val h = Harness()
        h.engine.identify("u".repeat(300), emptyMap(), null)
        h.engine.track("x", null)
        h.run()
        assertEquals(128, h.http.bodies("track")[0].getString("user_id").length)
    }

    @Test
    fun aCorruptStoredAnonymousIdIsReplaced() {
        val store = MemoryStore()
        store.put(Visitor.K_ANON, "garbage")
        val h = Harness(store)
        h.engine.track("x", null)
        h.run()
        assertTrue(Ids.isAnonymous(h.http.bodies("track")[0].getString("anonymous_id")))
    }
}
