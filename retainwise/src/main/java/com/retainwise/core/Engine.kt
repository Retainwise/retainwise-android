package com.retainwise.core

import com.retainwise.RetainwiseEvent
import org.json.JSONArray
import org.json.JSONObject

/**
 * The SDK's logic, free of Android: commands, the serial queue, ids, eligibility, displays, answers, dismissals and
 * offline retry. Every public method only queues work on [scheduler] (one thread), so calls keep their order and
 * "who is asking" is stamped in that order. Mirrors the widget's `cmds`, `check`, `send` and `show`.
 */
class Engine(
    private val config: Config,
    store: KeyValueStore,
    http: HttpTransport,
    private val scheduler: Scheduler,
    private val device: DeviceInfo,
    private val presenter: Presenter,
    private val emit: (RetainwiseEvent) -> Unit,
    private val logger: Logger,
    clock: Clock = Clock { System.currentTimeMillis() },
    /** Sends the recordings of voice notes. Null: none are taken, and people type. */
    private val voice: VoiceUploads? = null,
) : SessionHost {
    private class Pending(val survey: Survey)
    private class Want(val key: String, val force: Boolean)

    private val visitor = Visitor(store, clock)
    private val outbox = Outbox(store, clock)
    private val api = ApiClient(config, http)

    /** The key belongs to another region: stop sending (as the widget does on 421 wrong_region). */
    private var off = false
    private var screen: String? = null
    /** A survey waiting for its delay ([Pending]) or the one on screen ([SurveySession]). */
    private var current: Any? = null
    private var showTimer: Cancelable? = null
    private var recheck: Cancelable? = null
    private var retry: Cancelable? = null
    private var failures = 0

    init {
        enqueue("load") {
            visitor.load()
            outbox.load()
        }
    }

    // ------------------------------------------------------------------ commands

    /** After configure and the calls queued before it: send kept answers and check for a survey. */
    fun start() = enqueue("start") {
        flushOutbox()
        voice?.flush()
        check(null, null, null)
    }

    fun identify(userId: String?, traits: Map<String, Any?>?, userHash: String?) = enqueue("identify") {
        val t = Json.flat(traits)
        visitor.traits = t
        val body = JSONObject()
        val attrs = JSONObject()
        for ((k, v) in t) {
            when (k) {
                "id", "user_id", "user_hash", "userHash" -> {}
                "email", "name" -> if (v is String && v.isNotEmpty()) body.put(k, v)
                else -> attrs.put(k, v ?: JSONObject.NULL)
            }
        }
        body.put("attributes", attrs)
        val hash = userHash ?: (t["user_hash"] as? String) ?: (t["userHash"] as? String)
        if (!userId.isNullOrEmpty()) visitor.identify(userId, hash)
        send("identify", body)
    }

    fun track(name: String?, properties: Map<String, Any?>?) = enqueue("track") {
        if (name.isNullOrEmpty()) return@enqueue
        val p = Json.flat(properties)
        send("track", JSONObject().put("event", name).put("properties", Json.obj(p)))
        check(name, p, null)
    }

    /** The app's screen name: remembered for later checks (screen rules), then a check, like a page view. */
    fun screen(name: String?) = enqueue("screen") {
        val n = name?.trim()?.take(200)
        if (n.isNullOrEmpty()) return@enqueue
        screen = n
        check(null, null, null)
    }

    fun group(id: String?, traits: Map<String, Any?>?) = enqueue("group") {
        if (id.isNullOrEmpty()) return@enqueue
        val t = Json.flat(traits)
        t.remove("id")
        send("group", JSONObject().put("account_id", id.take(128)).put("traits", Json.obj(t)))
    }

    /** null leaves a value unchanged; "" clears it. */
    fun set(language: String?, country: String?) = enqueue("set") { visitor.set(language, country) }

    /** Open a survey from code: its trigger and delay are skipped; force skips every rule (test keys only). */
    fun show(key: String?, force: Boolean) = enqueue("show") {
        if (key.isNullOrEmpty() || current != null) return@enqueue
        check(null, null, Want(key.take(64), force))
    }

    /** Close the survey on screen without counting it as dismissed by the person. */
    fun close() = enqueue("close") { closeCurrent(true) }

    /** Log out: close the survey (counted as dismissed), forget the user and start a new anonymous id. */
    fun reset() = enqueue("reset") {
        closeCurrent(false)
        recheck?.cancel()
        recheck = null
        visitor.reset()
    }

    /** The app came back to the foreground: like a page load, send kept answers and check again. */
    fun onForeground() = enqueue("foreground") {
        flushOutbox()
        voice?.flush()
        check(null, null, null)
    }

    /** The network is back: retry kept answers now instead of waiting for the backoff. */
    fun onNetworkAvailable() = enqueue("network") {
        voice?.flush()
        if (outbox.isEmpty()) return@enqueue
        retry?.cancel()
        retry = null
        flushOutbox()
    }

    // ------------------------------------------------------------------ eligibility

    private fun check(event: String?, props: Map<String, Any?>?, want: Want?) {
        if (off) return
        val body = JSONObject()
        val langs = device.languages.filter { LANG_RE.matches(it) }
        val chosen = visitor.language ?: config.locale?.takeIf { LANG_RE.matches(it) } ?: langs.firstOrNull() ?: "en"
        body.put("locale", chosen.take(16))
        body.put("languages", JSONArray(if (visitor.language != null) listOf(visitor.language) else langs.take(5)))
        visitor.country?.let { body.put("country", it) }
        body.put("session_age", visitor.sessionAge())
        body.put("first_seen_age", visitor.firstSeenAge())
        if (event != null) {
            body.put("event", event)
            body.put("properties", Json.obj(props))
        }
        if (want != null) {
            body.put("show", want.key)
            if (want.force) body.put("force", true)
        }
        stamp(body)
        val r = post("surveys/eligible", body) as? ApiResult.Ok ?: return
        val j = r.json
        j.optJSONObject("debug")?.let { log("eligible: $it") }
        // A survey waiting for its delay: ask again when it's due.
        recheck?.cancel()
        recheck = null
        val survey = j.optJSONObject("survey")
        val again = j.optLong("recheck_in", 0L)
        if (survey == null && again in 1..3600) {
            recheck = scheduler.schedule(again * 1000L + 250L, Runnable { safely("recheck") { check(null, null, null) } })
        }
        if (survey == null || current != null) return
        val parsed = SurveyParser.parse(survey)
        if (parsed == null) {
            log("eligible: could not read the survey")
            return
        }
        val pending = Pending(parsed)
        current = pending
        showTimer = scheduler.schedule(parsed.delayMs, Runnable {
            safely("show") { if (current === pending) present(parsed) }
        })
    }

    private fun present(survey: Survey) {
        showTimer = null
        val session = SurveySession(survey, this, LinkedHashMap(visitor.traits))
        current = session
        if (session.firstStep() < 0) { // nothing applies to this person: close at once, nothing to report
            session.markClosed()
            current = null
            return
        }
        presenter.present(session)
    }

    private fun closeCurrent(finished: Boolean) {
        val c = current
        if (c is SurveySession) {
            if (c.markClosed()) endSession(c, finished)
        } else if (c is Pending) {
            showTimer?.cancel()
            showTimer = null
        }
        current = null
    }

    private fun endSession(s: SurveySession, finished: Boolean) {
        presenter.dismiss(s)
        if (!finished && !s.done && s.displayed) send("displays/dismiss", JSONObject().put("id", s.displayId))
        emit(RetainwiseEvent(RetainwiseEvent.Type.CLOSED, s.survey.id, completed = s.done))
        if (current === s) current = null
    }

    // ------------------------------------------------------------------ SessionHost (called from the UI thread)

    override fun shown(session: SurveySession) = enqueue("display") {
        // It was on screen, so it counts even if the person closed it before this ran: the dismissal queued after
        // this one needs `displayed` to report it.
        session.displayed = true
        val body = JSONObject().put("id", session.displayId).put("survey_id", session.survey.id).put("version", session.survey.version)
        sendKept("displays", body, "d:" + session.displayId, null, null, null)
        emit(RetainwiseEvent(RetainwiseEvent.Type.SHOWN, session.survey.id))
    }

    override fun save(session: SurveySession, answers: JSONObject, completed: Boolean) = enqueue("answer") {
        val s = session.survey
        val body = JSONObject()
            .put("id", session.responseId)
            .put("survey_id", s.id)
            .put("version", s.version)
            .put("display_id", session.displayId)
            .put("answers", answers)
            .put("completed", completed)
            .put("locale", s.locale)
        sendKept("responses", body, "r:" + session.responseId, if (completed) "completed" else "answered", s.id, session.responseId)
    }

    override fun voice(session: SurveySession, question: String, clip: VoiceClip) {
        if (voice != null) voice.add(clip, session.responseId, question) else clip.file.delete()
    }

    override val takesVoice: Boolean get() = voice?.takesVoice ?: false

    override fun thanks(session: SurveySession) {
        emitSafely(RetainwiseEvent(RetainwiseEvent.Type.THANKS, session.survey.id))
    }

    override fun closed(session: SurveySession, finished: Boolean) = enqueue("closed") { endSession(session, finished) }

    // ------------------------------------------------------------------ network

    /** Fire and forget (identify, track, group, dismiss). */
    private fun send(path: String, body: JSONObject) {
        if (off) return
        stamp(body)
        post(path, body)
    }

    /** Displays and answers: kept and retried when the network fails or the server has a 5xx, in order. */
    private fun sendKept(path: String, body: JSONObject, key: String, event: String?, surveyId: String?, responseId: String?) {
        if (off) return
        stamp(body)
        // Behind older kept items (or waiting out a backoff): join the line so order is kept.
        if (retry != null || !flushOutbox()) {
            outbox.put(key, path, body, event, surveyId, responseId)
            scheduleRetry()
            return
        }
        val r = post(path, body)
        if (r is ApiResult.Ok) {
            delivered(event, surveyId, responseId)
        } else if (r is ApiResult.Failed && r.retryable && !off) {
            outbox.put(key, path, body, event, surveyId, responseId)
            scheduleRetry()
            return
        }
        settled(responseId, body, r)
    }

    /** Sends kept items oldest first. Returns true when nothing is left. Stops at the first network failure. */
    private fun flushOutbox(): Boolean {
        outbox.dropExpired()
        while (!off) {
            val e = outbox.first() ?: break
            val body = try {
                JSONObject(e.body)
            } catch (x: Exception) {
                outbox.remove(e.key)
                continue
            }
            val r = post(e.path, body)
            if (r is ApiResult.Failed && r.retryable) {
                scheduleRetry()
                return false
            }
            outbox.remove(e.key) // delivered, or a 4xx that would fail again: never retried
            if (r is ApiResult.Ok) delivered(e.event, e.surveyId, e.responseId)
            settled(e.responseId, body, r)
        }
        if (outbox.isEmpty()) failures = 0
        return outbox.isEmpty()
    }

    private fun scheduleRetry() {
        if (retry != null || outbox.isEmpty()) return
        failures++
        val delay = Math.min(MAX_BACKOFF_MS, BASE_BACKOFF_MS shl Math.min(failures - 1, 10))
        log("offline: retrying ${outbox.size} kept item(s) in ${delay / 1000}s")
        retry = scheduler.schedule(delay, Runnable {
            safely("retry") {
                retry = null
                flushOutbox()
            }
        })
    }

    /** A save the server took, or refused for good: its voice notes are sent now, or deleted. */
    private fun settled(responseId: String?, body: JSONObject, r: ApiResult) {
        if (responseId != null) voice?.answered(responseId, body.optJSONObject("answers"), r)
    }

    private fun delivered(event: String?, surveyId: String?, responseId: String?) {
        if (surveyId == null) return
        val type = when (event) {
            "completed" -> RetainwiseEvent.Type.COMPLETED
            "answered" -> RetainwiseEvent.Type.ANSWERED
            else -> return
        }
        emit(RetainwiseEvent(type, surveyId, responseId = responseId))
    }

    private fun post(path: String, body: JSONObject): ApiResult {
        val r = api.post(path, body)
        if (r is ApiResult.Failed) {
            log("$path failed: ${r.status} ${r.code ?: ""} ${r.message ?: ""}")
            // The key's workspace is stored in another region (install code pointing at the wrong host): stop sending.
            if (r.status == 421 && r.code == "wrong_region") {
                off = true
                logger.warn(r.message ?: "This key belongs to another data region. Check apiHost.")
            }
        }
        return r
    }

    /**
     * Who is asking and where, stamped when the call is made: the ids, then the app facts the server accepts on every
     * collect call (docs/SDK.md, Server changes for mobile). The display and the answer are labelled from them.
     */
    private fun stamp(body: JSONObject) {
        visitor.stamp(body)
        body.put("platform", "android")
        screen?.let { body.put("screen", it) }
        device.appVersion?.trim()?.takeIf { it.isNotEmpty() }?.let { body.put("app_version", it.take(32)) }
        device.osVersion?.trim()?.takeIf { it.isNotEmpty() }?.let { body.put("os_version", it.take(32)) }
        body.put("device", if (device.device == "tablet") "tablet" else "phone")
    }

    // ------------------------------------------------------------------ plumbing

    private fun enqueue(name: String, block: () -> Unit) {
        scheduler.execute(Runnable { safely(name, block) })
    }

    private inline fun safely(name: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            logger.debug("$name failed", t)
        }
    }

    private fun emitSafely(e: RetainwiseEvent) {
        try {
            emit(e)
        } catch (t: Throwable) {
            logger.debug("listener failed", t)
        }
    }

    private fun log(message: String) {
        if (config.debug) logger.debug(message, null)
    }

    companion object {
        private val LANG_RE = Regex("^[A-Za-z]{2,3}(-[A-Za-z0-9]{2,8})*$")
        const val BASE_BACKOFF_MS = 5_000L
        const val MAX_BACKOFF_MS = 10L * 60L * 1000L
    }
}
