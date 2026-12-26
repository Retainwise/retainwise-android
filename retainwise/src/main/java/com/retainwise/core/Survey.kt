package com.retainwise.core

/** Question types, as in app/lib/Survey.php QUESTION_TYPES. */
enum class QuestionType(val wire: String) {
    NPS("nps"), RATING("rating"), STARS("stars"), CES("ces"), SINGLE("single"), MULTI("multi"), YESNO("yesno"),
    TEXT("text"), CONTACT("contact"), MESSAGE("message"), BUTTON("button"), THANKS("thanks"), REDIRECT("redirect");

    /** Steps that end the survey. */
    val isEnd: Boolean get() = this == THANKS || this == REDIRECT

    /** Scales answered with one tap. */
    val isScale: Boolean get() = this == NPS || this == RATING || this == CES

    /** The server's default for `required` (Survey::publicPayload). */
    val requiredByDefault: Boolean
        get() = this == NPS || this == RATING || this == STARS || this == CES || this == SINGLE || this == MULTI || this == YESNO

    companion object {
        /** Unknown types render as an open question, as in the widget. */
        fun of(s: String?): QuestionType = values().firstOrNull { it.wire == s } ?: TEXT
    }
}

class Option(val id: String, val label: String)

class Labels(val low: String?, val high: String?, val yes: String?, val no: String?)

/** One condition or jump: { q?, op, value?, goto? }. */
class Rule(val q: String?, val op: String, val value: Any?, val goto: String?)

/** show_if / hide_if: all (default) or any of the rules. */
class Condition(val any: Boolean, val rules: List<Rule>)

class Question(
    val id: String,
    val type: QuestionType,
    val text: String,
    val body: String? = null,
    val required: Boolean = type.requiredByDefault,
    val scale: Int = 5,
    val labels: Labels? = null,
    val options: List<Option> = emptyList(),
    val placeholder: String? = null,
    val label: String? = null,
    val privacy: String? = null,
    val fields: List<String> = emptyList(),
    val url: String? = null,
    val promotersOnly: Boolean = false,
    val image: String? = null,
    val logic: List<Rule> = emptyList(),
    val showIf: Condition? = null,
    val hideIf: Condition? = null,
    val voice: Boolean = false,
) {
    /** Lowest and highest point of a scale question. */
    val low: Int get() = if (type == QuestionType.NPS) 0 else 1
    val high: Int
        get() = when (type) {
            QuestionType.NPS -> 10
            QuestionType.CES -> 7
            QuestionType.STARS -> 5
            else -> scale
        }
}

/**
 * The company's privacy notice, shown under the survey (`appearance.privacy`): an https link and an optional line of
 * at most 160 characters.
 */
class PrivacyNotice private constructor(val url: String, val text: String) {
    companion object {
        private val URL_RE = Regex("^https://[^\\s\"'<>\\\\]+$", RegexOption.IGNORE_CASE)

        fun of(url: String?, text: String?): PrivacyNotice? {
            if (url == null || url.length > 500 || !URL_RE.matches(url)) return null
            return PrivacyNotice(url, (text ?: "").trim().take(160))
        }
    }
}

/** The survey's look (`appearance` in the payload). `css` is web-only and ignored here. */
class Look(
    val position: String = "bottom-right",
    val color: String = DEFAULT_COLOR,
    val radius: Int = 10,
    val theme: String = "light",
    val poweredBy: Boolean = true,
    val font: String? = null,
    val logo: String? = null,
    val badge: String? = null,
    val privacy: PrivacyNotice? = null,
) {
    /** "modal" is a centred card; every other position is a bottom sheet on a phone. */
    val modal: Boolean get() = position == "modal"

    companion object {
        const val DEFAULT_COLOR = "#2846EB"
    }
}

class Survey(
    val id: String,
    val version: Int,
    val locale: String,
    val questions: List<Question>,
    val look: Look,
    val ui: Map<String, String>,
    val delayMs: Long,
    /** The workspace name, for the voice note consent line. */
    val org: String?,
)

object Links {
    private val LINK_RE = Regex("^(https?://[^\\s\"'<>\\\\]+|/(?!/)[^\\s\"'<>\\\\]*)$", RegexOption.IGNORE_CASE)
    private val ASSET_RE = Regex("^[0-9a-f-]{36}$")

    /** A button or redirect target: an http(s) address or a path. Never javascript: or data:. */
    fun ok(u: String?): Boolean = u != null && LINK_RE.matches(u)

    /** Only absolute http(s) links can be opened from an app (a path has no site to belong to). */
    fun external(u: String?): Boolean {
        if (u == null || !ok(u)) return false
        return u.startsWith("http://", ignoreCase = true) || u.startsWith("https://", ignoreCase = true)
    }

    fun asset(id: String?): Boolean = id != null && ASSET_RE.matches(id)

    /** Uploaded pictures (logo, message image) are served by the API host. */
    fun media(apiHost: String, id: String): String = "$apiHost/media/$id"
}

object Colors {
    private val HEX_RE = Regex("^#[0-9a-fA-F]{6}$")

    fun valid(hex: String?): Boolean = hex != null && HEX_RE.matches(hex)

    /** Text colour on the brand colour, the widget's formula: dark ink on light colours, white otherwise. */
    fun onColor(hex: String): String {
        val n = hex.substring(1).toInt(16)
        val l = (0.299 * (n shr 16) + 0.587 * ((n shr 8) and 255) + 0.114 * (n and 255)) / 255.0
        return if (l > 0.6) "#0B0D12" else "#FFFFFF"
    }
}
