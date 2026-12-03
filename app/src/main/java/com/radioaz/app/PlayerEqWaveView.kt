package com.radioaz.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.core.graphics.ColorUtils
import kotlin.math.PI
import kotlin.math.sin

class PlayerEqWaveView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var phase: Float = 0f
    private var amplitudeScale: Float = 0.25f
    private var isAnimating: Boolean = false
    private var accentColor: Int = Color.parseColor("#3B82F6")

    private val path = Path()
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val animator = ValueAnimator.ofFloat(0f, (2.0 * PI).toFloat()).apply {
        duration = 2600L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            phase = it.animatedValue as Float
            if (isAnimating && amplitudeScale < 1.0f) {
                amplitudeScale = (amplitudeScale + 0.06f).coerceAtMost(1.0f)
            }
            invalidate()
        }
    }

    fun setAccentColor(color: Int) {
        accentColor = color
        invalidate()
    }

    fun setAnimating(active: Boolean) {
        post {
            if (isAnimating == active) return@post
            isAnimating = active
            if (active) {
                if (!animator.isStarted) animator.start()
            } else {
                animator.cancel()
                amplitudeScale = 0.22f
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

        val midY = h * 0.56f
        val maxAmp = h * 0.34f * amplitudeScale

        val waveColors = intArrayOf(
            ColorUtils.blendARGB(Color.parseColor("#00B5E2"), accentColor, 0.35f),
            ColorUtils.blendARGB(Color.parseColor("#EF3340"), accentColor, 0.35f),
            ColorUtils.blendARGB(Color.parseColor("#509E2F"), accentColor, 0.35f)
        )

        val steps = 44
        val dx = w / steps

        for (layer in 0 until 3) {
            val baseColor = waveColors[layer]
            val strokeAlpha = when (layer) {
                0 -> 68
                1 -> 54
                else -> 46
            }
            val fillAlpha = when (layer) {
                0 -> 26
                1 -> 20
                else -> 18
            }

            linePaint.strokeWidth = (2.2f - layer * 0.35f) * resources.displayMetrics.density
            linePaint.shader = LinearGradient(
                0f, 0f, w, 0f,
                intArrayOf(
                    Color.TRANSPARENT,
                    ColorUtils.setAlphaComponent(baseColor, strokeAlpha),
                    ColorUtils.setAlphaComponent(baseColor, strokeAlpha),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.18f, 0.82f, 1f),
                Shader.TileMode.CLAMP
            )

            fillPaint.shader = LinearGradient(
                0f, midY - maxAmp, 0f, h,
                ColorUtils.setAlphaComponent(baseColor, fillAlpha),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )

            val freq1 = 1.8f + layer * 0.55f
            val freq2 = 3.1f + layer * 0.7f
            val phaseShift = layer * 1.45f

            path.reset()
            for (i in 0..steps) {
                val x = i * dx
                val normX = i.toFloat() / steps
                val envelope = sin(normX * PI).toFloat()
                val s1 = sin((normX * freq1 * 2.0 * PI) + phase + phaseShift).toFloat()
                val s2 = sin((normX * freq2 * 2.0 * PI) - phase * 1.35 + phaseShift).toFloat()
                val y = midY + (s1 * 0.62f + s2 * 0.38f) * maxAmp * envelope
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }

            canvas.drawPath(path, linePaint)

            path.lineTo(w, h)
            path.lineTo(0f, h)
            path.close()
            canvas.drawPath(path, fillPaint)
        }
    }
}
