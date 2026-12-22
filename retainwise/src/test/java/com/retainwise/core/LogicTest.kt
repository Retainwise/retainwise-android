package com.retainwise.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LogicTest {
    private fun rule(op: String, value: Any? = null, q: String? = null, goto: String? = null) = Rule(q, op, value, goto)

    @Test
    fun operatorsMatchTheWidget() {
        assertTrue(Logic.test(rule("answered"), 0))
        assertFalse(Logic.test(rule("answered"), null))
        assertTrue(Logic.test(rule("skipped"), null))

        assertTrue(Logic.test(rule("eq", 9), 9))
        assertTrue(Logic.test(rule("eq", "9"), 9)) // JavaScript ==
        assertTrue(Logic.test(rule("eq", "yes"), "yes"))
        assertFalse(Logic.test(rule("eq", "yes"), null))
        assertTrue(Logic.test(rule("eq", "b"), listOf("a", "b"))) // multi: contains
        assertFalse(Logic.test(rule("eq", "c"), listOf("a", "b")))

        assertTrue(Logic.test(rule("neq", "no"), "yes"))
        assertTrue(Logic.test(rule("neq", "no"), null))
        assertFalse(Logic.test(rule("neq", 5), 5.0))

        assertTrue(Logic.test(rule("in", listOf("price", "speed")), "speed"))
        assertTrue(Logic.test(rule("in", listOf("a")), listOf("b", "a")))
        assertFalse(Logic.test(rule("in", listOf("a")), null))
        assertTrue(Logic.test(rule("not_in", listOf("a")), listOf("b")))
        assertTrue(Logic.test(rule("not_in", listOf("a")), null))

        assertTrue(Logic.test(rule("contains", "SLOW"), "It is too slow"))
        assertFalse(Logic.test(rule("contains", "slow"), 5))

        assertTrue(Logic.test(rule("gt", 6), 7))
        assertFalse(Logic.test(rule("gt", 6), 6))
        assertTrue(Logic.test(rule("gte", 6), 6))
        assertTrue(Logic.test(rule("lt", 7), 6))
        assertTrue(Logic.test(rule("lte", 6.5), 6))
        assertFalse(Logic.test(rule("lt", 7), null)) // undefined < 7 is false
        assertTrue(Logic.test(rule("gt", "6"), 7))   // the server may store the number as text
        assertFalse(Logic.test(rule("nope", 1), 1))
    }

    @Test
    fun conditionsAllOrAny() {
        val a = mapOf<String, Any?>("score" to 3, "plan" to "pro")
        val all = Condition(false, listOf(rule("lte", 6, "score"), rule("eq", "pro", "plan")))
        val any = Condition(true, listOf(rule("gte", 9, "score"), rule("eq", "pro", "plan")))
        val none = Condition(true, listOf(rule("gte", 9, "score"), rule("eq", "free", "plan")))
        assertTrue(Logic.cond(all, a))
        assertTrue(Logic.cond(any, a))
        assertFalse(Logic.cond(none, a))
    }

    private fun q(id: String, type: QuestionType = QuestionType.TEXT, logic: List<Rule> = emptyList(), showIf: Condition? = null, hideIf: Condition? = null, promoters: Boolean = false) =
        Question(id = id, type = type, text = id, logic = logic, showIf = showIf, hideIf = hideIf, promotersOnly = promoters)

    @Test
    fun showIfAndHideIfSkipSteps() {
        val qs = listOf(
            q("score", QuestionType.NPS),
            q("detractor", showIf = Condition(false, listOf(rule("lte", 6, "score")))),
            q("passive", hideIf = Condition(true, listOf(rule("lte", 6, "score"), rule("gte", 9, "score")))),
            q("end", QuestionType.THANKS),
        )
        val f = Flow(qs)
        assertEquals(1, f.next(0, mapOf("score" to 4)))
        assertEquals(2, f.next(0, mapOf("score" to 7)))
        assertEquals(3, f.next(0, mapOf("score" to 10)))
        assertEquals(3, f.steps)
        assertEquals(3, f.number(2)) // like the widget: the third question is "3 of 3"
        assertTrue(f.isLast(0, mapOf("score" to 10)))
        assertFalse(f.isLast(0, mapOf("score" to 3)))
    }

    @Test
    fun jumpsGoForwardOnlyAndEndGoesToTheFirstShownEnding() {
        val qs = listOf(
            q("score", QuestionType.NPS, logic = listOf(
                rule("gte", 9, goto = "review"),
                rule("lte", 2, goto = "end"),
                rule("answered", goto = "score"), // backwards: ignored
            )),
            q("why"),
            q("review", QuestionType.BUTTON),
            q("bye", QuestionType.REDIRECT, showIf = Condition(false, listOf(rule("gte", 9, "score")))),
            q("thanks", QuestionType.THANKS),
        )
        val f = Flow(qs)
        assertEquals(2, f.next(0, mapOf("score" to 10)))
        assertEquals(4, f.next(0, mapOf("score" to 1))) // "end": the redirect is hidden, so the thank-you
        assertEquals(1, f.next(0, mapOf("score" to 5))) // backwards jump ignored: next step
        assertEquals(-1, Flow(listOf(q("a", logic = listOf(rule("answered", goto = "end"))), q("b"))).next(0, mapOf("a" to "x")))
    }

    @Test
    fun aJumpCanLookAtAnEarlierQuestion() {
        val qs = listOf(
            q("plan", QuestionType.SINGLE),
            q("why", logic = listOf(rule("eq", "pro", q = "plan", goto = "pro"))),
            q("other"),
            q("pro"),
        )
        assertEquals(3, Flow(qs).next(1, mapOf("plan" to "pro")))
        assertEquals(2, Flow(qs).next(1, mapOf("plan" to "free")))
    }

    @Test
    fun promotersOnlyStepsNeedANineOrTen() {
        val qs = listOf(q("score", QuestionType.NPS), q("review", QuestionType.BUTTON, promoters = true), q("end", QuestionType.THANKS))
        val f = Flow(qs)
        assertEquals(1, f.next(0, mapOf("score" to 9)))
        assertEquals(2, f.next(0, mapOf("score" to 8)))
        assertEquals(2, f.next(0, emptyMap()))
    }

    @Test
    fun theFirstStepSkipsHiddenOnes() {
        val qs = listOf(q("review", QuestionType.BUTTON, promoters = true), q("why"))
        assertEquals(1, Flow(qs).from(0, emptyMap()))
        assertEquals(-1, Flow(listOf(q("review", QuestionType.BUTTON, promoters = true))).from(0, emptyMap()))
    }
}
