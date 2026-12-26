package com.retainwise.core

/**
 * Survey logic, ported line by line from the widget (test, cond, shown, from, next) including JavaScript's loose
 * comparisons, so a survey branches the same way on every platform. Answers: Int for scales, String for single,
 * yes/no and text, List<String> for multi, Map<String, String> for contact, true for a clicked button.
 */
object Logic {
    fun test(r: Rule, v: Any?): Boolean {
        val l: List<*> = r.value as? List<*> ?: emptyList<Any?>()
        return when (r.op) {
            "answered" -> v != null
            "skipped" -> v == null
            "eq" -> v != null && (if (v is List<*>) v.any { strictEq(it, r.value) } else looseEq(v, r.value))
            "neq" -> v == null || !looseEq(v, r.value)
            "in" -> concat(v).any { y -> l.any { strictEq(it, y) } }
            "not_in" -> !concat(v).any { y -> l.any { strictEq(it, y) } }
            "contains" -> v is String && v.lowercase().contains(Json.jsString(r.value).lowercase())
            "gt" -> compare(v, r.value) { a, b -> a > b }
            "gte" -> compare(v, r.value) { a, b -> a >= b }
            "lt" -> compare(v, r.value) { a, b -> a < b }
            "lte" -> compare(v, r.value) { a, b -> a <= b }
            else -> false
        }
    }

    /** show_if / hide_if: true when all (or any) of the rules hold. */
    fun cond(c: Condition, answers: Map<String, Any?>): Boolean {
        for (r in c.rules) {
            val ok = test(r, answers[r.q ?: ""])
            if (c.any == ok) return ok
        }
        return !c.any
    }

    private fun concat(v: Any?): List<Any?> = if (v is List<*>) v else listOf(v)

    private fun compare(v: Any?, value: Any?, op: (Double, Double) -> Boolean): Boolean {
        val a = number(v)
        val b = if (value is List<*>) Double.NaN else number(value)
        if (a.isNaN() || b.isNaN()) return false
        return op(a, b)
    }

    /** JavaScript's Number(x) for answer values; NaN when it has no number. */
    fun number(v: Any?): Double = when (v) {
        is Number -> v.toDouble()
        is Boolean -> if (v) 1.0 else 0.0
        is String -> if (v.isBlank()) 0.0 else v.trim().toDoubleOrNull() ?: Double.NaN
        else -> Double.NaN
    }

    /** JavaScript ===, for the values a survey holds. */
    fun strictEq(a: Any?, b: Any?): Boolean {
        if (a == null || b == null) return a == null && b == null
        if (a is Number && b is Number) return a.toDouble() == b.toDouble()
        return a == b
    }

    /** JavaScript ==: numbers and numeric text compare as numbers, lists compare as their joined text. */
    fun looseEq(a: Any?, b: Any?): Boolean {
        if (a == null || b == null) return a == null && b == null
        if (a is Map<*, *> || b is Map<*, *>) return a === b
        if (a is List<*>) return looseEq(a.joinToString(",") { Json.jsString(it) }, b)
        if (b is List<*>) return looseEq(a, b.joinToString(",") { Json.jsString(it) })
        if (a is String && b is String) return a == b
        if (a is Number || b is Number || a is Boolean || b is Boolean) {
            val x = number(a)
            val y = number(b)
            return !x.isNaN() && !y.isNaN() && x == y
        }
        return a == b
    }
}

/** Steps, numbering and branching for one survey. */
class Flow(private val qs: List<Question>) {
    /** Questions that ask something (endings don't count). */
    val steps: Int = qs.count { !it.type.isEnd }

    fun index(id: String?): Int = if (id == null) -1 else qs.indexOfFirst { it.id == id }

    /** "2 of 5": the position of step i among the questions that ask something. */
    fun number(i: Int): Int {
        var n = 0
        for (z in 0..Math.min(i, qs.size - 1)) if (!qs[z].type.isEnd) n++
        return n
    }

    fun shown(j: Int, answers: Map<String, Any?>): Boolean {
        val q = qs[j]
        if (q.showIf != null && !Logic.cond(q.showIf, answers)) return false
        if (q.hideIf != null && Logic.cond(q.hideIf, answers)) return false
        if (q.promotersOnly) return qs.any { it.type == QuestionType.NPS && Logic.number(answers[it.id]).let { n -> !n.isNaN() && answers[it.id] != null && n >= 9 } }
        return true
    }

    /** The first shown step from j on, or -1. */
    fun from(j: Int, answers: Map<String, Any?>): Int {
        var k = j
        while (k < qs.size && !shown(k, answers)) k++
        return if (k < qs.size) k else -1
    }

    /** The step after i: the first jump whose rule holds (forward only), else the next shown step. -1 ends. */
    fun next(i: Int, answers: Map<String, Any?>): Int {
        val q = qs[i]
        for (r in q.logic) {
            val src = if (r.q.isNullOrEmpty()) q.id else r.q
            if (Logic.test(r, answers[src])) {
                if (r.goto == "end") {
                    for (m in i + 1 until qs.size) if (qs[m].type.isEnd && shown(m, answers)) return m
                    return -1
                }
                val g = index(r.goto)
                if (g > i) return from(g, answers)
            }
        }
        return from(i + 1, answers)
    }

    /** True when answering step i finishes the survey (nothing after it, or only an ending). */
    fun isLast(i: Int, answers: Map<String, Any?>): Boolean {
        val n = next(i, answers)
        return n < 0 || qs[n].type.isEnd
    }
}

/** {{first_name | there}}: a trait from identify, else the fallback. Always plain text, never markup. */
object PersonalText {
    private val RE = Regex("\\{\\{\\s*([a-z][a-z0-9_]*)\\s*(?:\\|\\s*([^}]*?)\\s*)?\\}\\}")

    fun fill(s: String?, traits: Map<String, Any?>): String {
        if (s == null) return ""
        return RE.replace(s) { m ->
            val k = m.groupValues[1]
            val fallback = m.groups[2]?.value ?: ""
            var v: Any? = traits[k]
            if ((v == null || v == "") && k == "first_name") {
                val name = traits["name"]
                if (name is String) v = name.trim().split(" ")[0]
            }
            if (v != null && v != "" && v !is Map<*, *> && v !is List<*>) Json.jsString(v) else fallback
        }
    }
}

/** Contact form checks, matching what the server accepts (Survey::answer), so a typo never loses the answer. */
object ContactCheck {
    private val EMAIL_RE = Regex("^[A-Za-z0-9.!#$%&'*+/=?^_`{|}~-]+@[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?)+$")
    private val PHONE_RE = Regex("^\\+?[0-9()\\-.\\s]{5,30}$")

    fun fieldOk(field: String, value: String): Boolean {
        val x = value.trim()
        if (x.isEmpty()) return true
        return when (field) {
            "email" -> x.length <= 254 && EMAIL_RE.matches(x)
            "phone" -> PHONE_RE.matches(x) && x.count { it.isDigit() } >= 5
            else -> x.length <= 120
        }
    }

    /** The widget's rule: every field valid, and when the question is required, every field filled. */
    fun ready(fields: List<String>, values: Map<String, String>, required: Boolean): Boolean =
        fields.none { f ->
            val v = values[f]?.trim() ?: ""
            (required && v.isEmpty()) || !fieldOk(f, v)
        }

    /** The answer: filled fields only, or null when nothing was filled (the question is skipped). */
    fun answer(fields: List<String>, values: Map<String, String>): Map<String, String>? {
        val out = LinkedHashMap<String, String>()
        for (f in fields) {
            val v = values[f]?.trim() ?: ""
            if (v.isNotEmpty()) out[f] = v
        }
        return if (out.isEmpty()) null else out
    }
}

/** Voice notes: the answer is this text; the recording follows it ([VoiceUploads], docs/SDK.md, Voice notes). */
object VoiceText {
    const val MAX_SECONDS = 120

    fun clock(seconds: Double): String {
        val s = Math.max(0L, Math.round(seconds))
        return "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
    }

    private val ABOUT_VOICE = Regex("voice|vocal|sprach|voz", RegexOption.IGNORE_CASE)

    /** The answer box's placeholder. One that talks about voice is not used when no voice note can be left. */
    fun placeholder(own: String?, voice: Boolean, fallback: String): String =
        if (own.isNullOrEmpty() || (!voice && ABOUT_VOICE.containsMatchIn(own))) fallback else own

    /** Whole seconds of a recording, at least 1. */
    fun seconds(secs: Double): Int = Math.max(1L, Math.round(secs)).toInt()

    /** What is saved: what they typed, then "Voice note (0:12)". Fixed English on purpose: the app reads it. */
    fun answer(typed: String?, voiceSeconds: Double?): String {
        val t = (typed ?: "").trim()
        if (voiceSeconds == null) return if (t.length > 5000) t.substring(0, 5000) else t
        val label = "Voice note (" + clock(seconds(voiceSeconds).toDouble()) + ")"
        return if (t.isNotEmpty()) (if (t.length > 4980) t.substring(0, 4980) else t) + "\n\n" + label else label
    }
}
