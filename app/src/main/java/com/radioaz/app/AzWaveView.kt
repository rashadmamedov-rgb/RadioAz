package com.radioaz.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.sin

class AzWaveView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    // Цвета флага Азербайджана: голубой, красный, зелёный
    private val barColors = intArrayOf(
        Color.parseColor("#00B5E2"),
        Color.parseColor("#00B5E2"),
        Color.parseColor("#EF3340"),
        Color.parseColor("#509E2F"),
        Color.parseColor("#509E2F")
    )

    private val baseHeights = floatArrayOf(0.40f, 0.72f, 0.95f, 0.68f, 0.38f)
    private val phaseOffsets = floatArrayOf(0.0f, 1.1f, 2.2f, 3.3f, 4.4f)

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val rect = RectF()

    private var phase = 0f
    private var isAnimating = false

    private val animator = ValueAnimator.ofFloat(0f, (2.0 * Math.PI).toFloat()).apply {
        duration = 1100L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            phase = it.animatedValue as Float
            invalidate()
        }
    }

    fun setAnimating(active: Boolean) {
        post {
            if (isAnimating == active) return@post
            isAnimating = active
            if (active) {
                if (!animator.isStarted) animator.start()
            } else {
                animator.cancel()
                phase = 0f
                invalidate()
            }
        }
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val count = barColors.size
        val gap = w * 0.08f
        val barWidth = (w - gap * (count + 1)) / count
        val radius = barWidth / 2f

        for (i in 0 until count) {
            val factor = if (isAnimating) {
                val wave = (sin((phase + phaseOffsets[i]).toDouble()).toFloat() + 1f) * 0.5f
                0.24f + wave * 0.74f
            } else {
                baseHeights[i]
            }
            val barH = (h * factor).coerceAtLeast(barWidth)
            val left = gap + i * (barWidth + gap)
            val top = (h - barH) / 2f
            rect.set(left, top, left + barWidth, top + barH)
            paint.color = barColors[i]
            canvas.drawRoundRect(rect, radius, radius, paint)
        }
    }
}
