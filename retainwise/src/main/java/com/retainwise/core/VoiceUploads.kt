package com.retainwise.core

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A voice note the person sent with an answer: the recording (.m4a) and its waveform, up to 64 numbers from 0 to 100. */
class VoiceClip(val file: File, val peaks: List<Int> = emptyList())

/**
 * Sends the recordings of voice notes: POST /api/v1/responses/voice, the same endpoint and rules as the widget
 * (docs/SDK.md, Voice notes). It has a thread of its own ([scheduler]), so a slow upload never holds up an answer or a
 * survey check. Every method only queues work on that thread.
 *
 * A recording waits for its answer to be saved: the reply carries a token for it. Then it is sent, and tried again
 * after 3, 15 and 60 seconds, then every 5 minutes, when the app opens and when the network returns, until the token
 * runs out (an hour). The file is deleted once the server has it, has refused it, or the time is up; the text answer
 * stays either way.
 */
class VoiceUploads(
    private val config: Config,
    private val store: KeyValueStore,
    http: HttpTransport,
    private val scheduler: Scheduler,
    /** The recorder writes here too: a folder of its own in the app's cache. */
    private val directory: File,
    private val logger: Logger,
    private val clock: Clock = Clock { System.currentTimeMillis() },
) {
    private class Item(
        val response: String,
        val question: String,
        /** The file's name in [directory]. */
        val file: String,
        val peaks: List<Int>,
        val createdAt: Long,
        val host: String,
        val key: String,
        var token: String? = null,
        var tokenAt: Long = 0L,
    )

    private val api = ApiClient(config, http)
    private val items = ArrayList<Item>()
    private var retry: Cancelable? = null
    private var failures = 0

    /** False once the server has said it takes no recordings: people type instead, until the app starts again. */
    @Volatile
    var takesVoice: Boolean = true
        private set

    init {
        // Listed now, before anyone can record: a recording made later is never mistaken for a leftover.
        val before = try {
            directory.listFiles()?.toList() ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
        run("load") {
            load()
            for (f in before) if (f.isFile && items.none { it.file == f.name }) f.delete() // killed while recording or listening: nobody sent it
        }
    }

    /** The person sent this recording. Call before the answer's save. */
    fun add(clip: VoiceClip, response: String, question: String) = run("add") {
        val name = "retainwise-voice-$response-$question.m4a"
        val to = File(directory, name)
        directory.mkdirs()
        if (!clip.file.renameTo(to)) {
            try {
                clip.file.copyTo(to, overwrite = true)
            } finally {
                clip.file.delete()
            }
        }
        items.removeAll { it.file == name }
        items.add(Item(response, question, name, clip.peaks.take(64).map { Math.max(0, Math.min(100, it)) }, clock.now(), config.apiHost, config.key))
        save()
    }

    /**
     * The server took a save, or refused it for good. Its reply has a token for each recording it takes. A save from an
     * earlier question says nothing about a later one's recording, so only the questions in this body count.
     */
    fun answered(response: String, answers: JSONObject?, result: ApiResult) = run("answered") {
        if (items.isEmpty()) return@run
        val saved = result is ApiResult.Ok
        val tokens = (result as? ApiResult.Ok)?.json?.optJSONObject("voice")
        for (item in items.filter { it.response == response && answers?.has(it.question) == true }) {
            val token = Json.str(tokens, item.question)
            if (token != null) {
                item.token = token
                item.tokenAt = clock.now()
            } else {
                if (saved) takesVoice = false // the answer is saved, but this server takes no recordings
                drop(item, if (saved) "the server takes no recordings" else "its answer was refused")
            }
        }
        if (saved) {
            save()
            send()
        }
    }

    /** Send what is waiting: at launch, when the app returns and when the network is back. */
    fun flush() = run("flush") { send() }

    // ------------------------------------------------------------------ on the voice thread

    private fun send() {
        val now = clock.now()
        for (item in items.toList()) {
            // Without a token it goes with its answer, which is kept for a week.
            if (if (item.token != null) now - item.tokenAt > TOKEN_LIFE_MS else now - item.createdAt > Outbox.MAX_AGE_MS) drop(item, "too old")
        }
        // Only to the host and key in use now: never to another region's host.
        for (item in items.filter { it.token != null && it.host == config.apiHost && it.key == config.key }) {
            val f = File(directory, item.file)
            val bytes = try {
                if (f.length() in 1..MAX_BYTES) f.readBytes() else null
            } catch (e: Exception) {
                null
            }
            if (bytes == null) {
                drop(item, "the file is missing or too big")
                continue
            }
            val r = api.upload("responses/voice?response=${item.response}&question=${item.question}&token=${item.token}&peaks=${item.peaks.joinToString(",")}", "audio/mp4", bytes)
            if (r is ApiResult.Ok) {
                failures = 0
                drop(item, "sent")
                continue
            }
            val status = (r as ApiResult.Failed).status
            if (r.retryable || status == 429) {
                retryLater("$status ${r.code ?: ""}")
                return
            }
            if (status == 413 || status == 415) takesVoice = false // not a recording this server takes
            drop(item, "refused: $status ${r.code ?: ""}")
        }
        retry?.cancel()
        retry = null
    }

    private fun retryLater(why: String) {
        val delay = DELAYS_MS[Math.min(failures, DELAYS_MS.size - 1)]
        failures++
        log("not sent ($why), trying again in ${delay / 1000}s")
        retry?.cancel()
        retry = scheduler.schedule(delay, Runnable { safely("retry") { send() } })
    }

    private fun drop(item: Item, why: String) {
        File(directory, item.file).delete()
        items.remove(item)
        save()
        log("$why (${item.response})")
    }

    private fun load() {
        val raw = store.get(KEY) ?: return
        val waiting = store.get(Outbox.KEY) ?: ""
        try {
            val a = JSONArray(raw)
            for (i in 0 until a.length()) {
                val o = a.optJSONObject(i) ?: continue
                val response = Json.str(o, "response") ?: continue
                val token = Json.str(o, "token")
                // An answer neither saved nor waiting to be sent (the app was killed at that moment) never gets a token.
                if (token == null && !waiting.contains(response)) continue
                val p = o.optJSONArray("peaks") ?: JSONArray()
                items.add(Item(response, Json.str(o, "question") ?: continue, Json.str(o, "file") ?: continue, (0 until p.length()).map { p.optInt(it) },
                    o.optLong("at"), Json.str(o, "host") ?: "", Json.str(o, "key") ?: "", token, o.optLong("token_at")))
            }
        } catch (e: Exception) {
            items.clear()
        }
        save()
    }

    private fun save() {
        if (items.isEmpty()) {
            store.put(KEY, null)
            return
        }
        val a = JSONArray()
        for (e in items) {
            val o = JSONObject().put("response", e.response).put("question", e.question).put("file", e.file).put("peaks", JSONArray(e.peaks))
                .put("at", e.createdAt).put("host", e.host).put("key", e.key)
            if (e.token != null) o.put("token", e.token).put("token_at", e.tokenAt)
            a.put(o)
        }
        store.put(KEY, a.toString())
    }

    private fun run(name: String, block: () -> Unit) = scheduler.execute(Runnable { safely(name, block) })

    private inline fun safely(name: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            logger.debug("voice note: $name failed", t)
        }
    }

    private fun log(message: String) {
        if (config.debug) logger.debug("voice note: $message", null)
    }

    companion object {
        const val KEY = "retainwise_voice"
        const val MAX_BYTES = 990_000L
        /** The server's tokens live an hour. */
        const val TOKEN_LIFE_MS = 60L * 60L * 1000L
        /** Milliseconds before each new try; the last one repeats. */
        val DELAYS_MS = longArrayOf(3_000L, 15_000L, 60_000L, 300_000L)
    }
}
