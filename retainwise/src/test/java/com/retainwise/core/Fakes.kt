package com.retainwise.core

import com.retainwise.RetainwiseEvent
import org.json.JSONObject
import java.io.File
import java.io.IOException

/** Records every request; answers from a script per path (default 200 {}). */
class FakeHttp : HttpTransport {
    class Request(val url: String, val headers: Map<String, String>, val raw: ByteArray) {
        val path: String get() = url.substringAfter("/api/v1/").substringBefore('?')
        /** What follows the ? (a voice note's facts). */
        val query: Map<String, String> get() = url.substringAfter('?', "").split('&').filter { it.contains('=') }.associate { it.substringBefore('=') to it.substringAfter('=') }
        val body: JSONObject = if (headers["Content-Type"] == "application/json") JSONObject(String(raw)) else JSONObject()
    }

    val requests = ArrayList<Request>()
    private val scripted = HashMap<String, ArrayDeque<() -> HttpResponse>>()
    /** When set, every request fails as if offline. */
    var offline = false

    fun reply(path: String, status: Int, body: String = "{}") {
        scripted.getOrPut(path) { ArrayDeque() }.addLast { HttpResponse(status, body) }
    }

    fun fail(path: String) {
        scripted.getOrPut(path) { ArrayDeque() }.addLast { throw IOException("offline") }
    }

    fun paths(): List<String> = requests.map { it.path }

    fun bodies(path: String): List<JSONObject> = requests.filter { it.path == path }.map { it.body }

    override fun post(url: String, headers: Map<String, String>, body: ByteArray, timeoutMs: Int): HttpResponse {
        val r = Request(url, headers, body)
        requests.add(r)
        if (offline) throw IOException("offline")
        val next = scripted[r.path]?.removeFirstOrNull() ?: return HttpResponse(200, "{}")
        return next()
    }
}

/** A deterministic queue: tasks run only when the test says so; delayed ones when virtual time passes. */
class ManualScheduler : Scheduler {
    private class Timed(val at: Long, val seq: Long, val task: Runnable) {
        var cancelled = false
    }

    var now = 0L
        private set
    private var seq = 0L
    private val queue = ArrayList<Timed>()

    override fun execute(task: Runnable) {
        queue.add(Timed(now, seq++, task))
    }

    override fun schedule(delayMs: Long, task: Runnable): Cancelable {
        val t = Timed(now + Math.max(0L, delayMs), seq++, task)
        queue.add(t)
        return Cancelable { t.cancelled = true }
    }

    /** Runs everything due now (including tasks queued while running), in order. */
    fun runAll() {
        while (true) {
            val next = queue.filter { it.at <= now }.minWithOrNull(compareBy<Timed>({ it.at }, { it.seq })) ?: return
            queue.remove(next)
            if (!next.cancelled) next.task.run()
        }
    }

    fun advance(ms: Long) {
        val end = now + ms
        while (true) {
            runAll()
            val next = queue.filter { it.at <= end && !it.cancelled }.minByOrNull { it.at } ?: break
            now = next.at
        }
        now = end
        runAll()
    }

    fun pendingTimers(): Int = queue.count { !it.cancelled && it.at > now }
}

class FakePresenter : Presenter {
    val presented = ArrayList<SurveySession>()
    val dismissed = ArrayList<SurveySession>()
    override fun present(session: SurveySession) {
        presented.add(session)
    }

    override fun dismiss(session: SurveySession) {
        dismissed.add(session)
    }
}

class FakeDevice(
    override val appVersion: String? = "4.2.0",
    override val osVersion: String? = "14",
    override val device: String = "phone",
    override val languages: List<String> = listOf("en-GB", "fr"),
) : DeviceInfo

class QuietLogger : Logger {
    val warnings = ArrayList<String>()
    override fun debug(message: String, error: Throwable?) {
        if (error != null) throw AssertionError(message, error) // a failure inside a command is a test failure
    }

    override fun warn(message: String) {
        warnings.add(message)
    }
}

/** An engine wired to fakes. */
class Harness(val store: KeyValueStore = MemoryStore(), val http: FakeHttp = FakeHttp(), var clock: Long = 1_700_000_000_000L, recordings: File? = null) {
    val scheduler = ManualScheduler()
    val presenter = FakePresenter()
    val events = ArrayList<RetainwiseEvent>()
    val logger = QuietLogger()
    private val config = Config("pk_test_abc123", "https://api.retainwise.io")
    /** Its own queue, like its own thread in an app: it moves only when the test says so. */
    val voiceThread = ManualScheduler()
    val voice = recordings?.let { VoiceUploads(config, store, http, voiceThread, it, logger, Clock { clock + voiceThread.now }) }
    val engine = Engine(
        config = config,
        store = store,
        http = http,
        scheduler = scheduler,
        device = FakeDevice(),
        presenter = presenter,
        emit = { events.add(it) },
        logger = logger,
        clock = Clock { clock + scheduler.now },
        voice = voice,
    )

    init {
        voiceThread.runAll()
        scheduler.runAll()
    }

    fun run() = scheduler.runAll()

    fun eventTypes(): List<RetainwiseEvent.Type> = events.map { it.type }
}
