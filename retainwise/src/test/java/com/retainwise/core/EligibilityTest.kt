package com.retainwise.core

import com.retainwise.RetainwiseEvent.Type
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EligibilityTest {
    @Test
    fun mobileChecksSendPlatformScreenAndDeviceButNoUrl() {
        val h = Harness()
        h.engine.screen("Settings")
        h.run()
        val b = h.http.bodies("surveys/eligible")[0]
        assertEquals("android", b.getString("platform"))
        assertEquals("Settings", b.getString("screen"))
        assertEquals("4.2.0", b.getString("app_version"))
        assertEquals("14", b.getString("os_version"))
        assertEquals("phone", b.getString("device"))
        assertEquals("en-GB", b.getString("locale"))
        assertEquals(2, b.getJSONArray("languages").length())
        assertTrue(b.has("session_age"))
        assertTrue(b.has("first_seen_age"))
        assertFalse(b.has("url"))
        assertTrue(b.getString("anonymous_id").startsWith("a_"))
    }

    @Test
    fun theScreenIsRememberedForLaterChecks() {
        val h = Harness()
        h.engine.screen("Billing")
        h.engine.track("upgrade_clicked", null)
        h.run()
        assertEquals("Billing", h.http.bodies("surveys/eligible")[1].getString("screen"))
    }

    @Test
    fun setLanguageAndCountryOverrideTheDevice() {
        val h = Harness()
        h.engine.set("de", "at")
        h.engine.start()
        h.run()
        val b = h.http.bodies("surveys/eligible")[0]
        assertEquals("de", b.getString("locale"))
        assertEquals("de", b.getJSONArray("languages").getString(0))
        assertEquals("AT", b.getString("country"))
        h.engine.set("", null) // "" clears, null leaves as is
        h.engine.start()
        h.run()
        val c = h.http.bodies("surveys/eligible")[1]
        assertEquals("en-GB", c.getString("locale"))
        assertEquals("AT", c.getString("country"))
    }

    @Test
    fun sessionAgeGrowsAndRestartsAfterThirtyMinutesIdle() {
        val h = Harness()
        h.engine.start()
        h.run()
        h.scheduler.advance(120_000)
        h.engine.start()
        h.run()
        assertEquals(120, h.http.bodies("surveys/eligible")[1].getLong("session_age"))
        h.scheduler.advance(31L * 60_000)
        h.engine.start()
        h.run()
        assertEquals(0, h.http.bodies("surveys/eligible")[2].getLong("session_age"))
        assertTrue(h.http.bodies("surveys/eligible")[2].getLong("first_seen_age") > 1800)
    }

    @Test
    fun aSurveyIsShownAfterItsDelay() {
        val h = Harness()
        h.http.reply("surveys/eligible", 200, Fixtures.eligible(Fixtures.nps(delayMs = 3000)))
        h.engine.start()
        h.run()
        assertTrue(h.presenter.presented.isEmpty())
        h.scheduler.advance(2999)
        assertTrue(h.presenter.presented.isEmpty())
        h.scheduler.advance(1)
        assertEquals(1, h.presenter.presented.size)
    }

    @Test
    fun recheckInAsksAgainWhenTheDelayIsDue() {
        val h = Harness()
        h.http.reply("surveys/eligible", 200, "{\"survey\": null, \"recheck_in\": 20}")
        h.engine.start()
        h.run()
        assertEquals(1, h.http.bodies("surveys/eligible").size)
        h.scheduler.advance(20_249)
        assertEquals(1, h.http.bodies("surveys/eligible").size)
        h.scheduler.advance(1)
        assertEquals(2, h.http.bodies("surveys/eligible").size)
    }

    @Test
    fun recheckInOverAnHourIsIgnored() {
        val h = Harness()
        h.http.reply("surveys/eligible", 200, "{\"survey\": null, \"recheck_in\": 7200}")
        h.engine.start()
        h.run()
        assertEquals(0, h.scheduler.pendingTimers())
    }

    @Test
    fun onlyOneSurveyAtATime() {
        val h = Harness()
        h.http.reply("surveys/eligible", 200, Fixtures.eligible(Fixtures.nps()))
        h.http.reply("surveys/eligible", 200, Fixtures.eligible(Fixtures.nps()))
        h.engine.start()
        h.engine.track("x", null)
        h.run()
        assertEquals(1, h.presenter.presented.size)
    }

    @Test
    fun showFromCodeSendsTheKeyAndForce() {
        val h = Harness()
        h.engine.show("nps", true)
        h.run()
        val b = h.http.bodies("surveys/eligible")[0]
        assertEquals("nps", b.getString("show"))
        assertTrue(b.getBoolean("force"))
        h.engine.show("csat", false)
        h.run()
        assertFalse(h.http.bodies("surveys/eligible")[1].has("force"))
    }

    @Test
    fun shownAnsweredCompletedAndClosedFlowSendsDisplaysAndResponses() {
        val h = Harness()
        h.http.reply("surveys/eligible", 200, Fixtures.eligible(Fixtures.nps()))
        h.engine.start()
        h.run()
        val s = h.presenter.presented.single()
        s.markShown()
        h.run()
        val d = h.http.bodies("displays").single()
        assertEquals(s.displayId, d.getString("id"))
        assertEquals(Fixtures.SURVEY_ID, d.getString("survey_id"))
        assertEquals(1, d.getInt("version"))
        assertEquals("android", d.getString("platform")) // labels the display "In the Android app"

        assertEquals(1, s.answer(0, 6)) // a detractor: next is "why"
        assertEquals(2, s.answer(1, "Too slow")) // then the review button (not promoters-only in this survey)
        h.run()
        val responses = h.http.bodies("responses")
        assertEquals(2, responses.size)
        assertEquals(s.responseId, responses[0].getString("id"))
        assertEquals(s.responseId, responses[1].getString("id")) // the same response id after every question
        assertEquals(s.displayId, responses[0].getString("display_id"))
        assertFalse(responses[0].getBoolean("completed"))
        assertEquals(6, responses[0].getJSONObject("answers").getInt("score"))
        assertEquals("Too slow", responses[1].getJSONObject("answers").getString("why"))
        assertEquals("en", responses[1].getString("locale"))
        assertEquals("android", responses[1].getString("platform"))
        assertEquals(listOf(Type.SHOWN, Type.ANSWERED, Type.ANSWERED), h.eventTypes())
    }

    @Test
    fun theLastAnswerIsCompletedAndClosingThenSendsNoDismissal() {
        val h = Harness()
        h.http.reply("surveys/eligible", 200, Fixtures.eligible(Fixtures.nps()))
        h.engine.start()
        h.run()
        val s = h.presenter.presented.single()
        s.markShown()
        s.answer(0, 10)
        s.answer(1, "")
        val end = s.answer(2, null) // skip the review button
        assertEquals(3, end) // the thank-you step
        h.run()
        assertTrue(h.http.bodies("responses").last().getBoolean("completed"))
        assertTrue(s.done)
        s.markThanks()
        s.close(true)
        h.run()
        assertFalse(h.http.paths().contains("displays/dismiss"))
        assertEquals(Type.CLOSED, h.events.last().type)
        assertEquals(true, h.events.last().completed)
        assertTrue(h.eventTypes().contains(Type.COMPLETED))
        assertTrue(h.eventTypes().contains(Type.THANKS))
    }

    @Test
    fun closingUnfinishedSendsADismissal() {
        val h = Harness()
        h.http.reply("surveys/eligible", 200, Fixtures.eligible(Fixtures.nps()))
        h.engine.start()
        h.run()
        val s = h.presenter.presented.single()
        s.markShown()
        s.close(false)
        h.run()
        val d = h.http.bodies("displays/dismiss").single()
        assertEquals(s.displayId, d.getString("id"))
        assertEquals(listOf(s), h.presenter.dismissed)
        // The next check can show a survey again.
        h.http.reply("surveys/eligible", 200, Fixtures.eligible(Fixtures.nps()))
        h.engine.start()
        h.run()
        assertEquals(2, h.presenter.presented.size)
    }

    @Test
    fun closeFromCodeIsNotADismissalButResetIs() {
        val h = Harness()
        h.http.reply("surveys/eligible", 200, Fixtures.eligible(Fixtures.nps()))
        h.engine.start()
        h.run()
        h.presenter.presented.single().markShown()
        h.engine.close()
        h.run()
        assertFalse(h.http.paths().contains("displays/dismiss"))

        h.http.reply("surveys/eligible", 200, Fixtures.eligible(Fixtures.nps()))
        h.engine.start()
        h.run()
        val second = h.presenter.presented[1]
        second.markShown()
        h.run()
        val anonBefore = h.http.bodies("displays").last().getString("anonymous_id")
        h.engine.reset()
        h.run()
        val dismiss = h.http.bodies("displays/dismiss").single()
        assertEquals(anonBefore, dismiss.getString("anonymous_id")) // stamped before the new anonymous id
        assertTrue(second.isClosed)
    }

    @Test
    fun aDelayedSurveyIsCancelledByClose() {
        val h = Harness()
        h.http.reply("surveys/eligible", 200, Fixtures.eligible(Fixtures.nps(delayMs = 5000)))
        h.engine.start()
        h.run()
        h.engine.close()
        h.run()
        h.scheduler.advance(10_000)
        assertTrue(h.presenter.presented.isEmpty())
    }

    @Test
    fun personalTextUsesTheTraitsFromIdentify() {
        val h = Harness()
        h.http.reply("surveys/eligible", 200, Fixtures.eligible(Fixtures.nps()))
        h.engine.identify("u1", mapOf("name" to "Ada Lovelace"), null)
        h.engine.start()
        h.run()
        val s = h.presenter.presented.single()
        assertEquals("Thanks Ada!", s.text(s.questions[3].text))
    }

    @Test
    fun wrongRegionStopsAllSending() {
        val h = Harness()
        h.http.reply("surveys/eligible", 421, "{\"error\":{\"code\":\"wrong_region\",\"message\":\"Use https://api.eu.retainwise.io\",\"request_id\":\"r1\"}}")
        h.engine.start()
        h.engine.track("x", null)
        h.engine.screen("Home")
        h.run()
        assertEquals(listOf("surveys/eligible"), h.http.paths())
        assertEquals(1, h.logger.warnings.size)
    }

    @Test
    fun anUnreadableSurveyIsIgnored() {
        val h = Harness()
        h.http.reply("surveys/eligible", 200, "{\"survey\": {\"id\": \"x\", \"questions\": []}}")
        h.engine.start()
        h.run()
        assertTrue(h.presenter.presented.isEmpty())
        assertNotNull(h.http.bodies("surveys/eligible").single())
    }
}
