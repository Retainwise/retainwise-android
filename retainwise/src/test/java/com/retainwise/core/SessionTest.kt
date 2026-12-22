package com.retainwise.core

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Walks the all-types survey and checks each answer's JSON shape against Survey::answer on the server. */
class SessionTest {
    private class Host : SessionHost {
        val saves = ArrayList<Pair<JSONObject, Boolean>>()
        override fun shown(session: SurveySession) {}
        override fun save(session: SurveySession, answers: JSONObject, completed: Boolean) {
            saves.add(Pair(answers, completed))
        }
        override fun thanks(session: SurveySession) {}
        override fun closed(session: SurveySession, finished: Boolean) {}
    }

    @Test
    fun everyTypeSavesTheShapeTheServerExpects() {
        val host = Host()
        val s = SurveySession(Fixtures.survey(Fixtures.ALL_TYPES), host, mapOf("first_name" to "Ada"))
        assertEquals("How likely are you to recommend us, Ada?", s.text(s.questions[0].text))
        assertEquals(0, s.firstStep())
        assertEquals("1 of 11", s.stepLabel(0))

        var i = s.answer(0, 10)          // nps
        i = s.answer(i, 6)               // rating
        i = s.answer(i, 4)               // stars
        i = s.answer(i, 7)               // ces
        i = s.answer(i, "speed")         // single
        i = s.answer(i, listOf("a", "c")) // multi
        i = s.answer(i, "yes")           // yesno
        i = s.answer(i, VoiceText.answer("Great", 12.0)) // text with a voice note
        i = s.answer(i, ContactCheck.answer(listOf("name", "email"), mapOf("name" to "Ada", "email" to "ada@example.com")))
        assertEquals(9, i)               // the message
        i = s.answer(i, null)            // a message takes no answer
        assertEquals(10, i)              // the review button: shown, she is a promoter
        assertTrue(s.isLast(10))
        i = s.answer(i, true)            // button clicked
        assertEquals(11, i)              // thank-you
        assertTrue(s.done)

        val (a, completed) = host.saves.last()
        assertTrue(completed)
        assertEquals(10, a.getInt("nps"))
        assertEquals(6, a.getInt("rate"))
        assertEquals(4, a.getInt("stars"))
        assertEquals(7, a.getInt("effort"))
        assertEquals("speed", a.getString("why"))
        assertEquals(2, a.getJSONArray("use").length())
        assertEquals("c", a.getJSONArray("use").getString(1))
        assertEquals("yes", a.getString("again"))
        assertEquals("Great\n\nVoice note (0:12)", a.getString("more"))
        assertEquals("ada@example.com", a.getJSONObject("reach").getString("email"))
        assertTrue(a.getBoolean("review"))
        assertFalse(a.has("note"))
        assertEquals(11, host.saves.size) // saved after every step, the message included
        assertTrue(host.saves.dropLast(1).none { it.second })
    }

    @Test
    fun skippingRemovesAnEarlierAnswerAndEmptyValuesAreSkips() {
        val host = Host()
        val s = SurveySession(Fixtures.survey(Fixtures.nps()), host, emptyMap())
        s.answer(0, 3)
        s.answer(1, "")
        assertFalse(host.saves.last().first.has("why"))
        s.answer(1, "Too slow")
        assertEquals("Too slow", host.saves.last().first.getString("why"))
        s.answer(1, listOf<String>()) // an empty list is a skip too
        assertFalse(host.saves.last().first.has("why"))
    }

    @Test
    fun aClosedSessionTakesNoMoreAnswers() {
        val host = Host()
        val s = SurveySession(Fixtures.survey(Fixtures.nps()), host, emptyMap())
        s.close(false)
        assertEquals(-1, s.answer(0, 9))
        assertTrue(host.saves.isEmpty())
        assertTrue(s.isClosed)
    }
}
