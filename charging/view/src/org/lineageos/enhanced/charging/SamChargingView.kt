/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.charging

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.util.AttributeSet
import android.widget.ImageView
import java.text.NumberFormat
import kotlin.math.cos
import kotlin.math.sin

/**
 * SAM inside the charging ring, with the battery level below. Draws nothing else. Use it as a
 * square without padding.
 *
 * Redraws itself only while the ring fills and while it fades. In between, only SAM moves.
 */
class SamChargingView
@JvmOverloads
constructor(context: Context, attrs: AttributeSet? = null) : ImageView(context, attrs) {

    private val paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeCap = Paint.Cap.ROUND
            strokeWidth = RING_STROKE
            textAlign = Paint.Align.CENTER
            textSize = TEXT_SIZE
            typeface = Typeface.create(Typeface.DEFAULT, 600, false)
        }
    // x and y of every dot of the track, from the bottom
    private val track =
        FloatArray(TRACK_DOTS * 2) { i ->
            val angle = Math.PI / 2 + (i / 2) * 2 * Math.PI / TRACK_DOTS
            CENTER + RING_RADIUS * (if (i % 2 == 0) cos(angle) else sin(angle)).toFloat()
        }

    private var level = 0
    private var label = ""
    private var ringColor = MINT
    private var fill = 1f

    private var startTime = 0L
    private var fadeStart = 0L
    private var onEnd: Runnable? = null

    var isPlaying = false
        private set

    private val tick = Runnable { advance() }
    private val end = Runnable { finish() }

    init {
        scaleType = ScaleType.FIT_CENTER
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        setLevel(0)
    }

    /** Can change at any time, also while playing. */
    fun setLevel(percent: Int) {
        level = percent.coerceIn(0, 100)
        label =
            NumberFormat.getPercentInstance(resources.configuration.locales[0])
                .format(level / 100.0)
        invalidate()
    }

    fun setRingColor(color: Int) {
        ringColor = color
        invalidate()
    }

    /** Shows everything at rest. */
    fun show(still: Drawable) {
        stop()
        setImageDrawable(still)
    }

    /**
     * Plays once and then calls [onEnd]. A drawable that is not animated stays at rest until then,
     * without any motion or fade.
     */
    fun play(artwork: Drawable, fadeStart: Long, onEnd: Runnable) {
        stop()
        this.fadeStart = fadeStart
        this.onEnd = onEnd
        isPlaying = true
        setImageDrawable(artwork)
        if (artwork is AnimatedImageDrawable) {
            fill = 0f
            artwork.repeatCount = 0
            artwork.start()
            startTime = SystemClock.uptimeMillis()
            postOnAnimation(tick)
        } else {
            postDelayed(end, fadeStart)
        }
    }

    /** Stops at once, does not call the end callback and releases the artwork. */
    fun stop() {
        removeCallbacks(tick)
        removeCallbacks(end)
        (drawable as? AnimatedImageDrawable)?.stop()
        setImageDrawable(null)
        isPlaying = false
        onEnd = null
        fill = 1f
        alpha = 1f
        invalidate()
    }

    private fun advance() {
        if (!isPlaying) return
        val elapsed = SystemClock.uptimeMillis() - startTime
        fill = ChargingTimeline.fill(elapsed)
        when {
            elapsed < ChargingTimeline.FILL_END -> {
                invalidate()
                postOnAnimation(tick)
            }
            elapsed < fadeStart -> {
                invalidate()
                postDelayed(tick, fadeStart - elapsed)
            }
            elapsed < fadeStart + ChargingTimeline.FADE -> {
                alpha = ChargingTimeline.alpha(elapsed, fadeStart)
                postOnAnimation(tick)
            }
            else -> {
                alpha = 0f
                finish()
            }
        }
    }

    private fun finish() {
        isPlaying = false
        val callback = onEnd
        onEnd = null
        callback?.run()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val side = minOf(width, height).toFloat()
        val save = canvas.save()
        canvas.translate((width - side) / 2f, (height - side) / 2f)
        canvas.scale(side / DESIGN_SIZE, side / DESIGN_SIZE)

        paint.style = Paint.Style.FILL
        paint.color = TRACK
        for (i in 0 until TRACK_DOTS) {
            canvas.drawCircle(track[2 * i], track[2 * i + 1], if (i % 5 == 0) 1.8f else 1.1f, paint)
        }
        val sweep = 360f * level / 100f * fill
        if (sweep > 0f) {
            paint.style = Paint.Style.STROKE
            paint.color = ringColor
            canvas.drawArc(RING_START, RING_START, RING_END, RING_END, 90f, sweep, false, paint)
        }
        paint.style = Paint.Style.FILL
        paint.color = TEXT
        canvas.drawText(label, CENTER, TEXT_BASELINE, paint)
        canvas.restoreToCount(save)
    }

    override fun onDetachedFromWindow() {
        stop()
        super.onDetachedFromWindow()
    }

    companion object {
        val MINT = Color.parseColor("#81E9DB")
        private val TRACK = Color.parseColor("#315051")
        private val TEXT = Color.parseColor("#FFF8EB")

        // The artwork is designed on a square of 320 units.
        private const val DESIGN_SIZE = 320f
        private const val CENTER = 160f
        private const val RING_RADIUS = 149f
        private const val RING_START = CENTER - RING_RADIUS
        private const val RING_END = CENTER + RING_RADIUS
        private const val RING_STROKE = 4.5f
        private const val TRACK_DOTS = 100
        private const val TEXT_SIZE = 38f
        private const val TEXT_BASELINE = 269f
    }
}
