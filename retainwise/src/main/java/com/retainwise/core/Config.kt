package com.retainwise.core

/** Settings fixed at configure time. Pure Kotlin: no Android types, so the core runs in plain JVM tests. */
class Config(
    val key: String,
    val apiHost: String,
    val debug: Boolean = false,
    val locale: String? = null,
    val client: String = CLIENT,
) {
    companion object {
        const val VERSION = "0.1.0"
        const val CLIENT = "android/$VERSION"
        const val DEFAULT_HOST = "https://api.retainwise.io"

        private val KEY_RE = Regex("^pk_(live|test)_\\w+$")
        private val HTTPS_RE = Regex("^https://[A-Za-z0-9.-]+(:\\d{1,5})?(/[^\\s?#]*)?$")
        // Plain http only for a developer's own machine (emulator 10.0.2.2, localhost, a LAN address).
        private val DEV_RE = Regex(
            "^http://(localhost|127\\.0\\.0\\.1|10\\.0\\.2\\.2|192\\.168\\.\\d{1,3}\\.\\d{1,3}|10\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3})(:\\d{1,5})?(/[^\\s?#]*)?$"
        )

        /** The publishable key (pk_live_… or pk_test_…). Secret keys never belong in an app. */
        fun validKey(key: String?): Boolean = key != null && KEY_RE.matches(key)

        /** The API host without a trailing slash, or null when it is not an https address. Null in, the US host out. */
        fun cleanHost(host: String?): String? {
            val h = (host ?: DEFAULT_HOST).trim().trimEnd('/')
            if (h.isEmpty()) return DEFAULT_HOST
            return if (HTTPS_RE.matches(h) || DEV_RE.matches(h)) h else null
        }
    }
}

/** Where the core writes its diagnostics. [debug] lines are shown only when the app turns `debug` on. */
interface Logger {
    fun debug(message: String, error: Throwable? = null)
    fun warn(message: String)
}

fun interface Clock {
    fun now(): Long
}

/** Facts about the device sent with each eligibility check (docs/SDK.md, Server changes for mobile). */
interface DeviceInfo {
    /** The app's own version name, e.g. "4.2.0". */
    val appVersion: String?
    /** The OS version, e.g. "14". */
    val osVersion: String?
    /** "phone" or "tablet". */
    val device: String
    /** The person's preferred languages as BCP 47 tags, most preferred first. */
    val languages: List<String>
}
