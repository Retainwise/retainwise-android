package com.retainwise.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Collections

/**
 * A voice note against a running retainwise server, with the real HTTP layer and threads. Skipped unless RETAINWISE_LIVE=1:
 *
 *     RETAINWISE_LIVE=1 RETAINWISE_KEY=pk_test_... RETAINWISE_API=http://127.0.0.1:8351 RETAINWISE_VOICE_FILE=<an .m4a> \
 *       RETAINWISE_MOBILE_SURVEY=<key of a survey for mobile apps: a score, then an open question that takes voice notes> \
 *       ./gradlew :retainwise:testReleaseUnitTest --tests '*LiveTest*'
 */
class LiveTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun env(name: String): String = System.getenv(name) ?: ""

    private fun until(what: String, ready: () -> Boolean) {
        val end = System.currentTimeMillis() + 15_000
        while (!ready()) {
            assertTrue("timed out waiting for $what", System.currentTimeMillis() < end)
            Thread.sleep(50)
        }
    }

    @Test
    fun aVoiceNoteReachesTheServer() {
        assumeTrue(env("RETAINWISE_LIVE") == "1" && env("RETAINWISE_VOICE_FILE").isNotEmpty())
        val lines = Collections.synchronizedList(ArrayList<String>())
        val logger = object : Logger {
            override fun debug(message: String, error: Throwable?) {
                lines.add(message + (error?.let { " $it" } ?: ""))
            }

            override fun warn(message: String) {
                lines.add(message)
            }
        }
        val config = Config(env("RETAINWISE_KEY"), env("RETAINWISE_API"), debug = true)
        val store = MemoryStore()
        val http = UrlConnectionTransport()
        val presenter = FakePresenter()
        val folder = File(tmp.root, "retainwise-voice")
        folder.mkdirs()
        val engine = Engine(config, store, http, ExecutorScheduler(), FakeDevice(), presenter, {}, logger,
            voice = VoiceUploads(config, store, http, ExecutorScheduler("retainwise-voice"), folder, logger))
        engine.identify("android_live_voice_" + System.currentTimeMillis(), mapOf("name" to "Dana Reyes"), null)
        engine.show(env("RETAINWISE_MOBILE_SURVEY"), true)
        until("the survey") { presenter.presented.isNotEmpty() }
        val s = presenter.presented.first()
        s.markShown()
        s.answer(0, 4)
        assertTrue(s.takesVoice(1))
        val clip = File(folder, "retainwise-voice-live.m4a")
        File(env("RETAINWISE_VOICE_FILE")).copyTo(clip)
        s.answer(1, VoiceText.answer("Too slow", 6.0), VoiceClip(clip, listOf(10, 60, 100, 40)))
        s.answer(2, "That is all")
        until("the upload: $lines") { lines.any { it.startsWith("voice note: sent") } }
        until("the file to go") { folder.list()!!.isEmpty() }
        assertEquals(null, store.get(VoiceUploads.KEY))
    }
}
