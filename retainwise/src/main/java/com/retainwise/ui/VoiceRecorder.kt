package com.retainwise.ui

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import com.retainwise.core.Strings
import com.retainwise.core.VoiceClip
import com.retainwise.core.VoiceText
import java.io.File

/**
 * "Record a voice note" under open questions with voice: true, as in the widget. The microphone is asked for only
 * when the button is pressed and released as soon as recording stops. The recording is a file in the app's cache: the
 * person can play it, delete it or record again. It leaves the phone only when they send their answer ([take], then
 * VoiceUploads) and is deleted when they don't. The answer itself is text, e.g. "Voice note (0:12)".
 */
internal class VoiceRecorder(
    private val activity: Activity,
    private val p: Palette,
    private val t: Map<String, String>,
    org: String?,
    private val onChange: () -> Unit,
) {
    private enum class State { IDLE, ASKING, REC, SAVING, REVIEW, DENIED, NONE }

    val view = LinearLayout(activity)
    private var state = State.IDLE
    private var hardBlock = false
    private var dead = false
    private var recorder: MediaRecorder? = null
    private var player: MediaPlayer? = null
    private var file: File? = null
    private var secs = 0.0
    private var t0 = 0L
    private var maxHit = false
    private val levels = ArrayList<Float>()
    private var peaks: FloatArray? = null
    private val handler = Handler(Looper.getMainLooper())
    private val consent = if (org != null) Strings.fill(s("vConsent"), mapOf("org" to org)) else s("vConsentAny")
    private val permissionCallback: (PermissionActivity.Result) -> Unit = { r -> handler.post { onPermission(r) } }

    private val mic = p.quiet(activity, s("vRecord"), p.fg)
    private val bar = LinearLayout(activity)
    private val play = iconButton(IconDrawable.Kind.PLAY, s("vPlay"), p.onAccent, p.accent)
    private val dot = View(activity)
    private val time = p.text(activity, "0:00", 13f)
    private val wave = WaveView(activity, p)
    private val stop = iconButton(IconDrawable.Kind.STOP, s("vStop"), p.bg, p.fg)
    private val del = iconButton(IconDrawable.Kind.TRASH, s("vDelete"), p.muted, null)
    private val again = p.quiet(activity, s("vAgain"), p.fg)
    private val note = p.text(activity, consent, 12.5f, p.muted)
    private var pulse: ObjectAnimator? = null

    private val meter = object : Runnable {
        override fun run() {
            if (state != State.REC) return
            tick()
            handler.postDelayed(this, 100)
        }
    }
    private val progress = object : Runnable {
        override fun run() {
            val m = player ?: return
            try {
                if (!m.isPlaying) return
                val total = if (m.duration > 0) m.duration / 1000.0 else secs
                val at = m.currentPosition / 1000.0
                wave.set(peaks ?: FloatArray(WaveView.BARS), if (total > 0) (at / total).toFloat() else 0f)
                time.text = VoiceText.clock(at)
            } catch (e: Exception) {
                return
            }
            handler.postDelayed(this, 100)
        }
    }

    init {
        view.orientation = LinearLayout.VERTICAL
        view.setPadding(0, p.dp(10), 0, 0)

        mic.setCompoundDrawablesRelativeWithIntrinsicBounds(IconDrawable(IconDrawable.Kind.MIC, p.accent, p.dp(18)), null, null, null)
        mic.compoundDrawablePadding = p.dp(8)
        mic.background = p.rounded(p.bg, p.line, p.dp(999).toFloat())
        mic.setPadding(p.dp(14), 0, p.dp(16), 0)
        view.addView(mic, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.background = p.rounded(p.sub, null, p.dp(999).toFloat())
        bar.setPadding(p.dp(4), p.dp(4), p.dp(4), p.dp(4))
        bar.contentDescription = s("vNote")
        bar.minimumHeight = p.dp(56)

        val dotBg = GradientDrawable()
        dotBg.shape = GradientDrawable.OVAL
        dotBg.setColor(p.danger)
        dot.background = dotBg
        dot.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        time.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        time.minWidth = p.dp(36)

        bar.addView(play, LinearLayout.LayoutParams(p.dp(48), p.dp(48)))
        val dotLp = LinearLayout.LayoutParams(p.dp(8), p.dp(8))
        dotLp.marginStart = p.dp(12)
        dotLp.marginEnd = p.dp(8)
        bar.addView(dot, dotLp)
        val timeLp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        timeLp.marginEnd = p.dp(8)
        bar.addView(time, timeLp)
        val waveLp = LinearLayout.LayoutParams(0, p.dp(24), 1f)
        waveLp.marginEnd = p.dp(8)
        bar.addView(wave, waveLp)
        bar.addView(stop, LinearLayout.LayoutParams(p.dp(48), p.dp(48)))
        bar.addView(del, LinearLayout.LayoutParams(p.dp(48), p.dp(48)))
        view.addView(bar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        again.paintFlags = again.paintFlags or android.graphics.Paint.UNDERLINE_TEXT_FLAG
        view.addView(again, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        note.setPadding(0, p.dp(6), 0, 0)
        view.addView(note)

        mic.setOnClickListener { guard { start() } }
        stop.setOnClickListener { guard { end() } }
        play.setOnClickListener { guard { toggle() } }
        again.setOnClickListener { guard { start() } }
        del.setOnClickListener {
            guard {
                discard()
                show(State.IDLE)
                say(s("vGone"))
                focus(mic)
            }
        }
        show(State.IDLE)
    }

    /** A recording is ready to send. */
    fun has(): Boolean = state == State.REVIEW && file != null

    /** Asking for the microphone, recording or packaging: Next waits. */
    fun recording(): Boolean = state == State.ASKING || state == State.REC || state == State.SAVING

    /** The text saved for this question: what they typed, then "Voice note (0:12)". */
    fun answer(typed: String): String = VoiceText.answer(typed, if (has()) secs else null)

    /** Hands the recording over, to be sent with the answer: the file is no longer this recorder's to delete. */
    fun take(): VoiceClip? {
        if (!has()) return null
        val f = file ?: return null
        file = null
        return VoiceClip(f, summary(48).map { Math.round(it * 100) })
    }

    /** The app went to the background: never keep recording or playing nobody is looking at. */
    fun pause() {
        if (state == State.REC) end()
        try {
            val m = player
            if (m != null && m.isPlaying) m.pause()
        } catch (e: Exception) {
        }
        handler.removeCallbacks(progress)
        setPlaying(false)
    }

    /** Drops the audio and gives the microphone back. Safe to call more than once. */
    fun destroy() {
        if (dead) return
        dead = true
        handler.removeCallbacksAndMessages(null)
        PermissionActivity.cancel(permissionCallback)
        stopPulse()
        val r = recorder
        recorder = null
        if (r != null) {
            try {
                r.stop()
            } catch (e: Exception) {
            }
            try {
                r.release()
            } catch (e: Exception) {
            }
        }
        discard()
    }

    // ------------------------------------------------------------------ recording

    private fun start() {
        if (dead || state == State.ASKING || state == State.REC || state == State.SAVING) return
        discard()
        if (PermissionActivity.granted(activity)) {
            begin()
            return
        }
        show(State.ASKING)
        say(s("vWait"))
        PermissionActivity.request(activity, permissionCallback)
    }

    private fun onPermission(r: PermissionActivity.Result) {
        if (dead || state != State.ASKING) return
        when (r) {
            PermissionActivity.Result.GRANTED -> begin()
            PermissionActivity.Result.DENIED, PermissionActivity.Result.BLOCKED -> {
                hardBlock = r == PermissionActivity.Result.BLOCKED
                show(State.DENIED)
                say(if (hardBlock) s("vBlocked") else s("vAsk"))
                focus(mic)
            }
            PermissionActivity.Result.CANCELLED -> show(State.IDLE)
        }
    }

    @Suppress("DEPRECATION")
    private fun newRecorder(): MediaRecorder =
        if (Build.VERSION.SDK_INT >= 31) MediaRecorder(activity) else MediaRecorder()

    private fun begin() {
        val dir = directory(activity)
        dir.mkdirs()
        val f = File(dir, "retainwise-voice-" + System.nanoTime() + ".m4a")
        val r = try {
            newRecorder()
        } catch (e: Exception) {
            return fail()
        }
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioChannels(1)
            r.setAudioSamplingRate(22050)
            r.setAudioEncodingBitRate(32000)
            r.setMaxDuration(VoiceText.MAX_SECONDS * 1000)
            r.setOutputFile(f.absolutePath)
            r.setOnInfoListener { _, what, _ ->
                if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) handler.post {
                    maxHit = true
                    guard { end() }
                }
            }
            r.setOnErrorListener { _, _, _ -> handler.post { guard { fail() } } }
            r.prepare()
            r.start()
        } catch (e: Exception) {
            try {
                r.release()
            } catch (x: Exception) {
            }
            f.delete()
            return fail()
        }
        recorder = r
        file = f
        t0 = SystemClock.elapsedRealtime()
        secs = 0.0
        maxHit = false
        levels.clear()
        show(State.REC)
        wave.set(FloatArray(WaveView.BARS), null)
        time.text = Strings.fill(s("vLeft"), mapOf("time" to VoiceText.clock(VoiceText.MAX_SECONDS.toDouble())))
        say(s("vRec"))
        focus(stop)
        handler.postDelayed(meter, 100)
    }

    private fun tick() {
        var lvl = 0.06f
        try {
            val amp = recorder?.maxAmplitude ?: 0
            if (amp > 0) lvl = Math.min(1f, Math.sqrt(amp / 32767.0).toFloat() * 1.4f) // quiet speech still shows
        } catch (e: Exception) {
        }
        levels.add(lvl)
        val left = Math.max(0L, VoiceText.MAX_SECONDS - (SystemClock.elapsedRealtime() - t0) / 1000L)
        time.text = Strings.fill(s("vLeft"), mapOf("time" to VoiceText.clock(left.toDouble())))
        time.setTextColor(if (left <= 15) p.warn else p.fg)
        val last = levels.takeLast(WaveView.BARS)
        val bars = FloatArray(WaveView.BARS)
        val pad = WaveView.BARS - last.size
        for (j in last.indices) bars[pad + j] = last[j] // newest on the right, like a chat app
        wave.set(bars, null)
    }

    /** Stop: the microphone is released here. */
    private fun end() {
        if (state != State.REC) return
        secs = Math.min(VoiceText.MAX_SECONDS.toDouble(), (SystemClock.elapsedRealtime() - t0) / 1000.0)
        handler.removeCallbacks(meter)
        show(State.SAVING)
        val r = recorder
        recorder = null
        var ok = true
        try {
            r?.stop()
        } catch (e: RuntimeException) {
            ok = maxHit // stop() throws when nothing usable was recorded; at the limit the file is already closed
        }
        try {
            r?.release()
        } catch (e: Exception) {
        }
        val f = file
        if (!ok || f == null || !f.exists() || f.length() == 0L || secs < 0.6) {
            f?.delete()
            file = null
            show(State.IDLE)
            say(s("vShort"))
            focus(mic)
            return
        }
        peaks = summary()
        wave.set(peaks ?: FloatArray(WaveView.BARS), 0f)
        time.text = VoiceText.clock(secs)
        time.setTextColor(p.fg)
        show(State.REVIEW)
        val done = Strings.fill(s("vDone"), mapOf("time" to VoiceText.clock(secs)))
        say(if (maxHit) s("vMax") + " " + done else done)
        focus(play)
    }

    private fun fail() {
        handler.removeCallbacks(meter)
        val r = recorder
        recorder = null
        try {
            r?.release()
        } catch (e: Exception) {
        }
        file?.delete()
        file = null
        show(State.NONE)
        say(s("vNone"))
    }

    /** The whole recording squeezed into the bars, scaled so a quiet voice still has a shape. */
    private fun summary(bars: Int = WaveView.BARS): FloatArray {
        val out = FloatArray(bars)
        val n = levels.size
        var top = 0.0001f
        for (j in 0 until bars) {
            val a = j * n / bars
            val b = Math.max(a + 1, (j + 1) * n / bars)
            var m = 0f
            var k = a
            while (k < b && k < n) {
                m = Math.max(m, levels[k])
                k++
            }
            out[j] = m
            top = Math.max(top, m)
        }
        for (j in out.indices) out[j] = out[j] / top
        return out
    }

    // ------------------------------------------------------------------ playback

    private fun toggle() {
        if (state != State.REVIEW) return
        val f = file ?: return
        val existing = player
        if (existing != null && existing.isPlaying) {
            existing.pause()
            handler.removeCallbacks(progress)
            setPlaying(false)
            return
        }
        try {
            val m = existing ?: MediaPlayer().also { mp ->
                mp.setDataSource(f.absolutePath)
                mp.prepare()
                mp.setOnCompletionListener {
                    handler.removeCallbacks(progress)
                    setPlaying(false)
                    try {
                        mp.seekTo(0)
                    } catch (e: Exception) {
                    }
                    wave.set(peaks ?: FloatArray(WaveView.BARS), 0f)
                    time.text = VoiceText.clock(secs)
                }
                player = mp
            }
            m.start()
            setPlaying(true)
            handler.post(progress)
        } catch (e: Exception) {
            releasePlayer()
            setPlaying(false)
        }
    }

    private fun setPlaying(on: Boolean) {
        play.setImageDrawable(IconDrawable(if (on) IconDrawable.Kind.PAUSE else IconDrawable.Kind.PLAY, p.onAccent, p.dp(16)))
        play.contentDescription = if (on) s("vPause") else s("vPlay")
    }

    private fun releasePlayer() {
        handler.removeCallbacks(progress)
        val m = player
        player = null
        try {
            m?.release()
        } catch (e: Exception) {
        }
    }

    private fun discard() {
        releasePlayer()
        setPlaying(false)
        file?.delete()
        file = null
        peaks = null
        secs = 0.0
        levels.clear()
    }

    // ------------------------------------------------------------------ view

    private fun show(next: State) {
        state = next
        val rec = next == State.REC || next == State.SAVING
        val review = next == State.REVIEW
        mic.visibility = if (next == State.IDLE || next == State.ASKING || next == State.DENIED) View.VISIBLE else View.GONE
        p.setEnabled(mic, next != State.ASKING)
        bar.visibility = if (rec || review) View.VISIBLE else View.GONE
        dot.visibility = if (review) View.GONE else View.VISIBLE
        stop.visibility = if (review) View.GONE else View.VISIBLE
        play.visibility = if (review) View.VISIBLE else View.GONE
        del.visibility = if (review) View.VISIBLE else View.GONE
        again.visibility = if (review) View.VISIBLE else View.GONE
        note.text = when (next) {
            State.NONE -> s("vNone")
            State.DENIED -> if (hardBlock) s("vBlocked") else s("vAsk")
            else -> consent
        }
        note.setTextColor(if (next == State.DENIED) p.fg else p.muted)
        if (next == State.REC) startPulse() else stopPulse()
        try {
            onChange()
        } catch (e: Exception) {
        }
    }

    private fun startPulse() {
        stopPulse()
        val a = ObjectAnimator.ofFloat(dot, "alpha", 1f, 0.3f)
        a.duration = 700
        a.repeatCount = ValueAnimator.INFINITE
        a.repeatMode = ValueAnimator.REVERSE
        a.start()
        pulse = a
    }

    private fun stopPulse() {
        pulse?.cancel()
        pulse = null
        dot.alpha = 1f
    }

    private fun iconButton(kind: IconDrawable.Kind, label: String, iconColor: Int, fill: Int?): ImageButton {
        val b = ImageButton(activity)
        b.setImageDrawable(IconDrawable(kind, iconColor, p.dp(16)))
        b.contentDescription = label
        b.scaleType = android.widget.ImageView.ScaleType.CENTER
        val circle = GradientDrawable()
        circle.shape = GradientDrawable.OVAL
        circle.setColor(fill ?: android.graphics.Color.TRANSPARENT)
        val inset = InsetDrawable(circle, p.dp(5)) // a 38 dp circle inside a 48 dp target
        b.background = RippleDrawable(ColorStateList.valueOf(p.withAlpha(p.fg, 0.15f)), inset, null)
        b.minimumWidth = p.dp(48)
        b.minimumHeight = p.dp(48)
        b.a11yRole(android.widget.Button::class.java.name)
        return b
    }

    private fun s(key: String): String = t[key] ?: key

    private fun say(message: String) {
        handler.postDelayed({ if (!dead) view.announceForAccessibility(message) }, 60)
    }

    private fun focus(v: View) {
        v.post {
            if (!dead && v.visibility == View.VISIBLE) v.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null)
        }
    }

    private inline fun guard(block: () -> Unit) {
        try {
            block()
        } catch (e: Throwable) {
            android.util.Log.d("retainwise", "voice note failed", e)
            try {
                fail()
            } catch (x: Throwable) {
            }
        }
    }

    companion object {
        /** Recordings live here until they are sent or deleted: private to the app, never in a backup. */
        fun directory(context: Context): File = File(context.cacheDir, "retainwise-voice")
    }
}
