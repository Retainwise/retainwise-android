package com.retainwise.core

import com.retainwise.RetainwiseEvent.Type
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RetryTest {
    /** A survey on screen, shown, with the display delivered. */
    private fun shown(h: Harness): SurveySession {
        h.http.reply("surveys/eligible", 200, Fixtures.eligible(Fixtures.nps()))
        h.engine.start()
        h.run()
        val s = h.presenter.presented.last()
        s.markShown()
        h.run()
        return s
    }

    private fun kept(store: KeyValueStore): JSONArray = JSONArray(store.get(Outbox.KEY) ?: "[]")

    @Test
    fun answersThatFailOnTheNetworkAreKeptAndRetriedWithBackoff() {
        val h = Harness()
        val s = shown(h)
        h.http.fail("responses")
        s.answer(0, 9)
        h.run()
        assertEquals(1, kept(h.store).length())
        assertFalse(h.eventTypes().contains(Type.ANSWERED))

        h.scheduler.advance(Engine.BASE_BACKOFF_MS) // the retry succeeds (default reply 200)
        assertEquals(0, kept(h.store).length())
        assertEquals(2, h.http.bodies("responses").size)
        val (a, b) = h.http.bodies("responses")
        for (k in listOf("id", "display_id", "anonymous_id", "survey_id")) assertEquals(a.getString(k), b.getString(k)) // a retry reuses the ids
        assertEquals(9, b.getJSONObject("answers").getInt("score"))
        assertTrue(h.eventTypes().contains(Type.ANSWERED))
    }

    @Test
    fun fiveHundredsAreRetriedButFourHundredsNever() {
        val h = Harness()
        val s = shown(h)
        h.http.reply("responses", 503)
        s.answer(0, 9)
        h.run()
        assertEquals(1, kept(h.store).length())

        h.http.reply("responses", 422, "{\"error\":{\"code\":\"invalid\",\"message\":\"no\",\"request_id\":\"r\"}}")
        h.scheduler.advance(Engine.BASE_BACKOFF_MS)
        assertEquals(0, kept(h.store).length()) // dropped, not retried
        h.scheduler.advance(Engine.MAX_BACKOFF_MS * 2)
        assertEquals(2, h.http.bodies("responses").size)
    }

    @Test
    fun aFourHundredIsNeverKept() {
        val h = Harness()
        val s = shown(h)
        h.http.reply("responses", 409)
        s.answer(0, 9)
        h.run()
        assertNull(h.store.get(Outbox.KEY))
        assertEquals(0, h.scheduler.pendingTimers())
    }

    @Test
    fun keptAnswersAreSentOnTheNextLaunch() {
        val store = MemoryStore()
        val http = FakeHttp()
        val first = Harness(store, http)
        val s = shown(first)
        http.offline = true
        s.answer(0, 3)
        s.answer(1, "Too expensive")
        first.run()
        // One entry per response: the newer answer set replaced the older one.
        assertEquals(1, kept(store).length())

        http.offline = false
        val second = Harness(store, http) // the app was killed and opened again
        second.engine.start()
        second.run()
        val last = http.bodies("responses").last()
        assertEquals(s.responseId, last.getString("id"))
        assertEquals("Too expensive", last.getJSONObject("answers").getString("why"))
        assertEquals(3, last.getJSONObject("answers").getInt("score"))
        assertEquals(0, kept(store).length())
        // Kept items go before the launch's eligibility check.
        val paths = http.paths()
        assertTrue(paths.lastIndexOf("responses") < paths.lastIndexOf("surveys/eligible"))
    }

    @Test
    fun aDisplayThatFailedIsKeptAndSentBeforeItsAnswers() {
        val h = Harness()
        h.http.reply("surveys/eligible", 200, Fixtures.eligible(Fixtures.nps()))
        h.engine.start()
        h.run()
        val s = h.presenter.presented.single()
        h.http.fail("displays")
        s.markShown()
        s.answer(0, 8)
        h.run()
        val k = kept(h.store)
        assertEquals(2, k.length())
        assertEquals("displays", k.getJSONObject(0).getString("path"))
        assertEquals("responses", k.getJSONObject(1).getString("path"))

        h.engine.onNetworkAvailable()
        h.run()
        val order = h.http.paths().filter { it == "displays" || it == "responses" }
        assertEquals(listOf("displays", "displays", "responses"), order)
        assertEquals(0, kept(h.store).length())
    }

    @Test
    fun answersWaitBehindOlderKeptItemsSoOrderIsKept() {
        val h = Harness()
        val s = shown(h)
        h.http.fail("responses")
        s.answer(0, 10)
        h.run()
        s.answer(1, "Love it") // while backing off: joins the line without a request
        h.run()
        assertEquals(1, h.http.bodies("responses").size)
        h.scheduler.advance(Engine.BASE_BACKOFF_MS)
        val sent = h.http.bodies("responses")
        assertEquals(2, sent.size)
        assertEquals("Love it", sent[1].getJSONObject("answers").getString("why"))
    }

    @Test
    fun backoffGrowsAndIsCapped() {
        val h = Harness()
        val s = shown(h)
        h.http.offline = true
        s.answer(0, 5)
        h.run()
        h.scheduler.advance(Engine.BASE_BACKOFF_MS)       // 1st retry after 5 s
        h.scheduler.advance(Engine.BASE_BACKOFF_MS * 2)   // 2nd after 10 s
        h.scheduler.advance(Engine.BASE_BACKOFF_MS * 4)   // 3rd after 20 s
        assertEquals(4, h.http.bodies("responses").size)
        h.scheduler.advance(Engine.BASE_BACKOFF_MS * 4)   // not yet: the next wait is 40 s
        assertEquals(4, h.http.bodies("responses").size)
        h.scheduler.advance(Engine.BASE_BACKOFF_MS * 4)
        assertEquals(5, h.http.bodies("responses").size)
        repeat(20) { h.scheduler.advance(Engine.MAX_BACKOFF_MS) }
        assertTrue(h.http.bodies("responses").size >= 20) // capped at 10 minutes, still trying
    }

    @Test
    fun eventsAndOtherCallsAreNotKept() {
        val h = Harness()
        h.http.offline = true
        h.engine.identify("u1", mapOf("plan" to "Scale"), null)
        h.engine.track("x", null)
        h.engine.start()
        h.run()
        assertNull(h.store.get(Outbox.KEY))
    }

    @Test
    fun keptItemsExpireAfterAWeek() {
        val store = MemoryStore()
        val h = Harness(store)
        val s = shown(h)
        h.http.offline = true
        s.answer(0, 5)
        h.run()
        val later = Harness(store, clock = h.clock + Outbox.MAX_AGE_MS + 60_000)
        later.engine.start()
        later.run()
        assertTrue(later.http.bodies("responses").isEmpty())
        assertNull(store.get(Outbox.KEY))
    }
}
