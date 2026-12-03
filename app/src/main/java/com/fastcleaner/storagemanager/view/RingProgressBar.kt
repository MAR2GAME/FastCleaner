package com.fastcleaner.storagemanager.view


import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.View
import androidx.annotation.ColorInt
import androidx.core.content.ContextCompat
import com.fastcleaner.storagemanager.R

import kotlin.apply

import kotlin.math.min
import kotlin.ranges.coerceIn

class RingProgressBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    companion object {
        private const val DEFAULT_STROKE_WIDTH = 40f
        private const val DEFAULT_MAX_PROGRESS = 100f
        private const val DEFAULT_START_ANGLE = -90f
        private const val DEFAULT_FULL_CIRCLE = 360f
    }

    // 画笔对象
    private val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = DEFAULT_STROKE_WIDTH
        color = ContextCompat.getColor(context, R.color.progress_bg)
    }

    private val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = DEFAULT_STROKE_WIDTH
        strokeCap = Paint.Cap.ROUND
        color = ContextCompat.getColor(context, R.color.progress_color)
    }

    // 可选：文本绘制
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 40f
        color = ContextCompat.getColor(context, R.color.black)
       typeface = Typeface.DEFAULT_BOLD
    }

    // 缓存对象
    private val rectF = RectF()
    private val centerPoint = PointF()

    // 进度属性
    private var progress = 0f
    private var max = DEFAULT_MAX_PROGRESS
    private var radius = 0f
    private var showText = false

    init {
        processAttributes(attrs, defStyleAttr)
    }

    private fun processAttributes(attrs: AttributeSet?, defStyleAttr: Int) {
        attrs ?: return

        val typedArray = context.obtainStyledAttributes(
            attrs, R.styleable.RingProgressBar, defStyleAttr, 0
        )

        try {
            progress = typedArray.getFloat(R.styleable.RingProgressBar_progress, 0f)
            max = typedArray.getFloat(R.styleable.RingProgressBar_max, DEFAULT_MAX_PROGRESS)

            val strokeWidth = typedArray.getDimension(
                R.styleable.RingProgressBar_strokeWidth, DEFAULT_STROKE_WIDTH
            )
            setStrokeWidth(strokeWidth)

            val progressColor = typedArray.getColor(
                R.styleable.RingProgressBar_progressColor,
                ContextCompat.getColor(context, R.color.progress_color)
            )
            setProgressColor(progressColor)

            val bgColor = typedArray.getColor(
                R.styleable.RingProgressBar_rp_backgroundColor,
                ContextCompat.getColor(context, R.color.progress_bg)
            )
            setRgBackgroundColor(bgColor)
            showText = typedArray.getBoolean(R.styleable.RingProgressBar_showText, false)

        } finally {
            typedArray.recycle()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateDrawingParameters()
    }

    private fun updateDrawingParameters() {
        val width = width.toFloat()
        val height = height.toFloat()

        centerPoint.set(width / 2, height / 2)
        radius = min(width, height) / 2 - progressPaint.strokeWidth / 2

        rectF.set(
            centerPoint.x - radius,
            centerPoint.y - radius,
            centerPoint.x + radius,
            centerPoint.y + radius
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        // 绘制背景圆环
        canvas.drawCircle(centerPoint.x, centerPoint.y, radius, backgroundPaint)

        // 绘制进度圆环
        val sweepAngle = DEFAULT_FULL_CIRCLE * progress / max
        if (sweepAngle > 0) {
            canvas.drawArc(rectF, DEFAULT_START_ANGLE, sweepAngle, false, progressPaint)
        }

        // 可选：绘制进度文本
        if (showText) {
            drawProgressText(canvas)
        }
    }

    private fun drawProgressText(canvas: Canvas) {
        val progressText = "${progress.toInt()}%"
        val textY = centerPoint.y - (textPaint.descent() + textPaint.ascent()) / 2
        canvas.drawText(progressText, centerPoint.x, textY, textPaint)
    }

    // region 公共方法
    fun setProgress(progress: Float) {
        this.progress = progress.coerceIn(0f, max)
        invalidate()
    }

    fun getProgress(): Float = progress

    fun setMax(max: Float) {
        require(max > 0) { "Max progress must be greater than 0" }
        this.max = max
        if (progress > max) {
            progress = max
        }
        invalidate()
    }

    fun getMax(): Float = max

    fun setProgressColor(@ColorInt color: Int) {
        progressPaint.color = color
        invalidate()
    }

    fun setRgBackgroundColor(@ColorInt color: Int) {
        backgroundPaint.color = color
        invalidate()
    }

    fun setStrokeWidth(width: Float) {
        require(width > 0) { "Stroke width must be greater than 0" }
        progressPaint.strokeWidth = width
        backgroundPaint.strokeWidth = width
        updateDrawingParameters()
        invalidate()
    }

    fun setShowText(show: Boolean) {
        showText = show
        invalidate()
    }

    fun setTextSize(size: Float) {
        textPaint.textSize = size
        invalidate()
    }

    fun setTextColor(@ColorInt color: Int) {
        textPaint.color = color
        invalidate()
    }
    // endregion

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desiredSize = (DEFAULT_STROKE_WIDTH * 4).toInt()

        val width = resolveSize(desiredSize, widthMeasureSpec)
        val height = resolveSize(desiredSize, heightMeasureSpec)

        setMeasuredDimension(width, height)
    }
}