package com.radioaz.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin

class AzWaveView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val barColors = intArrayOf(
        Color.parseColor("#00B5E2"),
        Color.parseColor("#00B5E2"),
        Color.parseColor("#EF3340"),
        Color.parseColor("#509E2F"),
        Color.parseColor("#509E2F")
    )

    private val baseHeights = floatArrayOf(0.40f, 0.72f, 0.95f, 0.68f, 0.38f)
    private val phaseOffsets = floatArrayOf(0.0f, 1.1f, 2.2f, 3.3f, 4.4f)

    private val waveColors = intArrayOf(
        Color.parseColor("#00B5E2"),
        Color.parseColor("#EF3340"),
        Color.parseColor("#509E2F"),
        Color.parseColor("#60A5FA")
    )

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val rect = RectF()
    private val wavePath = Path()

    private var phase = 0f
    private var isAnimating = false

    private val animator = ValueAnimator.ofFloat(0f, (2.0 * PI).toFloat()).apply {
        duration = 1400L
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

        val density = resources.displayMetrics.density
        val isWideBackground = w > 90f * density && h > 48f * density

        if (isWideBackground) {
            drawBackgroundWaves(canvas, w, h, density)
        } else {
            drawLogoBars(canvas, w, h)
        }
    }

    private fun drawLogoBars(canvas: Canvas, w: Float, h: Float) {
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

    private fun drawBackgroundWaves(canvas: Canvas, w: Float, h: Float, density: Float) {
        val centerY = h * 0.54f
        val baseAmp = if (isAnimating) h * 0.24f else h * 0.09f
        val step = max(6f, w / 90f)
        val freqs = floatArrayOf(1.6f, 2.2f, 2.8f, 3.5f)
        val speeds = floatArrayOf(1.0f, -1.25f, 1.55f, -0.85f)
        val alphas = if (isAnimating) {
            intArrayOf(145, 130, 125, 110)
        } else {
            intArrayOf(75, 65, 60, 50)
        }

        for (layer in waveColors.indices) {
            wavePath.reset()
            val layerAmp = baseAmp * (0.72f + layer * 0.14f)
            val layerPhase = phase * speeds[layer] + layer * 1.15f
            val cycles = (2.0 * PI * freqs[layer]) / w

            var x = 0f
            var first = true
            while (x <= w + step) {
                val edgeEnvelope = sin((x / w).coerceIn(0f, 1f) * PI).toFloat()
                val mod = if (isAnimating) {
                    0.72f + 0.28f * sin((phase * 0.7f + x * 0.012f + layer).toDouble()).toFloat()
                } else {
                    0.65f
                }
                val y = centerY + sin(x * cycles + layerPhase).toFloat() * layerAmp * edgeEnvelope * mod
                if (first) {
                    wavePath.moveTo(x, y)
                    first = false
                } else {
                    wavePath.lineTo(x, y)
                }
                x += step
            }

            strokePaint.color = waveColors[layer]
            strokePaint.alpha = alphas[layer]
            strokePaint.strokeWidth = (if (layer == 0) 3.2f else 2.4f) * density
            canvas.drawPath(wavePath, strokePaint)
        }
    }
}
