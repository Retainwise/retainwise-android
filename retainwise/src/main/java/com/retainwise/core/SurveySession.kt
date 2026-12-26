package com.retainwise.core

import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean

/** Shows surveys. The Android implementation draws a bottom sheet or centred card; tests record what was asked. */
interface Presenter {
    /** Put the session on screen (from any thread). Call [SurveySession.markShown] once it is visible. */
    fun present(session: SurveySession)

    /** Take the session off screen if it still is (from any thread). Safe to call more than once. */
    fun dismiss(session: SurveySession)
}

/** What a session reports back to the engine. */
interface SessionHost {
    fun shown(session: SurveySession)
    fun save(session: SurveySession, answers: JSONObject, completed: Boolean)
    fun thanks(session: SurveySession)
    fun closed(session: SurveySession, finished: Boolean)

    /** The recording of the voice note in the answer saved next. The host owns the file from here. */
    fun voice(session: SurveySession, question: String, clip: VoiceClip) {
        clip.file.delete()
    }

    /** False when the server takes no recordings: people type instead. */
    val takesVoice: Boolean get() = true
}

/**
 * One survey on screen: its answers, its client-made response and display ids (uuid v4, reused by every retry) and
 * the step it is on. The UI calls it from the main thread; the network work goes to the engine's queue.
 */
class SurveySession(
    val survey: Survey,
    private val host: SessionHost,
    /** Traits from identify at the moment the survey opened, for personal text. */
    val traits: Map<String, Any?>,
) {
    val responseId: String = Ids.uuid()
    val displayId: String = Ids.uuid()
    val strings: Map<String, String> = Strings.resolve(survey.locale, survey.ui)
    private val flow = Flow(survey.questions)
    private val answers = LinkedHashMap<String, Any?>()
    private val closed = AtomicBoolean(false)
    private val shownOnce = AtomicBoolean(false)

    /** True once the last answer was given. */
    @Volatile
    var done: Boolean = false
        private set

    /** True once the display was sent (set by the engine): only then is a dismissal worth reporting. */
    @Volatile
    var displayed: Boolean = false
        internal set

    /** The step on screen, so the survey can come back on the same step after a rotation. -1 before the first. */
    @Volatile
    var index: Int = -1

    val isClosed: Boolean get() = closed.get()
    val steps: Int get() = flow.steps
    val questions: List<Question> get() = survey.questions

    fun string(key: String): String = strings[key] ?: key

    /** Personal text filled from the traits. */
    fun text(s: String?): String = PersonalText.fill(s, traits)

    /** The first step to show, or -1 when nothing applies (the survey closes at once). */
    fun firstStep(): Int = flow.from(0, answers)

    /** "2 of 5", or "" for a one-question survey. */
    fun stepLabel(i: Int): String = if (flow.steps > 1) "${flow.number(i)} ${string("of")} ${flow.steps}" else ""

    /** True when answering step i finishes the survey: its button says Submit instead of Next. */
    fun isLast(i: Int): Boolean = flow.isLast(i, answers)

    fun answer(id: String): Any? = answers[id]

    /** May question i be answered with a voice note? The survey asks for one, and the server takes them. */
    fun takesVoice(i: Int): Boolean = survey.questions[i].voice && host.takesVoice

    /**
     * Records the answer to step i (null, "" or an empty list skips it), saves the whole answer set, and returns
     * the next step, or -1 when the survey should close. [voice] is the recording of a voice note, when the answer
     * has its label ([VoiceText.answer]): it is sent once the answer is saved, never before, then deleted.
     */
    fun answer(i: Int, value: Any?, voice: VoiceClip? = null): Int {
        if (closed.get() || i < 0 || i >= survey.questions.size) {
            voice?.file?.delete()
            return -1
        }
        val q = survey.questions[i]
        if (voice != null) host.voice(this, q.id, voice) // before the save, whose reply says how to send it
        if (empty(value)) answers.remove(q.id) else answers[q.id] = value
        val n = flow.next(i, answers)
        val last = n < 0 || survey.questions[n].type.isEnd
        if (last) done = true
        host.save(this, answersJson(), last)
        return n
    }

    fun answersJson(): JSONObject {
        val o = JSONObject()
        for ((k, v) in answers) o.put(k, Json.toJson(v))
        return o
    }

    /** Call when the survey is visible. Only the first call counts (a rotation shows it again). */
    fun markShown() {
        if (shownOnce.compareAndSet(false, true)) host.shown(this)
    }

    /** Call when the thank-you step is on screen. */
    fun markThanks() = host.thanks(this)

    /** Close from the UI. finished = true when it ended on its own (last answer, thank-you timer). */
    fun close(finished: Boolean) {
        if (markClosed()) host.closed(this, finished)
    }

    /** For the engine: true the first time only. */
    internal fun markClosed(): Boolean = closed.compareAndSet(false, true)

    private fun empty(v: Any?): Boolean = v == null || (v is String && v.isEmpty()) || (v is List<*> && v.isEmpty())
}
