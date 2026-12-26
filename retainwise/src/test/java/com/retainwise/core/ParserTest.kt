package com.retainwise.core

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ParserTest {
    private val survey = Fixtures.survey(Fixtures.ALL_TYPES)
    private fun q(id: String) = survey.questions.first { it.id == id }

    @Test
    fun readsTheSurveyAndItsLook() {
        assertEquals(Fixtures.SURVEY_ID, survey.id)
        assertEquals(3, survey.version)
        assertEquals("en", survey.locale)
        assertEquals("Orbitly", survey.org)
        assertEquals(13, survey.questions.size)
        val look = survey.look
        assertEquals("bottom-right", look.position)
        assertFalse(look.modal)
        assertEquals("#2846EB", look.color)
        assertEquals(12, look.radius)
        assertEquals("auto", look.theme)
        assertEquals("serif", look.font)
        assertEquals("5f0c3a1e-1111-4a2b-8c3d-9e8f7a6b5c4d", look.logo)
        assertEquals("https://retainwise.io/?ref=badge", look.badge)
        assertTrue(look.poweredBy)
    }

    @Test
    fun everyQuestionType() {
        val types = survey.questions.map { it.type.wire }
        assertEquals(listOf("nps", "rating", "stars", "ces", "single", "multi", "yesno", "text", "contact", "message", "button", "thanks", "redirect"), types)

        assertEquals(0, q("nps").low)
        assertEquals(10, q("nps").high)
        assertEquals("Not likely", q("nps").labels?.low)
        assertEquals(7, q("rate").high)
        assertEquals(1, q("rate").low)
        assertEquals(5, q("stars").high)
        assertFalse(q("stars").required)
        assertEquals(7, q("effort").high)
        assertEquals("Strongly agree", q("effort").labels?.high)
        assertEquals(listOf("price", "speed"), q("why").options.map { it.id })
        assertEquals("Speed", q("why").options[1].label)
        assertEquals(3, q("use").options.size)
        assertEquals("Sure", q("again").labels?.yes)
        assertEquals("Nope", q("again").labels?.no)
        assertTrue(q("more").voice)
        assertEquals("Anything goes", q("more").placeholder)
        assertEquals(listOf("name", "email"), q("reach").fields)
        assertEquals("We only use this to reply.", q("reach").privacy)
        assertEquals("Go on", q("note").label)
        assertEquals("It takes 5 seconds.", q("note").body)
        assertEquals("7a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d", q("note").image)
        assertEquals("https://example.com/review", q("review").url)
        assertTrue(q("review").promotersOnly)
        assertTrue(q("thanks").type.isEnd)
        assertTrue(q("away").type.isEnd)
        assertEquals("https://example.com/bye", q("away").url)
    }

    @Test
    fun logicAndConditionsAreRead() {
        val json = Fixtures.nps(logic = ", \"logic\": [{\"op\": \"gte\", \"value\": 9, \"goto\": \"cta\"}], " +
            "\"show_if\": {\"match\": \"any\", \"rules\": [{\"q\": \"x\", \"op\": \"in\", \"value\": [\"a\", \"b\"]}]}")
        val score = Fixtures.survey(json).questions[0]
        assertEquals(1, score.logic.size)
        assertEquals("gte", score.logic[0].op)
        assertEquals(9, (score.logic[0].value as Number).toInt())
        assertEquals("cta", score.logic[0].goto)
        val c = score.showIf
        assertNotNull(c)
        assertTrue(c!!.any)
        assertEquals(listOf("a", "b"), c.rules[0].value)
    }

    @Test
    fun readsThePrivacyNotice() {
        val n = SurveyParser.look(JSONObject("{\"privacy\": {\"url\": \"https://tidewell.io/privacy\", \"text\": \" We use your answers to improve our coffee. \"}}")).privacy
        assertEquals("https://tidewell.io/privacy", n!!.url)
        assertEquals("We use your answers to improve our coffee.", n.text)
        assertEquals("", SurveyParser.look(JSONObject("{\"privacy\": {\"url\": \"https://tidewell.io/privacy\"}}")).privacy!!.text)
        assertNull(SurveyParser.look(JSONObject("{}")).privacy)
        for (bad in listOf("http://tidewell.io", "javascript:alert(1)", "https://a b", "")) {
            assertNull(bad, SurveyParser.look(JSONObject().put("privacy", JSONObject().put("url", bad).put("text", "x"))).privacy)
        }
        assertEquals(
            listOf("Privacy notice", "Avis de confidentialité", "Datenschutzhinweis", "Aviso de privacidad", "Privacy notice"),
            listOf("en", "fr", "de", "es", "hi").map { Strings.resolve(it)["privacy"] },
        )
    }

    @Test
    fun defaultsAndBadValuesAreSafe() {
        val s = Fixtures.survey(Fixtures.nps())
        assertTrue(s.look.modal)
        assertEquals("#FFD400", s.look.color)
        assertEquals(0, s.look.radius)
        assertEquals("dark", s.look.theme)
        assertFalse(s.look.poweredBy)
        assertNull(s.look.badge)

        val bad = SurveyParser.look(JSONObject("{\"color\": \"red\", \"radius\": 99, \"theme\": \"neon\", \"logo\": \"../x\", \"badge\": \"http://x\"}"))
        assertEquals("#2846EB", bad.color)
        assertEquals(24, bad.radius)
        assertEquals("light", bad.theme)
        assertNull(bad.logo)
        assertNull(bad.badge)
        assertEquals(10, SurveyParser.look(JSONObject("{}")).radius)
    }

    @Test
    fun requiredFollowsTheServerDefaultWhenMissing() {
        fun req(type: String) = SurveyParser.question(JSONObject("{\"id\": \"q\", \"type\": \"$type\", \"text\": \"?\"}"))!!.required
        assertTrue(req("nps"))
        assertTrue(req("single"))
        assertFalse(req("text"))
        assertFalse(req("contact"))
        assertFalse(req("button"))
        // Unknown types render as an open question, as in the widget.
        assertEquals(QuestionType.TEXT, SurveyParser.question(JSONObject("{\"id\": \"q\", \"type\": \"slider\"}"))!!.type)
        // Contact with no fields asks for email; a rating scale is clamped to 3..10.
        assertEquals(listOf("email"), SurveyParser.question(JSONObject("{\"id\": \"c\", \"type\": \"contact\"}"))!!.fields)
        assertEquals(10, SurveyParser.question(JSONObject("{\"id\": \"r\", \"type\": \"rating\", \"scale\": 40}"))!!.high)
        // A javascript: link is dropped.
        assertNull(SurveyParser.question(JSONObject("{\"id\": \"b\", \"type\": \"button\", \"url\": \"javascript:alert(1)\"}"))!!.url)
    }

    @Test
    fun translatedUiAndDelayAreRead() {
        val json = JSONObject(Fixtures.nps(delayMs = 1500))
        json.put("locale", "fr")
        json.put("ui", JSONObject().put("next", "Continuer"))
        val s = SurveyParser.parse(json)!!
        assertEquals(1500L, s.delayMs)
        assertEquals("Continuer", s.ui["next"])
        val session = SurveySession(s, NoHost, emptyMap())
        assertEquals("Continuer", session.string("next"))
        assertEquals("Envoyer", session.string("submit"))
    }

    @Test
    fun brokenPayloadsGiveNull() {
        assertNull(SurveyParser.parse(null))
        assertNull(SurveyParser.parse(JSONObject("{}")))
        assertNull(SurveyParser.parse(JSONObject("{\"id\": \"x\", \"questions\": \"nope\"}")))
    }

    object NoHost : SessionHost {
        override fun shown(session: SurveySession) {}
        override fun save(session: SurveySession, answers: JSONObject, completed: Boolean) {}
        override fun thanks(session: SurveySession) {}
        override fun closed(session: SurveySession, finished: Boolean) {}
    }
}
