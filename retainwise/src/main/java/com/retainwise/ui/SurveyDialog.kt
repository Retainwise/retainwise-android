package com.retainwise.ui

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.ImageSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import com.retainwise.core.Links
import com.retainwise.core.SurveySession

/**
 * One survey on screen over an Activity: a bottom sheet (every position but "modal") or a centred card ("modal"),
 * drawn with plain Views in a Dialog so any app can use it. Steps are built by [Steps]; this class owns the window,
 * the frame (logo, close button, privacy notice, "Powered by") and the open/close animation.
 */
internal class SurveyDialog(
    val activity: Activity,
    val session: SurveySession,
    private val apiHost: String,
    private val images: ImageLoader,
    private val onUserClose: (SurveyDialog, Boolean) -> Unit,
) {
    private val look = session.survey.look
    private val modal = look.modal
    val p = Palette(activity, look)
    val handler = Handler(Looper.getMainLooper())
    private val dialog = Dialog(activity, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
    private val root = FrameLayout(activity)
    private val card = LinearLayout(activity)
    private val content = LinearLayout(activity)
    val main = LinearLayout(activity)
    private val closeButton = ImageButton(activity)
    private val a11y = activity.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
    private val steps = Steps(this)

    var gone = false
        private set

    /** Shows the dialog on the step the session is on (or its first step). False when it could not be shown. */
    fun present(): Boolean {
        build()
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(root)
        dialog.setCancelable(true) // Back closes it, like Escape in the widget
        dialog.setCanceledOnTouchOutside(false)
        dialog.setOnCancelListener { guard { userClose(false) } }
        val w = dialog.window ?: return false
        w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        w.setWindowAnimations(0)
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN)
        if (modal) {
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            w.setDimAmount(0.45f)
        } else {
            // Like the widget's corner card: the app behind stays usable.
            w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            w.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL)
        }
        dialog.show()
        val screenW = activity.resources.displayMetrics.widthPixels
        val width = if (modal) Math.min(screenW, p.dp(440 + 24)) else Math.min(screenW, p.dp(600))
        w.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT)
        w.setGravity(if (modal) Gravity.CENTER else Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        animateIn()
        val start = if (session.index >= 0) session.index else session.firstStep()
        if (start < 0) {
            userClose(true)
            return true
        }
        steps.show(start)
        session.markShown()
        return true
    }

    private fun build() {
        val screenH = activity.resources.displayMetrics.heightPixels
        if (modal) root.setPadding(p.dp(12), p.dp(12), p.dp(12), p.dp(12))

        card.orientation = LinearLayout.VERTICAL
        val bg = GradientDrawable()
        bg.setColor(p.bg)
        bg.setStroke(Math.max(1, p.dp(1)), p.line)
        val r = p.radius
        bg.cornerRadii = if (modal) floatArrayOf(r, r, r, r, r, r, r, r) else floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
        card.background = bg
        if (modal) card.elevation = p.dp(12).toFloat()
        card.setPadding(p.dp(20), p.dp(6), p.dp(6), p.dp(10))
        card.isClickable = true // touches on the card never fall through to the app
        if (Build.VERSION.SDK_INT >= 28) card.accessibilityPaneTitle = "Survey"
        root.addView(card, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val frame = FrameLayout(activity)
        val scroll = MaxHeightScrollView(activity, (screenH * 0.8f).toInt())
        scroll.isFillViewport = false
        content.orientation = LinearLayout.VERTICAL
        content.setPadding(0, p.dp(14), p.dp(14), 0)
        main.orientation = LinearLayout.VERTICAL
        val logo = look.logo
        if (logo != null) {
            val img = ImageView(activity)
            img.visibility = View.GONE
            img.adjustViewBounds = true
            img.maxHeight = p.dp(28)
            img.maxWidth = p.dp(140)
            img.scaleType = ImageView.ScaleType.FIT_START
            img.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.bottomMargin = p.dp(12)
            content.addView(img, lp)
            images.load(Links.media(apiHost, logo), img)
        }
        content.addView(main, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        scroll.addView(content, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        frame.addView(scroll, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        closeButton.setImageDrawable(IconDrawable(IconDrawable.Kind.CLOSE, p.muted, p.dp(16)))
        closeButton.background = p.quietBackground()
        closeButton.contentDescription = session.string("close")
        closeButton.scaleType = ImageView.ScaleType.CENTER
        closeButton.setOnClickListener { guard { userClose(false) } }
        frame.addView(closeButton, FrameLayout.LayoutParams(p.dp(48), p.dp(48), Gravity.TOP or Gravity.END))
        card.addView(frame, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // The company's privacy notice: its own line, then "Privacy notice". The whole line opens the page in the browser.
        val notice = look.privacy
        if (notice != null) {
            val before = if (notice.text.isEmpty()) "" else notice.text + " "
            val text = SpannableString(before + session.string("privacy"))
            text.setSpan(UnderlineSpan(), before.length, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            val pn = p.text(activity, text, 12f, p.muted)
            pn.gravity = Gravity.CENTER_VERTICAL
            pn.minHeight = p.dp(48)
            pn.setPadding(0, p.dp(6), p.dp(14), 0)
            pn.setOnClickListener { guard { openUrl(notice.url) } }
            pn.a11yRole(Button::class.java.name)
            card.addView(pn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }

        // Free plans show the badge (a link from our server); paid plans may hide it.
        val badge = look.badge
        if (look.poweredBy || badge != null) {
            val by = session.string("by") + " "
            val text = SpannableString(by + "  retainwise") // the first space is the blue mark
            val mark = MarkDrawable(p.dp(13), p.dp(10))
            mark.setBounds(0, 0, mark.intrinsicWidth, mark.intrinsicHeight)
            text.setSpan(ImageSpan(mark, ImageSpan.ALIGN_BASELINE), by.length, by.length + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            text.setSpan(StyleSpan(Typeface.BOLD), by.length + 2, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            text.setSpan(ForegroundColorSpan(p.fg), by.length + 2, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            val pw = p.text(activity, text, 12f, p.muted)
            pw.gravity = Gravity.CENTER
            pw.minHeight = p.dp(if (badge != null) 48 else 32)
            pw.setPadding(0, 0, p.dp(14), 0)
            pw.contentDescription = by + "retainwise"
            if (badge != null) {
                pw.setOnClickListener { guard { openUrl(badge) } }
                pw.a11yRole(Button::class.java.name)
            }
            card.addView(pw, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
    }

    private fun animateIn() {
        card.alpha = 0f
        if (modal) {
            card.scaleX = 0.96f
            card.scaleY = 0.96f
            card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(200).start()
        } else {
            card.post {
                card.translationY = Math.max(card.height, p.dp(120)).toFloat()
                card.alpha = 1f
                card.animate().translationY(0f).setDuration(240).setInterpolator(DecelerateInterpolator()).start()
            }
        }
    }

    /** The person closed it (x, Back) or it ended on its own (finished = true). */
    fun userClose(finished: Boolean) {
        if (gone) return
        onUserClose(this, finished)
    }

    /** Takes the dialog away. Animated when the Activity stays; at once when it is going away. */
    fun destroy(animated: Boolean) {
        if (gone) return
        gone = true
        handler.removeCallbacksAndMessages(null)
        steps.destroy()
        hideKeyboard()
        val finish = Runnable {
            try {
                if (dialog.isShowing) dialog.dismiss()
            } catch (e: Exception) {
                // the window already went with its Activity
            }
        }
        if (animated && !activity.isFinishing && !activity.isDestroyed) {
            card.animate().cancel()
            card.animate().alpha(0f).translationY(if (modal) 0f else card.height * 0.5f).setDuration(160).withEndAction(finish).start()
        } else {
            finish.run()
        }
    }

    /** The Activity went to the background: stop recording a voice note. */
    fun pause() = steps.pause()

    fun openUrl(url: String) {
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
            // no browser: nothing to open
        }
    }

    fun hideKeyboard() {
        try {
            val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            val focused = dialog.currentFocus
            if (imm != null && focused != null) imm.hideSoftInputFromWindow(focused.windowToken, 0)
        } catch (e: Exception) {
        }
    }

    /** True when TalkBack (or another touch-exploring service) is on. */
    fun touchExploration(): Boolean = a11y?.isTouchExplorationEnabled == true

    /** Moves the screen reader to a new question, as the widget moves focus. */
    fun focusForAccessibility(v: View) {
        if (a11y?.isEnabled != true) return
        v.postDelayed({
            if (!gone) {
                v.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null)
                v.sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_FOCUSED)
            }
        }, 120)
    }

    fun mediaUrl(id: String): String = Links.media(apiHost, id)

    fun loadImage(url: String, into: ImageView) = images.load(url, into)

    /** Click handlers and timers go through here: a failure closes the survey, never the app. */
    inline fun guard(block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            android.util.Log.d("retainwise", "survey view failed", t)
            try {
                userClose(false)
            } catch (x: Throwable) {
            }
        }
    }
}
