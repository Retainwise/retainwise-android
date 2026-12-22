package com.retainwise.core

import org.json.JSONObject

/**
 * Survey payloads in the exact shape Survey::publicPayload returns (app/lib/Survey.php) and the widget reads,
 * including Plans::badge's appearance.badge and the eligible route's `org` for voice surveys.
 */
object Fixtures {
    const val SURVEY_ID = "0b6c2f3e-6f1a-4c55-9f0e-6f8f5d1c2a11"

    /** One question of every type, in order. */
    val ALL_TYPES = """
    {
      "id": "$SURVEY_ID",
      "version": 3,
      "locale": "en",
      "delay_ms": 0,
      "org": "Orbitly",
      "ui": {},
      "appearance": { "position": "bottom-right", "color": "#2846EB", "radius": 12, "theme": "auto", "powered_by": true,
                      "font": "serif", "logo": "5f0c3a1e-1111-4a2b-8c3d-9e8f7a6b5c4d", "badge": "https://retainwise.io/?ref=badge" },
      "questions": [
        { "id": "nps", "type": "nps", "text": "How likely are you to recommend us, {{first_name | there}}?", "required": true,
          "labels": { "low": "Not likely", "high": "Very likely" } },
        { "id": "rate", "type": "rating", "text": "Rate the editor", "required": true, "scale": 7 },
        { "id": "stars", "type": "stars", "text": "Stars?", "required": false },
        { "id": "effort", "type": "ces", "text": "It was easy to export", "required": true,
          "labels": { "low": "Strongly disagree", "high": "Strongly agree" } },
        { "id": "why", "type": "single", "text": "Main reason?", "required": true,
          "options": [ { "id": "price", "label": "Price" }, { "id": "speed", "label": "Speed" } ] },
        { "id": "use", "type": "multi", "text": "What do you use?", "required": false,
          "options": [ { "id": "a", "label": "Boards" }, { "id": "b", "label": "Docs" }, { "id": "c", "label": "Chat" } ] },
        { "id": "again", "type": "yesno", "text": "Would you buy again?", "required": true, "labels": { "yes": "Sure", "no": "Nope" } },
        { "id": "more", "type": "text", "text": "Tell us more", "required": false, "placeholder": "Anything goes", "voice": true },
        { "id": "reach", "type": "contact", "text": "Can we follow up?", "required": false, "fields": ["name", "email"],
          "privacy": "We only use this to reply." },
        { "id": "note", "type": "message", "text": "One more thing", "required": false, "body": "It takes 5 seconds.",
          "label": "Go on", "image": "7a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d" },
        { "id": "review", "type": "button", "text": "Leave a review?", "required": false, "label": "Review us",
          "url": "https://example.com/review", "promoters_only": true },
        { "id": "thanks", "type": "thanks", "text": "Thank you!", "required": false },
        { "id": "away", "type": "redirect", "text": "", "required": false, "url": "https://example.com/bye" }
      ]
    }
    """.trimIndent()

    /** A short NPS survey with a follow-up and a thank-you, like the builder's default. */
    fun nps(delayMs: Int = 0, logic: String = "", promoters: Boolean = false): String = """
    {
      "id": "$SURVEY_ID", "version": 1, "locale": "en", "delay_ms": $delayMs, "ui": {},
      "appearance": { "position": "modal", "color": "#FFD400", "radius": 0, "theme": "dark", "powered_by": false },
      "questions": [
        { "id": "score", "type": "nps", "text": "How likely…?", "required": true $logic },
        { "id": "why", "type": "text", "text": "Why?", "required": false },
        { "id": "cta", "type": "button", "text": "Review us?", "label": "Review", "url": "/review", "required": false ${if (promoters) ", \"promoters_only\": true" else ""} },
        { "id": "end", "type": "thanks", "text": "Thanks {{first_name | friend}}!", "required": false }
      ]
    }
    """.trimIndent()

    fun eligible(survey: String): String = "{\"survey\": $survey}"

    fun survey(json: String): Survey = SurveyParser.parse(JSONObject(json))!!
}
