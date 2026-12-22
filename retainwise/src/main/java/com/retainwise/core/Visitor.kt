package com.retainwise.core

import org.json.JSONObject

/**
 * Who is asking: the anonymous id, the customer's user id and user_hash after identify, the language and country the
 * app set, and how long this session and this visitor have been around. Only touched on the command queue.
 */
class Visitor(private val store: KeyValueStore, private val clock: Clock) {
    var anon: String = ""
        private set
    var user: String? = null
        private set
    var userHash: String? = null
        private set
    var language: String? = null
        private set
    var country: String? = null
        private set

    /** Traits from identify, in memory only, for personal text like {{first_name | there}}. */
    var traits: Map<String, Any?> = emptyMap()

    fun load() {
        val saved = store.get(K_ANON)
        anon = if (Ids.isAnonymous(saved)) saved!! else Ids.anonymous().also { store.put(K_ANON, it) }
        user = store.get(K_USER)
        userHash = if (user != null) store.get(K_HASH) else null
        language = store.get(K_LANG)
        country = store.get(K_COUNTRY)
    }

    /** user_hash is only kept when it looks like an HMAC-SHA256 hex digest; it is made on the customer's server. */
    fun identify(userId: String, hash: String?) {
        user = if (userId.length > 128) userId.substring(0, 128) else userId
        userHash = if (hash != null && HASH_RE.matches(hash)) hash else null
        store.put(K_USER, user)
        store.put(K_HASH, userHash)
    }

    /** null leaves a value as it is; an empty or invalid value clears it. */
    fun set(language: String?, country: String?) {
        if (country != null) {
            this.country = if (COUNTRY_RE.matches(country)) country.uppercase() else null
            store.put(K_COUNTRY, this.country)
        }
        if (language != null) {
            this.language = if (LANG_SET_RE.matches(language)) language.replace('_', '-') else null
            store.put(K_LANG, this.language)
        }
    }

    /** Log out: forget the user, start a new anonymous id and new visit clocks. Language and country stay. */
    fun reset() {
        user = null
        userHash = null
        traits = emptyMap()
        store.put(K_USER, null)
        store.put(K_HASH, null)
        anon = Ids.anonymous()
        store.put(K_ANON, anon)
        store.put(K_FIRST, null)
        store.put(K_SESSION, null)
    }

    /** Seconds in this visit; a visit starts after 30 minutes without activity. */
    fun sessionAge(): Long = age(K_SESSION, SESSION_GAP_MS)

    /** Seconds since this visitor was first seen on this device. */
    fun firstSeenAge(): Long = age(K_FIRST, 0L)

    private fun age(key: String, gap: Long): Long {
        val now = clock.now()
        var start = -1L
        var last = -1L
        val raw = store.get(key)
        if (raw != null) {
            try {
                val o = JSONObject(raw)
                start = o.optLong("s", -1L)
                last = o.optLong("l", -1L)
            } catch (e: Exception) {
                start = -1L
            }
        }
        if (start < 0 || (gap > 0 && last >= 0 && now - last > gap)) start = now
        store.put(key, JSONObject().put("s", start).put("l", now).toString())
        return Math.max(0L, Math.round((now - start) / 1000.0))
    }

    /** Stamps who is asking onto a request body, at the moment the call is made. */
    fun stamp(body: JSONObject) {
        body.put("anonymous_id", anon)
        val u = user
        if (u != null) {
            body.put("user_id", u)
            val h = userHash
            if (h != null) body.put("user_hash", h)
        }
    }

    companion object {
        const val K_ANON = "retainwise_anon"
        const val K_USER = "retainwise_user"
        const val K_HASH = "retainwise_user_hash"
        const val K_LANG = "retainwise_set_language"
        const val K_COUNTRY = "retainwise_set_country"
        const val K_SESSION = "retainwise_session"
        const val K_FIRST = "retainwise_first"
        const val SESSION_GAP_MS = 30L * 60L * 1000L

        val HASH_RE = Regex("^[0-9a-fA-F]{64}$")
        private val COUNTRY_RE = Regex("^[A-Za-z]{2}$")
        private val LANG_SET_RE = Regex("^[A-Za-z]{2,3}([_-]\\w{2,8})?$")
    }
}
