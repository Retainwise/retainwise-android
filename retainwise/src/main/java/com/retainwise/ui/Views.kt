package com.retainwise.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.View
import android.widget.ScrollView

/** The widget's icons (24 × 24 view box, 2-unit strokes), drawn with Canvas: no image resources needed. */
internal class IconDrawable(private val kind: Kind, color: Int, private val sizePx: Int) : Drawable() {
    enum class Kind { CLOSE, MIC, STOP, PLAY, PAUSE, TRASH }

    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        this.color = color
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        this.color = color
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        val s = Math.min(b.width(), b.height()) / 24f
        canvas.save()
        canvas.translate(b.left + (b.width() - 24f * s) / 2f, b.top + (b.height() - 24f * s) / 2f)
        canvas.scale(s, s)
        when (kind) {
            Kind.CLOSE -> {
                canvas.drawLine(6f, 6f, 18f, 18f, stroke)
                canvas.drawLine(18f, 6f, 6f, 18f, stroke)
            }
            Kind.MIC -> {
                canvas.drawRoundRect(RectF(9f, 3f, 15f, 14f), 3f, 3f, stroke)
                canvas.drawArc(RectF(5f, 4f, 19f, 18f), 0f, 180f, false, stroke)
                canvas.drawLine(12f, 18f, 12f, 21f, stroke)
            }
            Kind.STOP -> canvas.drawRoundRect(RectF(7f, 7f, 17f, 17f), 2f, 2f, fill)
            Kind.PLAY -> {
                val p = Path()
                p.moveTo(8.5f, 5.6f)
                p.lineTo(8.5f, 18.4f)
                p.lineTo(19.4f, 12f)
                p.close()
                canvas.drawPath(p, fill)
            }
            Kind.PAUSE -> {
                canvas.drawRoundRect(RectF(7f, 5.5f, 10.6f, 18.5f), 1f, 1f, fill)
                canvas.drawRoundRect(RectF(13.4f, 5.5f, 17f, 18.5f), 1f, 1f, fill)
            }
            Kind.TRASH -> {
                canvas.drawLine(4.5f, 7f, 19.5f, 7f, stroke)
                canvas.drawLine(10f, 11f, 10f, 17f, stroke)
                canvas.drawLine(14f, 11f, 14f, 17f, stroke)
                val p = Path()
                p.moveTo(6.5f, 7f)
                p.lineTo(7.3f, 18.2f)
                p.quadTo(7.5f, 20f, 9.3f, 20f)
                p.lineTo(14.7f, 20f)
                p.quadTo(16.5f, 20f, 16.7f, 18.2f)
                p.lineTo(17.5f, 7f)
                p.moveTo(9.5f, 7f)
                p.lineTo(9.5f, 4.5f)
                p.lineTo(14.5f, 4.5f)
                p.lineTo(14.5f, 7f)
                canvas.drawPath(p, stroke)
            }
        }
        canvas.restore()
    }

    override fun setAlpha(alpha: Int) {
        stroke.alpha = alpha
        fill.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        stroke.colorFilter = colorFilter
        fill.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    override fun getIntrinsicWidth(): Int = sizePx
    override fun getIntrinsicHeight(): Int = sizePx
}

/** The retainwise mark (public/assets/brand/logo-mark.svg), always in the brand blue: the "Powered by" line. */
internal class MarkDrawable(private val w: Int, private val h: Int) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF2846EB.toInt(); style = Paint.Style.FILL }
    private val path = Path()

    override fun draw(canvas: Canvas) {
        val x = bounds.width() / 80f
        val y = bounds.height() / 60f
        path.reset()
        path.moveTo(40 * x, 0f); path.lineTo(0f, 40 * y); path.lineTo(23.6f * x, 40 * y); path.close()
        path.moveTo(40 * x, 0f); path.lineTo(80 * x, 40 * y); path.lineTo(56 * x, 40 * y); path.lineTo(40 * x, 60 * y); path.close()
        canvas.save()
        canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
        canvas.drawPath(path, paint)
        canvas.restore()
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    override fun getIntrinsicWidth(): Int = w
    override fun getIntrinsicHeight(): Int = h
}

/** A white tick on a green circle: the answer is given. */
internal class TickDrawable(private val sizePx: Int) : Drawable() {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1F9D55.toInt(); style = Paint.Style.FILL }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt(); style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }

    override fun draw(canvas: Canvas) {
        val s = bounds.width().toFloat()
        val x = bounds.left.toFloat()
        val y = bounds.top.toFloat()
        canvas.drawCircle(x + s / 2, y + s / 2, s / 2, fill)
        line.strokeWidth = s * 0.09f
        val p = Path()
        p.moveTo(x + s * 0.30f, y + s * 0.52f); p.lineTo(x + s * 0.44f, y + s * 0.66f); p.lineTo(x + s * 0.71f, y + s * 0.37f)
        canvas.drawPath(p, line)
    }

    override fun setAlpha(alpha: Int) { fill.alpha = alpha; line.alpha = alpha }
    override fun setColorFilter(colorFilter: ColorFilter?) { fill.colorFilter = colorFilter; line.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    override fun getIntrinsicWidth(): Int = sizePx
    override fun getIntrinsicHeight(): Int = sizePx
}


/** The voice note waveform: 28 rounded bars, newest on the right while recording; played part in the brand colour. */
internal class WaveView(context: Context, private val p: Palette) : View(context) {
    private var values = FloatArray(BARS)
    private var progress: Float? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    init {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** progress null: every bar in the brand colour (recording). Otherwise bars up to it are, the rest are muted. */
    fun set(v: FloatArray, progress: Float?) {
        values = v
        this.progress = progress
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val n = BARS
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val bar = Math.max(2f, p.dp(3).toFloat())
        val gap = if (n > 1) (w - n * bar) / (n - 1) else 0f
        val r = bar / 2f
        for (j in 0 until n) {
            val v = if (j < values.size) Math.max(0f, Math.min(1f, values[j])) else 0f
            val bh = Math.max(p.dp(3).toFloat(), h * (0.12f + 0.88f * v))
            val x = j * (bar + gap)
            rect.set(x, (h - bh) / 2f, x + bar, (h + bh) / 2f)
            val pr = progress
            val on = pr == null || (j + 0.5f) / n <= pr
            paint.color = if (on) p.accent else p.withAlpha(p.muted, 0.4f)
            canvas.drawRoundRect(rect, r, r, paint)
        }
    }

    companion object {
        const val BARS = 28
    }
}

/** A ScrollView that stops growing at a maximum height (long surveys or very large text still fit the screen). */
internal class MaxHeightScrollView(context: Context, private val maxHeightPx: Int) : ScrollView(context) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        var spec = heightMeasureSpec
        if (maxHeightPx > 0) {
            val mode = MeasureSpec.getMode(heightMeasureSpec)
            val size = MeasureSpec.getSize(heightMeasureSpec)
            val limit = if (mode == MeasureSpec.UNSPECIFIED) maxHeightPx else Math.min(size, maxHeightPx)
            spec = MeasureSpec.makeMeasureSpec(limit, MeasureSpec.AT_MOST)
        }
        super.onMeasure(widthMeasureSpec, spec)
    }
}
