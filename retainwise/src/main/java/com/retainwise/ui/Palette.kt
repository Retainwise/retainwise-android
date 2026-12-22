package com.retainwise.ui

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.TextView
import com.retainwise.core.Colors
import com.retainwise.core.Look

/** The survey's look turned into Android colours, sizes and fonts: the widget's CSS variables. */
internal class Palette(context: Context, look: Look) {
    val density: Float = context.resources.displayMetrics.density
    val dark: Boolean = look.theme == "dark" || (look.theme == "auto" &&
        (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES)

    val accent: Int = Color.parseColor(look.color)
    val onAccent: Int = Color.parseColor(Colors.onColor(look.color))
    val fg: Int = Color.parseColor(if (dark) "#F2F2F3" else "#0B0D12")
    val muted: Int = Color.parseColor(if (dark) "#A3A7B0" else "#5B606B")
    val bg: Int = Color.parseColor(if (dark) "#17181C" else "#FFFFFF")
    val line: Int = Color.parseColor(if (dark) "#2C2E35" else "#E3E2DD")
    val sub: Int = Color.parseColor(if (dark) "#23252B" else "#F4F3EF")
    val danger: Int = Color.parseColor("#D92D20")
    val warn: Int = Color.parseColor("#C4320A")

    /** Card corner radius; controls use 60% of it, like the widget. */
    val radius: Float = look.radius * density
    val controlRadius: Float = radius * 0.6f

    val typeface: Typeface? = when (look.font) {
        "sans" -> Typeface.SANS_SERIF
        "serif" -> Typeface.SERIF
        "mono" -> Typeface.MONOSPACE
        "rounded" -> Typeface.create("sans-serif-rounded", Typeface.NORMAL) // falls back to the default where missing
        else -> null
    }

    fun dp(v: Float): Int = Math.round(v * density)
    fun dp(v: Int): Int = dp(v.toFloat())

    fun withAlpha(color: Int, alpha: Float): Int =
        Color.argb(Math.round(255 * alpha), Color.red(color), Color.green(color), Color.blue(color))

    fun rounded(fill: Int, stroke: Int?, r: Float = controlRadius): GradientDrawable {
        val d = GradientDrawable()
        d.shape = GradientDrawable.RECTANGLE
        d.cornerRadius = r
        d.setColor(fill)
        if (stroke != null) d.setStroke(Math.max(1, dp(1)), stroke)
        return d
    }

    /** An outlined choice that fills with the brand colour when selected (aria-pressed in the widget). */
    fun choiceBackground(): Drawable {
        val states = StateListDrawable()
        states.addState(intArrayOf(android.R.attr.state_selected), rounded(accent, accent))
        states.addState(intArrayOf(android.R.attr.state_checked), rounded(bg, accent))
        states.addState(intArrayOf(), rounded(bg, line))
        return RippleDrawable(ColorStateList.valueOf(withAlpha(accent, 0.18f)), states, null)
    }

    fun primaryBackground(): Drawable =
        RippleDrawable(ColorStateList.valueOf(withAlpha(onAccent, 0.25f)), rounded(accent, null), null)

    fun quietBackground(): Drawable =
        RippleDrawable(ColorStateList.valueOf(withAlpha(fg, 0.12f)), null, rounded(Color.WHITE, null))

    // ------------------------------------------------------------------ views

    fun text(context: Context, value: CharSequence, sp: Float, color: Int = fg, bold: Boolean = false): TextView {
        val t = TextView(context)
        t.text = value
        t.setTextColor(color)
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        t.typeface = font(bold)
        t.setLineSpacing(0f, 1.15f)
        return t
    }

    fun font(bold: Boolean): Typeface? {
        val base = typeface
        return if (bold) Typeface.create(base ?: Typeface.DEFAULT, Typeface.BOLD) else base
    }

    private fun baseButton(context: Context, label: CharSequence): Button {
        val b = Button(context)
        b.text = label
        b.isAllCaps = false
        b.stateListAnimator = null
        b.minWidth = dp(48)
        b.minimumWidth = dp(48)
        b.minHeight = dp(48)
        b.minimumHeight = dp(48)
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        return b
    }

    /** Next / Submit: brand colour, 48 dp tall, dimmed when disabled. */
    fun primary(context: Context, label: CharSequence): Button {
        val b = baseButton(context, label)
        b.background = primaryBackground()
        b.setTextColor(onAccent)
        b.typeface = font(true)
        b.setPadding(dp(18), 0, dp(18), 0)
        return b
    }

    /** A choice, a scale point or yes/no. */
    fun choice(context: Context, label: CharSequence, start: Boolean): Button {
        val b = baseButton(context, label)
        b.background = choiceBackground()
        b.setTextColor(ColorStateList(arrayOf(intArrayOf(android.R.attr.state_selected), intArrayOf()), intArrayOf(onAccent, fg)))
        b.typeface = font(false)
        b.gravity = if (start) Gravity.START or Gravity.CENTER_VERTICAL else Gravity.CENTER
        b.setPadding(dp(if (start) 14 else 0), dp(8), dp(if (start) 14 else 0), dp(8))
        return b
    }

    /** Skip, Record again: a quiet text button that is still 48 dp tall. */
    fun quiet(context: Context, label: CharSequence, color: Int = muted): Button {
        val b = baseButton(context, label)
        b.background = quietBackground()
        b.setTextColor(color)
        b.typeface = font(false)
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        b.setPadding(dp(10), 0, dp(10), 0)
        return b
    }

    fun setEnabled(v: View, on: Boolean) {
        v.isEnabled = on
        v.alpha = if (on) 1f else 0.45f
    }
}

/** Screen-reader roles for views that act as radios or toggles. */
internal fun View.a11yRole(className: String, checkable: Boolean = false) {
    accessibilityDelegate = object : View.AccessibilityDelegate() {
        override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(host, info)
            info.className = className
            if (checkable) {
                info.isCheckable = true
                info.isChecked = host.isSelected
            }
        }
    }
}
