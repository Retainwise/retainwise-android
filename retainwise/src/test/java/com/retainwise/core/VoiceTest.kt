package com.retainwise.core

import org.json.JSONArray
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

/** Voice notes: the recording follows its answer to the server, never holds anything up, and never stays on the phone. */
class VoiceTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val label = "Voice note (0:12)"
    private val folder: File get() = File(tmp.root, "retainwise-voice")
    private val files: List<String> get() = tmp.root.walk().filter { it.isFile }.map { it.name }.toList()
    private val survey = Fixtures.nps().replace("\"text\": \"Why?\"", "\"text\": \"Why?\", \"voice\": true")

    private fun recording(text: String = "sound"): VoiceClip {
        folder.mkdirs()
        val f = File(folder, "retainwise-voice-" + System.nanoTime() + ".m4a")
        f.writeText("0000ftypmp42 $text")
        return VoiceClip(f, listOf(0, 50, 100, 300, -4))
    }

    private fun shown(h: Harness): SurveySession {
        h.http.reply("surveys/eligible", 200, Fixtures.eligible(survey))
        h.engine.start()
        h.run()
        val s = h.presenter.presented.last()
        s.markShown()
        h.run()
        return s
    }

    private fun token(vararg questions: String) = "{\"voice\":{" + questions.joinToString(",") { "\"$it\":\"1700000000.tok_en-\"" } + "}}"

    private fun Harness.uploads() = http.requests.filter { it.path == "responses/voice" }
    private fun kept(store: KeyValueStore) = JSONArray(store.get(VoiceUploads.KEY) ?: "[]").length()

    @Test
    fun theRecordingFollowsItsSavedAnswer() {
        val h = Harness(recordings = folder)
        val s = shown(h)
        assertTrue(s.takesVoice(1))
        assertFalse(s.takesVoice(0)) // the score has no voice
        s.answer(0, 4)
        h.run()
        h.http.reply("responses", 200, token("why"))
        s.answer(1, label, recording("hello"))
        h.voiceThread.runAll()
        assertTrue(h.uploads().isEmpty()) // never before the answer is saved
        h.run()
        h.voiceThread.runAll()
        val u = h.uploads().single()
        assertEquals(mapOf("response" to s.responseId, "question" to "why", "token" to "1700000000.tok_en-", "peaks" to "0,50,100,100,0"), u.query)
        assertEquals("audio/mp4", u.headers["Content-Type"])
        assertEquals("pk_test_abc123", u.headers["X-Retainwise-Key"])
        assertEquals("android/0.2.0", u.headers["X-Retainwise-Client"])
        assertEquals("0000ftypmp42 hello", String(u.raw))
        assertEquals(emptyList<String>(), files)
        assertNull(h.store.get(VoiceUploads.KEY))
    }

    /** The upload has its own thread: answers and checks go on while it hasn't moved, and after the survey is closed. */
    @Test
    fun anUploadHoldsNothingUp() {
        val h = Harness(recordings = folder)
        val s = shown(h)
        h.http.reply("responses", 200, token("why"))
        s.answer(1, label, recording())
        s.answer(2, true)
        s.close(true)
        h.engine.track("went_on", null)
        h.run()
        assertEquals(2, h.http.bodies("responses").size)
        assertTrue(h.http.paths().contains("track"))
        assertTrue(h.uploads().isEmpty())
        h.voiceThread.runAll()
        assertEquals(1, h.uploads().size)
        assertEquals(emptyList<String>(), files)
    }

    @Test
    fun offlineTheRecordingWaitsForItsAnswerEvenAcrossLaunches() {
        val store = MemoryStore()
        val http = FakeHttp()
        val first = Harness(store, http, recordings = folder)
        val s = shown(first)
        http.offline = true
        s.answer(0, 4)
        s.answer(1, label, recording())
        first.run()
        first.voiceThread.runAll()
        assertTrue(first.uploads().isEmpty())
        assertEquals(1, files.size)

        http.offline = false
        val second = Harness(store, http, recordings = folder) // the app was killed and opened again
        assertEquals(1, files.size)
        http.reply("responses", 200, token("why"))
        second.engine.start()
        second.run()
        second.voiceThread.runAll()
        assertEquals(s.responseId, second.uploads().single().query["response"])
        assertEquals(emptyList<String>(), files)
        assertEquals(0, kept(store))
    }

    /** The reply to an earlier question's save has no token for this one: that is not a refusal. */
    @Test
    fun anEarlierSaveStillOnItsWayDoesNotDropTheRecording() {
        val h = Harness(recordings = folder)
        val s = shown(h)
        h.http.reply("responses", 200, "{}")
        h.http.reply("responses", 200, token("why"))
        s.answer(0, 4)
        s.answer(1, label, recording()) // both saves are still queued
        h.voiceThread.runAll()
        h.run()
        h.voiceThread.runAll()
        assertEquals(1, h.uploads().size)
        assertTrue(s.takesVoice(1))
    }

    @Test
    fun aFailedUploadIsTriedAgainWithBackoffAndThenSent() {
        val h = Harness(recordings = folder)
        val s = shown(h)
        h.http.reply("responses", 200, token("why"))
        h.http.fail("responses/voice")
        h.http.reply("responses/voice", 503)
        h.http.reply("responses/voice", 429)
        s.answer(1, label, recording())
        h.run()
        h.voiceThread.runAll()
        assertEquals(1, h.uploads().size)
        assertNull(h.store.get(Outbox.KEY)) // the answer itself is safe
        h.voiceThread.advance(2_999)
        assertEquals(1, h.uploads().size)
        h.voiceThread.advance(1)
        assertEquals(2, h.uploads().size)
        h.voiceThread.advance(15_000)
        assertEquals(3, h.uploads().size)
        assertEquals(1, files.size)
        h.voiceThread.advance(60_000) // the default reply is 200
        assertEquals(4, h.uploads().size)
        assertEquals(emptyList<String>(), files)
        assertEquals(0, h.voiceThread.pendingTimers())
    }

    @Test
    fun theNetworkComingBackSendsItAtOnce() {
        val h = Harness(recordings = folder)
        val s = shown(h)
        h.http.reply("responses", 200, token("why"))
        h.http.fail("responses/voice")
        s.answer(1, label, recording())
        h.run()
        h.voiceThread.runAll()
        h.engine.onNetworkAvailable()
        h.run()
        h.voiceThread.runAll()
        assertEquals(2, h.uploads().size)
        assertEquals(emptyList<String>(), files)
    }

    @Test
    fun afterAnHourItGivesUpAndDeletesTheRecording() {
        val h = Harness(recordings = folder)
        val s = shown(h)
        h.http.reply("responses", 200, token("why"))
        s.answer(1, label, recording())
        h.run()
        repeat(100) { h.http.reply("responses/voice", 503) }
        h.voiceThread.advance(VoiceUploads.TOKEN_LIFE_MS + 300_000)
        assertEquals(emptyList<String>(), files)
        assertEquals(0, kept(h.store))
        assertEquals(0, h.voiceThread.pendingTimers())
        assertEquals(15, h.uploads().size) // at once, after 3, 15 and 60 s, then every 5 minutes
    }

    @Test
    fun aRefusedRecordingIsDeletedAndNotRetried() {
        for ((status, stillOffered) in listOf(403 to true, 409 to true, 413 to false, 415 to false)) {
            val h = Harness(recordings = folder)
            val s = shown(h)
            h.http.reply("responses", 200, token("why"))
            h.http.reply("responses/voice", status)
            s.answer(1, label, recording())
            h.run()
            h.voiceThread.runAll()
            h.voiceThread.advance(600_000)
            assertEquals(1, h.uploads().size)
            assertEquals(emptyList<String>(), files)
            assertEquals(stillOffered, s.takesVoice(1))
        }
    }

    /** No token in the reply: the server isn't set up for recordings. People type from then on. */
    @Test
    fun aServerThatTakesNoRecordingsTurnsTheButtonOff() {
        val h = Harness(recordings = folder)
        val s = shown(h)
        s.answer(0, 4)
        h.run()
        h.voiceThread.runAll()
        assertTrue(s.takesVoice(1))
        s.answer(1, label, recording()) // the default reply has no tokens
        h.run()
        h.voiceThread.runAll()
        assertTrue(h.uploads().isEmpty())
        assertEquals(emptyList<String>(), files)
        assertFalse(s.takesVoice(1))
    }

    @Test
    fun aRefusedAnswerTakesItsRecordingWithIt() {
        val h = Harness(recordings = folder)
        val s = shown(h)
        h.http.reply("responses", 422)
        s.answer(1, label, recording())
        h.run()
        h.voiceThread.runAll()
        assertTrue(h.uploads().isEmpty())
        assertEquals(emptyList<String>(), files)
        assertTrue(s.takesVoice(1)) // says nothing about voice
    }

    @Test
    fun anAnswerAfterClosingDeletesItsRecording() {
        val h = Harness(recordings = folder)
        val s = shown(h)
        s.close(false)
        assertEquals(-1, s.answer(1, label, recording()))
        assertEquals(emptyList<String>(), files)
    }

    /** Killed while recording, or while the answer was on its way: nothing can send those, so they go at the next launch. */
    @Test
    fun leftoversGoAtTheNextLaunch() {
        folder.mkdirs()
        File(folder, "retainwise-voice-abandoned.m4a").writeText("x")
        File(folder, "retainwise-voice-lost.m4a").writeText("x")
        val store = MemoryStore()
        store.put(VoiceUploads.KEY, "[{\"response\":\"lost\",\"question\":\"q\",\"file\":\"retainwise-voice-lost.m4a\",\"at\":1700000000000}]")
        Harness(store, recordings = folder)
        assertEquals(emptyList<String>(), files)
        assertEquals(0, kept(store))
    }

    @Test
    fun aPlaceholderNeverPromisesAVoiceNoteThatCantBeLeft() {
        val own = "Type, or record a voice note"
        assertEquals(own, VoiceText.placeholder(own, true, "Type your answer"))
        assertEquals("Type your answer", VoiceText.placeholder(own, false, "Type your answer"))
        assertEquals("A sentence or two", VoiceText.placeholder("A sentence or two", false, "Type your answer"))
        assertEquals("Type your answer", VoiceText.placeholder(null, true, "Type your answer"))
    }

    /** The real HTTP layer sends the bytes as they are, not as text. */
    @Test
    fun theTransportSendsBytesUnchanged() {
        val sound = ByteArray(70_000) { (it * 31).toByte() }
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
            var got = ByteArray(0)
            val t = thread {
                server.accept().use { c ->
                    val input = c.getInputStream()
                    val head = StringBuilder()
                    while (!head.endsWith("\r\n\r\n")) head.append(input.read().toChar())
                    val n = Regex("(?i)content-length: (\\d+)").find(head)!!.groupValues[1].toInt()
                    got = input.readNBytes(n)
                    c.getOutputStream().write("HTTP/1.1 201 Created\r\nContent-Length: 2\r\nConnection: close\r\n\r\n{}".toByteArray())
                }
            }
            val config = Config("pk_test_abc123", "http://127.0.0.1:" + server.localPort)
            assertTrue(ApiClient(config, UrlConnectionTransport()).upload("responses/voice?response=x", "audio/mp4", sound) is ApiResult.Ok)
            t.join(5_000)
            assertArrayEquals(sound, got)
        }
    }
}
