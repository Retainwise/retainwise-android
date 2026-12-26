package com.retainwise.core

import org.json.JSONArray
import org.json.JSONObject

/** Reads the `survey` object of POST /api/v1/surveys/eligible (Survey::publicPayload). Never throws. */
object SurveyParser {
    private val FIELDS = listOf("name", "email", "phone")

    fun parse(o: JSONObject?): Survey? {
        if (o == null) return null
        return try {
            read(o)
        } catch (e: Exception) {
            null
        }
    }

    private fun read(o: JSONObject): Survey? {
        val id = Json.str(o, "id") ?: return null
        val qa = o.optJSONArray("questions") ?: return null
        val questions = ArrayList<Question>()
        for (i in 0 until qa.length()) {
            val q = qa.optJSONObject(i) ?: continue
            question(q)?.let { questions.add(it) }
        }
        if (questions.isEmpty()) return null
        val ui = LinkedHashMap<String, String>()
        o.optJSONObject("ui")?.let { u ->
            val keys = u.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = Json.str(u, k)
                if (!v.isNullOrEmpty()) ui[k] = v
            }
        }
        val delay = o.optLong("delay_ms", 0L)
        return Survey(
            id = id,
            version = o.optInt("version", 1),
            locale = Json.str(o, "locale") ?: "en",
            questions = questions,
            look = look(o.optJSONObject("appearance")),
            ui = ui,
            delayMs = if (delay < 0) 0 else Math.min(delay, 3_600_000L),
            org = Json.str(o, "org")?.takeIf { it.isNotBlank() },
        )
    }

    fun question(o: JSONObject): Question? {
        val id = Json.str(o, "id") ?: return null
        val type = QuestionType.of(Json.str(o, "type"))
        val required = if (o.has("required") && !o.isNull("required")) o.optBoolean("required") else type.requiredByDefault
        val labels = o.optJSONObject("labels")?.let {
            Labels(Json.str(it, "low"), Json.str(it, "high"), Json.str(it, "yes"), Json.str(it, "no"))
        }
        val options = ArrayList<Option>()
        o.optJSONArray("options")?.let { a ->
            for (i in 0 until a.length()) {
                val x = a.optJSONObject(i) ?: continue
                val oid = Json.str(x, "id") ?: continue
                options.add(Option(oid, Json.str(x, "label") ?: oid))
            }
        }
        val fields = ArrayList<String>()
        o.optJSONArray("fields")?.let { a ->
            for (i in 0 until a.length()) {
                val f = a.optString(i, "")
                if (f in FIELDS && f !in fields) fields.add(f)
            }
        }
        if (type == QuestionType.CONTACT && fields.isEmpty()) fields.add("email")
        return Question(
            id = id,
            type = type,
            text = Json.str(o, "text") ?: "",
            body = Json.str(o, "body")?.takeIf { it.isNotEmpty() },
            required = required,
            scale = o.optInt("scale", 5).coerceIn(3, 10),
            labels = labels,
            options = options,
            placeholder = Json.str(o, "placeholder")?.takeIf { it.isNotEmpty() },
            label = Json.str(o, "label")?.takeIf { it.isNotEmpty() },
            privacy = Json.str(o, "privacy")?.takeIf { it.isNotEmpty() },
            fields = fields,
            url = Json.str(o, "url")?.takeIf { Links.ok(it) },
            promotersOnly = o.optBoolean("promoters_only", false),
            image = Json.str(o, "image")?.takeIf { Links.asset(it) },
            logic = rules(o.optJSONArray("logic")),
            showIf = condition(o.optJSONObject("show_if")),
            hideIf = condition(o.optJSONObject("hide_if")),
            voice = o.optBoolean("voice", false),
        )
    }

    private fun rules(a: JSONArray?): List<Rule> {
        if (a == null) return emptyList()
        val out = ArrayList<Rule>()
        for (i in 0 until a.length()) {
            val r = a.optJSONObject(i) ?: continue
            out.add(Rule(Json.str(r, "q"), Json.str(r, "op") ?: "", Json.toKotlin(r.opt("value")), Json.str(r, "goto")))
        }
        return out
    }

    private fun condition(o: JSONObject?): Condition? {
        if (o == null) return null
        val rules = rules(o.optJSONArray("rules"))
        if (rules.isEmpty()) return null
        return Condition(Json.str(o, "match") == "any", rules)
    }

    fun look(a: JSONObject?): Look {
        if (a == null) return Look()
        val color = Json.str(a, "color")
        // The widget: parseInt(radius) || (radius === 0 ? 0 : 10), clamped to 0..24.
        val radius = if (a.has("radius") && !a.isNull("radius")) a.optInt("radius", 10) else 10
        val badge = Json.str(a, "badge")
        return Look(
            position = Json.str(a, "position") ?: "bottom-right",
            color = if (Colors.valid(color)) color!! else Look.DEFAULT_COLOR,
            radius = radius.coerceIn(0, 24),
            theme = Json.str(a, "theme")?.takeIf { it == "dark" || it == "auto" } ?: "light",
            poweredBy = a.optBoolean("powered_by", true),
            font = Json.str(a, "font"),
            logo = Json.str(a, "logo")?.takeIf { Links.asset(it) },
            badge = if (badge != null && badge.startsWith("https://")) badge else null,
            privacy = a.optJSONObject("privacy")?.let { PrivacyNotice.of(Json.str(it, "url"), Json.str(it, "text")) },
        )
    }
}
