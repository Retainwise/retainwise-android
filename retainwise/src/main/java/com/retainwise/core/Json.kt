package com.retainwise.core

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

object Ids {
    private val ANON_RE = Regex("^a_[0-9a-f]{32}$")

    /** A random uuid v4, lowercase (response and display ids). */
    fun uuid(): String = UUID.randomUUID().toString()

    /** The anonymous visitor id: "a_" + 32 lowercase hex. */
    fun anonymous(): String = "a_" + uuid().replace("-", "")

    fun isAnonymous(s: String?): Boolean = s != null && ANON_RE.matches(s)
}

/** org.json helpers. Android's and the JVM's org.json differ on nulls and decimals, so everything goes through here. */
object Json {
    /** A string value, or null when missing or JSON null (Android's optString would return "null"). */
    fun str(o: JSONObject?, key: String): String? {
        if (o == null || !o.has(key) || o.isNull(key)) return null
        val v = o.opt(key)
        return v?.toString()
    }

    /** JSON → Kotlin: objects become maps, arrays lists, JSON null null; numbers and text stay. */
    fun toKotlin(v: Any?): Any? = when (v) {
        null -> null
        JSONObject.NULL -> null
        is JSONObject -> {
            val m = LinkedHashMap<String, Any?>()
            val keys = v.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                m[k] = toKotlin(v.opt(k))
            }
            m
        }
        is JSONArray -> (0 until v.length()).map { toKotlin(v.opt(it)) }
        else -> v
    }

    /** Kotlin → JSON for answers: maps to objects, lists to arrays, null to JSON null. */
    fun toJson(v: Any?): Any = when (v) {
        null -> JSONObject.NULL
        is Map<*, *> -> {
            val o = JSONObject()
            for ((k, x) in v) if (k != null) o.put(k.toString(), toJson(x))
            o
        }
        is List<*> -> {
            val a = JSONArray()
            for (x in v) a.put(toJson(x))
            a
        }
        else -> v
    }

    /**
     * Only flat, plain values travel (as in the widget): text (cut to 500 characters), finite numbers, true/false and
     * null. Dates become ISO 8601 text. Nested maps, lists and objects are dropped.
     */
    fun flat(map: Map<String, Any?>?): LinkedHashMap<String, Any?> {
        val out = LinkedHashMap<String, Any?>()
        if (map == null) return out
        for ((k, v0) in map) {
            val v = if (v0 is Date) iso(v0) else v0
            when (v) {
                null -> out[k] = null
                is String -> out[k] = if (v.length > 500) v.substring(0, 500) else v
                is Boolean -> out[k] = v
                is Int, is Long, is Short, is Byte -> out[k] = (v as Number).toLong()
                is Number -> {
                    val d = v.toDouble()
                    if (!d.isNaN() && !d.isInfinite()) out[k] = d
                }
                else -> { /* dropped */ }
            }
        }
        return out
    }

    fun obj(map: Map<String, Any?>?): JSONObject {
        val o = JSONObject()
        if (map != null) for ((k, v) in map) o.put(k, v ?: JSONObject.NULL)
        return o
    }

    fun iso(d: Date): String {
        val f = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        f.timeZone = TimeZone.getTimeZone("UTC")
        return f.format(d)
    }

    /** JavaScript's String(x) for the values a survey uses: 5.0 prints as "5". */
    fun jsString(v: Any?): String = when (v) {
        null -> ""
        is Double -> if (v == Math.floor(v) && !v.isInfinite() && Math.abs(v) < 1e15) v.toLong().toString() else v.toString()
        is Float -> jsString(v.toDouble())
        is Number -> {
            val d = v.toDouble()
            if (d == Math.floor(d) && Math.abs(d) < 1e15) d.toLong().toString() else d.toString()
        }
        else -> v.toString()
    }
}
