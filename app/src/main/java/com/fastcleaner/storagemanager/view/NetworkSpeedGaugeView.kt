package com.fastcleaner.storagemanager.view

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.animation.OvershootInterpolator
import androidx.core.content.ContextCompat
import com.fastcleaner.storagemanager.R
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

class NetworkSpeedGaugeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 26f
        color = ContextCompat.getColor(context, R.color.feature_gauge_track)
        strokeCap = Paint.Cap.ROUND
    }

    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f
        color = ContextCompat.getColor(context, R.color.feature_gauge_tick)
        strokeCap = Paint.Cap.ROUND
    }

    private val needlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 12f
        color = ContextCompat.getColor(context, R.color.feature_gauge_needle)
        strokeCap = Paint.Cap.ROUND
    }

    private val hubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.feature_gauge_hub)
    }

    private val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 12f
        color = ContextCompat.getColor(context, R.color.feature_gauge_accent)
        strokeCap = Paint.Cap.ROUND
    }

    private val arcRect = RectF()
    private var displaySpeedMbps = 0.0
    private val maxSpeedMbps = 20.0
    private var needleAnimator: ValueAnimator? = null

    fun setSpeedMbps(speedMbps: Double) {
        val targetSpeed = speedMbps.coerceIn(0.0, maxSpeedMbps)
        if (targetSpeed == displaySpeedMbps) return
        needleAnimator?.cancel()
        needleAnimator = ValueAnimator.ofFloat(displaySpeedMbps.toFloat(), targetSpeed.toFloat()).apply {
            duration = if (targetSpeed == 0.0) 260L else 620L
            interpolator = OvershootInterpolator(0.55f)
            addUpdateListener { animator ->
                displaySpeedMbps = (animator.animatedValue as Float).toDouble()
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        needleAnimator?.cancel()
        needleAnimator = null
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = min(width, height).toFloat()
        val strokeInset = 36f
        arcRect.set(strokeInset, strokeInset, width - strokeInset, height - strokeInset)

        canvas.drawArc(arcRect, 150f, 240f, false, arcPaint)
        drawTicks(canvas)
        drawNeedle(canvas)
    }

    private fun drawTicks(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f + 28f
        val radius = min(width, height) / 2f - 52f
        for (index in 0..8) {
            val angleDeg = 150f + 30f * index
            val angleRad = Math.toRadians(angleDeg.toDouble())
            val startX = (cx + cos(angleRad) * (radius - 18)).toFloat()
            val startY = (cy + sin(angleRad) * (radius - 18)).toFloat()
            val endX = (cx + cos(angleRad) * radius).toFloat()
            val endY = (cy + sin(angleRad) * radius).toFloat()
            canvas.drawLine(startX, startY, endX, endY, tickPaint)
        }
    }

    private fun drawNeedle(canvas: Canvas) {
        val progress = mapSpeedToGaugeProgress(displaySpeedMbps).toFloat()
        val angleDeg = 150f + 240f * progress
        val angleRad = Math.toRadians(angleDeg.toDouble())
        val cx = width / 2f
        val cy = height / 2f + 28f
        val radius = min(width, height) / 2f - 88f

        val endX = (cx + cos(angleRad) * radius).toFloat()
        val endY = (cy + sin(angleRad) * radius).toFloat()

        val accentX = (cx + cos(angleRad) * (radius - 16)).toFloat()
        val accentY = (cy + sin(angleRad) * (radius - 16)).toFloat()

        canvas.drawLine(cx, cy, accentX, accentY, accentPaint)
        canvas.drawLine(cx, cy, endX, endY, needlePaint)
        canvas.drawCircle(cx, cy, 14f, hubPaint)
    }

    private fun mapSpeedToGaugeProgress(speedMbps: Double): Double {
        val clampedSpeed = speedMbps.coerceIn(0.0, maxSpeedMbps)
        return when {
            clampedSpeed <= 0.3 -> {
                // Reserve a very large part of the dial for ultra-low speed so weak connections still move dramatically.
                (clampedSpeed / 0.3) * 0.3
            }
            clampedSpeed <= 1.0 -> {
                val segmentProgress = ((clampedSpeed - 0.3) / 0.7).coerceIn(0.0, 1.0)
                0.3 + segmentProgress * 0.2
            }
            else -> {
                val remainingProgress = 0.5
                val normalizedRemaining = ((clampedSpeed - 1.0) / (maxSpeedMbps - 1.0)).coerceIn(0.0, 1.0)
                0.5 + normalizedRemaining * remainingProgress
            }
        }
    }
}
