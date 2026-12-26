package com.retainwise.ui

import android.content.res.ColorStateList
import android.os.Build
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.TextView
import com.retainwise.core.ContactCheck
import com.retainwise.core.Links
import com.retainwise.core.Question
import com.retainwise.core.QuestionType
import com.retainwise.core.VoiceClip
import com.retainwise.core.VoiceText

/** Builds each step inside the dialog: every question type the widget has, with the same rules. */
internal class Steps(private val d: SurveyDialog) {
    private val p get() = d.p
    private val s get() = d.session
    private val ctx get() = d.activity
    private var voice: VoiceRecorder? = null
    /** A tap is already moving on to the next step. */
    private var busy = false

    fun show(i: Int) {
        voice?.destroy()
        voice = null // deletes a recording that was not sent
        busy = false
        d.hideKeyboard()
        s.index = i
        val main = d.main
        main.removeAllViews()
        val q = s.questions[i]
        if (q.type == QuestionType.MESSAGE && q.image != null) {
            val img = ImageView(ctx)
            img.visibility = View.GONE
            img.adjustViewBounds = true
            img.maxHeight = p.dp(200)
            img.scaleType = ImageView.ScaleType.FIT_START
            img.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            main.addView(img, params(bottom = 12))
            d.loadImage(d.mediaUrl(q.image), img)
        }
        if (q.type == QuestionType.THANKS) {
            val tick = ImageView(ctx)
            tick.setImageDrawable(TickDrawable(p.dp(44)))
            tick.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            main.addView(tick, LinearLayout.LayoutParams(p.dp(44), p.dp(44)).apply { bottomMargin = p.dp(12) })
        }
        val title = p.text(ctx, s.text(q.text), 17f, p.fg, bold = true)
        title.setPadding(0, 0, p.dp(36), 0) // clear of the close button
        if (Build.VERSION.SDK_INT >= 28) title.isAccessibilityHeading = true
        if (title.text.isNotEmpty()) main.addView(title, params())
        // A thank-you without words of its own under it says that the answer went off.
        val sent = if (q.type == QuestionType.THANKS && q.body.isNullOrEmpty()) s.string("sent") else ""
        if (sent.isNotEmpty()) main.addView(p.text(ctx, sent, 14.5f, p.muted), params(top = 4))
        q.body?.let {
            val b = p.text(ctx, s.text(it), 14.5f, p.muted)
            main.addView(b, params(top = 4))
        }
        if (q.type.isEnd) {
            ending(q)
            d.focusForAccessibility(title)
            return
        }
        val footer = LinearLayout(ctx)
        footer.orientation = LinearLayout.HORIZONTAL
        footer.gravity = Gravity.CENTER_VERTICAL
        val step = p.text(ctx, s.stepLabel(i), 12.5f, p.muted)
        footer.addView(step, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val last = s.isLast(i)
        val go: Button? = when (q.type) {
            QuestionType.NPS, QuestionType.RATING, QuestionType.CES -> { scale(i, q); null }
            QuestionType.SINGLE -> { single(i, q); null }
            QuestionType.YESNO -> { yesNo(i, q); null }
            QuestionType.STARS -> stars(i, q, last)
            QuestionType.MULTI -> multi(i, q)
            QuestionType.CONTACT -> contact(i, q, last)
            QuestionType.MESSAGE -> message(i, q)
            QuestionType.BUTTON -> cta(i, q, footer)
            else -> openText(i, q, last, title)
        }
        if (go != null) footer.addView(go, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        main.addView(footer, params(top = 12))
        d.focusForAccessibility(title)
    }

    fun pause() {
        voice?.pause()
    }

    fun destroy() {
        voice?.destroy()
        voice = null
    }

    // ------------------------------------------------------------------ moving on

    private fun answer(i: Int, value: Any?, clip: VoiceClip? = null) {
        if (d.gone) {
            clip?.file?.delete()
            return
        }
        val n = s.answer(i, value, clip)
        if (n < 0) d.userClose(true) else show(n)
    }

    /** One-tap answers: mark the choice, then move on a moment later so the tap is seen. */
    private fun pick(b: View, value: Any?, i: Int) {
        if (busy || d.gone) return
        busy = true
        b.isSelected = true
        d.handler.postDelayed({ d.guard { answer(i, value) } }, 160)
    }

    private fun ending(q: Question) {
        s.markThanks()
        val redirect = q.type == QuestionType.REDIRECT
        d.handler.postDelayed({ d.guard { d.userClose(true) } }, if (redirect) 1200L else 4000L)
        val url = q.url
        if (redirect && url != null && Links.external(url)) d.handler.postDelayed({ d.guard { d.openUrl(url) } }, 1200L)
    }

    // ------------------------------------------------------------------ question types

    private fun scale(i: Int, q: Question) {
        val lo = q.low
        val hi = q.high
        val count = hi - lo + 1
        // One row when every point gets at least 44 dp; otherwise two rows, so each stays a 48 dp target.
        val widthDp = d.activity.resources.displayMetrics.widthPixels / p.density - 48f
        val perRow = if (widthDp / count >= 44f) count else (count + 1) / 2
        val group = LinearLayout(ctx)
        group.orientation = LinearLayout.VERTICAL
        var row: LinearLayout? = null
        for (v in lo..hi) {
            val n = v - lo
            if (n % perRow == 0) {
                val r = LinearLayout(ctx)
                r.orientation = LinearLayout.HORIZONTAL
                r.weightSum = perRow.toFloat()
                r.gravity = Gravity.CENTER_HORIZONTAL
                group.addView(r, params(top = if (n == 0) 0 else 6))
                row = r
            }
            val b = p.choice(ctx, v.toString(), start = false)
            val labels = q.labels
            val end = when (v) {
                lo -> labels?.low
                hi -> labels?.high
                else -> null
            }
            if (!end.isNullOrEmpty()) b.contentDescription = "$v, $end"
            b.setOnClickListener { pick(b, v, i) }
            val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            lp.marginStart = p.dp(2)
            lp.marginEnd = p.dp(2)
            row?.addView(b, lp)
        }
        d.main.addView(group, params(top = 12))
        val labels = q.labels
        if (labels != null && (!labels.low.isNullOrEmpty() || !labels.high.isNullOrEmpty())) {
            val ends = LinearLayout(ctx)
            ends.orientation = LinearLayout.HORIZONTAL
            ends.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            ends.addView(p.text(ctx, labels.low ?: "", 12f, p.muted), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val high = p.text(ctx, labels.high ?: "", 12f, p.muted)
            high.gravity = Gravity.END
            ends.addView(high, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            d.main.addView(ends, params(top = 6))
        }
    }

    private fun single(i: Int, q: Question) {
        for ((n, o) in q.options.withIndex()) {
            val b = p.choice(ctx, o.label, start = true)
            b.setOnClickListener { pick(b, o.id, i) }
            d.main.addView(b, params(top = if (n == 0) 12 else 6))
        }
    }

    private fun yesNo(i: Int, q: Question) {
        val row = LinearLayout(ctx)
        row.orientation = LinearLayout.HORIZONTAL
        for ((n, y) in listOf("yes", "no").withIndex()) {
            val own = if (y == "yes") q.labels?.yes else q.labels?.no
            val b = p.choice(ctx, if (own.isNullOrEmpty()) s.string(y) else own, start = false)
            b.setOnClickListener { pick(b, y, i) }
            val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            if (n == 0) lp.marginEnd = p.dp(3) else lp.marginStart = p.dp(3)
            row.addView(b, lp)
        }
        d.main.addView(row, params(top = 12))
    }

    /** Radios: a tap picks and moves on; with TalkBack on, a tap only picks and Next moves on. */
    private fun stars(i: Int, q: Question, last: Boolean): Button {
        val go = p.primary(ctx, s.string(if (last) "submit" else "next"))
        val row = LinearLayout(ctx)
        row.orientation = LinearLayout.HORIZONTAL
        val stars = ArrayList<Button>()
        var picked = 0
        for (v in 1..5) {
            val b = p.quiet(ctx, "★", p.line)
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f)
            b.setPadding(0, 0, 0, 0)
            b.contentDescription = "$v ${s.string("stars")}"
            b.a11yRole(RadioButton::class.java.name, checkable = true)
            b.setOnClickListener {
                d.guard {
                    picked = v
                    for ((j, x) in stars.withIndex()) {
                        x.setTextColor(if (j < picked) p.accent else p.line)
                        x.isSelected = j + 1 == picked
                    }
                    p.setEnabled(go, true)
                    if (!d.touchExploration() && !busy) {
                        busy = true
                        d.handler.postDelayed({ d.guard { answer(i, v) } }, 200)
                    }
                }
            }
            stars.add(b)
            row.addView(b, LinearLayout.LayoutParams(p.dp(48), ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        d.main.addView(row, params(top = 8))
        p.setEnabled(go, !q.required)
        go.setOnClickListener { d.guard { if (!busy) answer(i, if (picked > 0) picked else null) } }
        return go
    }

    private fun multi(i: Int, q: Question): Button {
        val go = p.primary(ctx, s.string("next"))
        val boxes = ArrayList<Pair<CheckBox, String>>()
        val tint = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(p.accent, p.muted))
        for ((n, o) in q.options.withIndex()) {
            val cb = CheckBox(ctx)
            cb.text = o.label
            cb.setTextColor(p.fg)
            cb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            cb.typeface = p.font(false)
            cb.buttonTintList = tint
            cb.background = p.choiceBackground()
            cb.minHeight = p.dp(48)
            cb.setPadding(p.dp(8), p.dp(8), p.dp(12), p.dp(8))
            cb.setOnCheckedChangeListener { _, _ -> p.setEnabled(go, !q.required || boxes.any { it.first.isChecked }) }
            boxes.add(Pair(cb, o.id))
            d.main.addView(cb, params(top = if (n == 0) 12 else 6))
        }
        p.setEnabled(go, !q.required)
        go.setOnClickListener { d.guard { answer(i, boxes.filter { it.first.isChecked }.map { it.second }) } }
        return go
    }

    private fun contact(i: Int, q: Question, last: Boolean): Button {
        val go = p.primary(ctx, s.string(if (last) "submit" else "next"))
        val inputs = LinkedHashMap<String, EditText>()
        val values = { inputs.mapValues { it.value.text.toString() } }
        val check = { p.setEnabled(go, ContactCheck.ready(q.fields, values(), q.required)) }
        for (f in q.fields) {
            val label = p.text(ctx, s.string(f), 13f, p.muted)
            val e = input()
            e.inputType = when (f) {
                "email" -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                "phone" -> InputType.TYPE_CLASS_PHONE
                else -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PERSON_NAME or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            }
            e.filters = arrayOf<InputFilter>(InputFilter.LengthFilter(if (f == "name") 120 else 200))
            if (Build.VERSION.SDK_INT >= 26) {
                e.setAutofillHints(
                    when (f) {
                        "email" -> View.AUTOFILL_HINT_EMAIL_ADDRESS
                        "phone" -> View.AUTOFILL_HINT_PHONE
                        else -> View.AUTOFILL_HINT_NAME
                    }
                )
            }
            label.labelFor = e.id
            watch(e) { check() }
            inputs[f] = e
            d.main.addView(label, params(top = 10))
            d.main.addView(e, params(top = 4))
        }
        q.privacy?.let { d.main.addView(p.text(ctx, it, 12.5f, p.muted), params(top = 8)) }
        check()
        go.setOnClickListener { d.guard { answer(i, ContactCheck.answer(q.fields, values())) } }
        return go
    }

    private fun message(i: Int, q: Question): Button {
        val go = p.primary(ctx, q.label ?: s.string("next"))
        go.setOnClickListener { d.guard { answer(i, null) } }
        return go
    }

    /** A call to action: opens its link (absolute http(s) only in an app), or Skip. */
    private fun cta(i: Int, q: Question, footer: LinearLayout): Button {
        val go = p.primary(ctx, s.text(q.label ?: s.string("next")))
        val url = q.url
        go.setOnClickListener {
            d.guard {
                if (url != null && Links.external(url)) d.openUrl(url)
                answer(i, true)
            }
        }
        val skip = p.quiet(ctx, s.string("skip"))
        skip.setOnClickListener { d.guard { answer(i, null) } }
        footer.addView(skip, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return go
    }

    /** An open question, with a voice note when the survey asks for one and the app declares RECORD_AUDIO. */
    private fun openText(i: Int, q: Question, last: Boolean, title: TextView): Button {
        val go = p.primary(ctx, s.string(if (last) "submit" else "next"))
        val e = input()
        e.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        e.minLines = 3
        e.maxLines = 8
        e.gravity = Gravity.TOP or Gravity.START
        val offersVoice = s.takesVoice(i) && PermissionActivity.declared(ctx)
        e.hint = VoiceText.placeholder(q.placeholder, offersVoice, s.string("type"))
        e.filters = arrayOf<InputFilter>(InputFilter.LengthFilter(5000))
        title.labelFor = e.id
        d.main.addView(e, params(top = 12))
        val ready = {
            val v = voice
            val waiting = v != null && v.recording()
            val empty = e.text.toString().trim().isEmpty() && !(v != null && v.has())
            p.setEnabled(go, !waiting && !(q.required && empty))
        }
        if (offersVoice) {
            try {
                val v = VoiceRecorder(ctx, p, s.strings, s.survey.org) { ready() }
                voice = v
                d.main.addView(v.view, params())
            } catch (x: Exception) {
                voice = null
            }
        }
        ready()
        watch(e) { ready() }
        go.setOnClickListener {
            d.guard {
                val v = voice
                answer(i, if (v != null) v.answer(e.text.toString()) else VoiceText.answer(e.text.toString(), null), v?.take())
            }
        }
        return go
    }

    // ------------------------------------------------------------------ helpers

    private fun input(): EditText {
        val e = EditText(ctx)
        e.id = View.generateViewId()
        e.background = p.rounded(p.bg, p.line)
        e.setTextColor(p.fg)
        e.setHintTextColor(p.muted)
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        e.typeface = p.font(false)
        e.minHeight = p.dp(48)
        e.setPadding(p.dp(12), p.dp(10), p.dp(12), p.dp(10))
        return e
    }

    private fun watch(e: EditText, fn: () -> Unit) {
        e.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(text: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(text: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(text: Editable?) {
                d.guard { fn() }
            }
        })
    }

    private fun params(top: Int = 0, bottom: Int = 0): LinearLayout.LayoutParams {
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = p.dp(top)
        lp.bottomMargin = p.dp(bottom)
        return lp
    }
}
