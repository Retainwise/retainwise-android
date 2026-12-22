package com.retainwise.core

import org.json.JSONArray
import org.json.JSONObject

/**
 * Answers that could not be sent (network error or 5xx), kept in memory and app storage and retried in order.
 * Each entry is the exact request body, already stamped with who was asking, so a retry reuses the same ids.
 *
 * A display is kept too when its answers are: the server only accepts a response whose display_id it knows, so the
 * display (ids only) has to land first. Nothing else is stored.
 */
class Outbox(private val store: KeyValueStore, private val clock: Clock) {
    class Entry(
        /** "d:<display id>" or "r:<response id>": a newer save of the same response replaces the older one in place. */
        val key: String,
        val path: String,
        val body: String,
        val createdAt: Long,
        /** Event to emit once delivered ("answered" or "completed"), with its survey and response ids. */
        val event: String?,
        val surveyId: String?,
        val responseId: String?,
    )

    private val items = ArrayList<Entry>()

    val size: Int get() = items.size
    fun isEmpty(): Boolean = items.isEmpty()
    fun first(): Entry? = items.firstOrNull()

    fun load() {
        items.clear()
        val raw = store.get(KEY) ?: return
        try {
            val a = JSONArray(raw)
            for (i in 0 until a.length()) {
                val o = a.optJSONObject(i) ?: continue
                val key = Json.str(o, "key") ?: continue
                val path = Json.str(o, "path") ?: continue
                val body = Json.str(o, "body") ?: continue
                items.add(Entry(key, path, body, o.optLong("at", clock.now()), Json.str(o, "event"), Json.str(o, "survey"), Json.str(o, "response")))
            }
        } catch (e: Exception) {
            items.clear()
            store.put(KEY, null)
        }
        dropExpired()
    }

    fun put(key: String, path: String, body: JSONObject, event: String? = null, surveyId: String? = null, responseId: String? = null) {
        val at = items.indexOfFirst { it.key == key }
        val e = Entry(key, path, body.toString(), if (at >= 0) items[at].createdAt else clock.now(), event, surveyId, responseId)
        if (at >= 0) items[at] = e else items.add(e)
        while (items.size > MAX_ITEMS) items.removeAt(0)
        save()
    }

    fun remove(key: String) {
        if (items.removeAll { it.key == key }) save()
    }

    /** Answers older than a week are dropped: the survey has likely moved on. */
    fun dropExpired() {
        val now = clock.now()
        if (items.removeAll { now - it.createdAt > MAX_AGE_MS }) save()
    }

    private fun save() {
        if (items.isEmpty()) {
            store.put(KEY, null)
            return
        }
        val a = JSONArray()
        for (e in items) {
            val o = JSONObject().put("key", e.key).put("path", e.path).put("body", e.body).put("at", e.createdAt)
            if (e.event != null) o.put("event", e.event)
            if (e.surveyId != null) o.put("survey", e.surveyId)
            if (e.responseId != null) o.put("response", e.responseId)
            a.put(o)
        }
        store.put(KEY, a.toString())
    }

    companion object {
        const val KEY = "retainwise_outbox"
        const val MAX_ITEMS = 100
        const val MAX_AGE_MS = 7L * 24L * 60L * 60L * 1000L
    }
}
