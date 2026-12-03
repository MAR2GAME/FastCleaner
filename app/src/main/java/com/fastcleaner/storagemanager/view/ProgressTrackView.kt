package com.fastcleaner.storagemanager.view

import android.animation.Animator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.util.TypedValue
import android.view.View
import android.view.animation.LinearInterpolator
import com.fastcleaner.storagemanager.R

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 自定义进度条：支持可配置数量的圆，每两个圆之间由横向矩形条连接。
 * 支持 0-100 进度，可带动画，可监听：
 * - 填充开始（整体进度开始变化）
 * - 进度变化
 * - 每个圆开始被填充（填充线进入圆的左边缘）
 * - 每个圆完全填充（填充线超过圆的右边缘）
 */
class ProgressTrackView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var circleCount = DEFAULT_CIRCLE_COUNT

    private var circleSizePx = 0f
    private var connectorWidthPx = 0f
    private var connectorHeightPx = 0f
    private var circleRadius = 0f
    private var circleDiameter = 0f

    private var defaultColor = 0
    private var fillColor = 0

    private var progress = 0
    private var animDuration = DEFAULT_ANIM_DURATION
    private var progressAnimator: ValueAnimator? = null
    private var progressListener: OnProgressChangeListener? = null
    private var circleFillListener: OnCircleFillListener? = null
    private var circleStartFillListener: OnCircleStartFillListener? = null
    private var fillStartListener: OnFillStartListener? = null

    private val defaultPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private val elements = mutableListOf<Element>()
    private var firstElementLeft = 0f
    private var theoreticalTotalWidth = 0f

    // 记录每个圆的填充完成状态（已触发 onCircleFilled）
    private lateinit var lastCircleFillState: BooleanArray
    // 记录每个圆的开始填充状态（已触发 onCircleStartFill）
    private lateinit var lastCircleStartFillState: BooleanArray

    init {
        init(context, attrs)
    }

    private fun init(context: Context, attrs: AttributeSet?) {
        circleSizePx = dp2px(context, DEFAULT_CIRCLE_SIZE_DP)
        connectorWidthPx = dp2px(context, DEFAULT_CONNECTOR_WIDTH_DP)
        connectorHeightPx = dp2px(context, DEFAULT_CONNECTOR_HEIGHT_DP)
        circleDiameter = circleSizePx
        circleRadius = circleSizePx / 2f

        if (attrs != null) {
            val ta = context.obtainStyledAttributes(attrs, R.styleable.ProgressTrackView)
            defaultColor = ta.getColor(R.styleable.ProgressTrackView_trackDefaultColor, DEFAULT_COLOR_DEFAULT)
            fillColor = ta.getColor(R.styleable.ProgressTrackView_trackFillColor, DEFAULT_COLOR_FILL)
            animDuration = ta.getInt(R.styleable.ProgressTrackView_trackAnimDuration, DEFAULT_ANIM_DURATION.toInt()).toLong()
            progress = ta.getInt(R.styleable.ProgressTrackView_trackProgress, 0)
            circleCount = ta.getInt(R.styleable.ProgressTrackView_circleCount, DEFAULT_CIRCLE_COUNT)
            ta.recycle()
        } else {
            defaultColor = DEFAULT_COLOR_DEFAULT
            fillColor = DEFAULT_COLOR_FILL
        }

        if (circleCount < 2) circleCount = 2

        defaultPaint.color = defaultColor
        fillPaint.color = fillColor

        progress = clamp(progress, 0, 100)
        lastCircleFillState = BooleanArray(circleCount) { false }
        lastCircleStartFillState = BooleanArray(circleCount) { false }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val connectorCount = circleCount - 1
        val contentWidth = paddingLeft + paddingRight +
                circleCount * circleDiameter + connectorCount * connectorWidthPx
        val contentHeight = paddingTop + paddingBottom + max(circleDiameter, connectorHeightPx)
        val measuredWidth = resolveSize(ceil(contentWidth).toInt(), widthMeasureSpec)
        val measuredHeight = resolveSize(ceil(contentHeight).toInt(), heightMeasureSpec)
        setMeasuredDimension(measuredWidth, measuredHeight)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        calculateElementsPosition()
        recalculateCircleStates()
    }

    fun stopAnimation() {
        cancelAnimation()
    }

    private fun calculateElementsPosition() {
        elements.clear()
        val viewWidth = width
        if (viewWidth <= 0) return

        val connectorCount = circleCount - 1
        val totalContentWidth = circleCount * circleDiameter + connectorCount * connectorWidthPx
        val availableWidth = viewWidth - paddingLeft - paddingRight
        var startX = paddingLeft + (availableWidth - totalContentWidth) / 2f
        startX = max(startX, paddingLeft.toFloat()).toInt().toFloat()

        val centerY = (paddingTop + max(circleDiameter, connectorHeightPx) / 2f).toInt().toFloat()

        var overlap = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, 2f,
            resources.displayMetrics
        )
        overlap = max(overlap, 1f)

        val circleLefts = FloatArray(circleCount)
        for (i in 0 until circleCount) {
            circleLefts[i] = startX + i * (circleDiameter + connectorWidthPx)
        }

        var firstLeft = 0f

        for (i in 0 until circleCount) {
            val circleLeft = circleLefts[i]
            val circleRight = circleLeft + circleDiameter
            val circleTop = centerY - circleRadius
            val circleBottom = centerY + circleRadius
            val circleRect = RectF(circleLeft, circleTop, circleRight, circleBottom)
            elements.add(Element(ElementType.CIRCLE, circleRect))

            if (i == 0) firstLeft = circleLeft

            if (i < circleCount - 1) {
                val nextCircleLeft = circleLefts[i + 1]
                val connectorLeft = circleRight - overlap
                val connectorRight = nextCircleLeft + overlap
                val connectorTop = centerY - connectorHeightPx / 2f
                val connectorBottom = centerY + connectorHeightPx / 2f
                val connectorRect = RectF(connectorLeft, connectorTop, connectorRight, connectorBottom)
                elements.add(Element(ElementType.CONNECTOR, connectorRect))
            }
        }

        firstElementLeft = firstLeft
        theoreticalTotalWidth = circleCount * circleDiameter + connectorCount * connectorWidthPx
    }

    private fun recalculateCircleStates() {
        if (!::lastCircleFillState.isInitialized || lastCircleFillState.size != circleCount) {
            lastCircleFillState = BooleanArray(circleCount) { false }
            lastCircleStartFillState = BooleanArray(circleCount) { false }
        }
        val fillFraction = progress / 100f
        val fillEndX = firstElementLeft + theoreticalTotalWidth * fillFraction
        var circleIndex = 0
        for (element in elements) {
            if (element.type == ElementType.CIRCLE) {
                val isFilled = fillEndX >= element.rect.right - EPSILON
                val isStarted = fillEndX >= element.rect.left + EPSILON
                lastCircleFillState[circleIndex] = isFilled
                lastCircleStartFillState[circleIndex] = isStarted
                circleIndex++
                if (circleIndex >= circleCount) break
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (elements.isEmpty()) {
            calculateElementsPosition()
            if (elements.isEmpty()) return
        }

        for (element in elements) {
            drawDefault(canvas, element)
        }

        val fillFraction = clamp(progress / 100f, 0f, 1f)
        val fillEndX = firstElementLeft + theoreticalTotalWidth * fillFraction

        for (element in elements) {
            drawFill(canvas, element, fillEndX)
        }
    }

    private fun drawDefault(canvas: Canvas, element: Element) {
        if (element.type == ElementType.CIRCLE) {
            canvas.drawCircle(element.rect.centerX(), element.rect.centerY(), circleRadius, defaultPaint)
        } else {
            canvas.drawRect(element.rect, defaultPaint)
        }
    }

    private fun drawFill(canvas: Canvas, element: Element, fillEndX: Float) {
        if (element.type == ElementType.CIRCLE) {
            val rect = element.rect
            val left = rect.left
            val right = rect.right
            if (fillEndX <= left + EPSILON) return
            if (fillEndX >= right - EPSILON) {
                canvas.drawCircle(rect.centerX(), rect.centerY(), circleRadius, fillPaint)
                return
            }
            canvas.save()
            canvas.clipRect(left, rect.top, fillEndX, rect.bottom)
            canvas.drawCircle(rect.centerX(), rect.centerY(), circleRadius, fillPaint)
            canvas.restore()
        } else {
            val rect = element.rect
            if (fillEndX > rect.left + EPSILON) {
                val fillRight = min(fillEndX, rect.right)
                if (fillRight > rect.left + EPSILON) {
                    canvas.drawRect(rect.left, rect.top, fillRight, rect.bottom, fillPaint)
                }
            }
        }
    }

    // ==================== 公开 API ====================

    fun setProgress(progress: Int) {
        cancelAnimation()
        val newProgress = clamp(progress, 0, 100)
        if (this.progress != newProgress) {
            notifyFillStart(this.progress, newProgress)
            this.progress = newProgress
            notifyProgressChanged()
            invalidate()
        }
    }

    fun setProgressWithAnimation(targetProgress: Int, durationMs: Long) {
        cancelAnimation()
        val start = this.progress
        val end = clamp(targetProgress, 0, 100)
        if (start == end) return
        if (durationMs <= 0) {
            setProgress(end)
            return
        }
        notifyFillStart(start, end)
        progressAnimator = ValueAnimator.ofFloat(start.toFloat(), end.toFloat()).apply {
            duration = durationMs
            interpolator = LinearInterpolator()
            addUpdateListener { animation ->
                val animated = animation.animatedValue as Float
                this@ProgressTrackView.progress = animated.roundToInt()
                notifyProgressChanged()
                invalidate()
            }
            addListener(object : Animator.AnimatorListener {
                override fun onAnimationStart(animation: Animator) {}
                override fun onAnimationEnd(animation: Animator) {
                    if (this@ProgressTrackView.progress != end) {
                        this@ProgressTrackView.progress = end
                        notifyProgressChanged()
                        invalidate()
                    }
                }
                override fun onAnimationCancel(animation: Animator) {}
                override fun onAnimationRepeat(animation: Animator) {}
            })
            start()
        }
    }

    fun startFillAnimation() {
        setProgressWithAnimation(100, animDuration)
    }

    fun setAnimDuration(durationMs: Long) {
        this.animDuration = max(0, durationMs)
    }

    fun getProgress(): Int = progress

    fun setCircleCount(count: Int) {
        val newCount = max(2, count)
        if (this.circleCount != newCount) {
            this.circleCount = newCount
            lastCircleFillState = BooleanArray(circleCount) { false }
            lastCircleStartFillState = BooleanArray(circleCount) { false }
            requestLayout()
        }
    }

    fun getCircleCount(): Int = circleCount

    fun setOnProgressChangeListener(listener: OnProgressChangeListener?) {
        this.progressListener = listener
    }

    fun removeOnProgressChangeListener() {
        progressListener = null
    }

    fun setOnCircleFillListener(listener: OnCircleFillListener?) {
        this.circleFillListener = listener
    }

    fun removeOnCircleFillListener() {
        circleFillListener = null
    }

    fun setOnCircleStartFillListener(listener: OnCircleStartFillListener?) {
        this.circleStartFillListener = listener
    }

    fun removeOnCircleStartFillListener() {
        circleStartFillListener = null
    }

    fun setOnFillStartListener(listener: OnFillStartListener?) {
        this.fillStartListener = listener
    }

    fun removeOnFillStartListener() {
        fillStartListener = null
    }

    fun setDefaultColor(color: Int) {
        defaultColor = color
        defaultPaint.color = color
        invalidate()
    }

    fun setFillColor(color: Int) {
        fillColor = color
        fillPaint.color = color
        invalidate()
    }

    override fun onDetachedFromWindow() {
        cancelAnimation()
        progressListener = null
        circleFillListener = null
        circleStartFillListener = null
        fillStartListener = null
        super.onDetachedFromWindow()
    }

    private fun cancelAnimation() {
        progressAnimator?.cancel()
        progressAnimator = null
    }

    private fun clamp(value: Int, min: Int, max: Int): Int = maxOf(min, minOf(max, value))
    private fun clamp(value: Float, min: Float, max: Float): Float = maxOf(min, minOf(max, value))

    private fun notifyProgressChanged() {
        progressListener?.onProgressChanged(this, progress)

        val fillFraction = progress / 100f
        val fillEndX = firstElementLeft + theoreticalTotalWidth * fillFraction

        var circleIndex = 0
        for (element in elements) {
            if (element.type == ElementType.CIRCLE) {
                val left = element.rect.left
                val right = element.rect.right

                // 检测开始填充（填充线进入圆的左边缘）
                val isStarted = fillEndX >= left + EPSILON
                if (isStarted && !lastCircleStartFillState[circleIndex]) {
                    circleStartFillListener?.onCircleStartFill(circleIndex)
                }
                lastCircleStartFillState[circleIndex] = isStarted

                // 检测完全填充（填充线超过圆的右边缘）
                val isFilled = fillEndX >= right - EPSILON
                if (isFilled && !lastCircleFillState[circleIndex]) {
                    circleFillListener?.onCircleFilled(circleIndex)
                }
                lastCircleFillState[circleIndex] = isFilled

                circleIndex++
                if (circleIndex >= circleCount) break
            }
        }
    }

    private fun notifyFillStart(fromProgress: Int, toProgress: Int) {
        fillStartListener?.onFillStart(this, fromProgress, toProgress)
    }

    private fun dp2px(context: Context, dp: Float): Float {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp, context.resources.displayMetrics)
    }

    private enum class ElementType { CIRCLE, CONNECTOR }
    private class Element(val type: ElementType, val rect: RectF)

    interface OnProgressChangeListener {
        fun onProgressChanged(view: ProgressTrackView, progress: Int)
    }

    interface OnCircleFillListener {
        fun onCircleFilled(circleIndex: Int)
    }

    interface OnCircleStartFillListener {
        /**
         * 当某个圆开始被填充时回调（填充线首次进入圆的左边缘）
         * @param circleIndex 0=第一个圆, 1=第二个圆, ...
         */
        fun onCircleStartFill(circleIndex: Int)
    }

    interface OnFillStartListener {
        /**
         * 当进度开始变化时回调（动画开始或直接设置新进度）
         * @param view 当前视图
         * @param fromProgress 起始进度
         * @param toProgress 目标进度
         */
        fun onFillStart(view: ProgressTrackView, fromProgress: Int, toProgress: Int)
    }

    companion object {
        private const val DEFAULT_CIRCLE_SIZE_DP = 60f
        private const val DEFAULT_CONNECTOR_WIDTH_DP = 30f
        private const val DEFAULT_CONNECTOR_HEIGHT_DP = 15f
        private val DEFAULT_COLOR_DEFAULT = Color.parseColor("#BBBBBB")
        private val DEFAULT_COLOR_FILL = Color.parseColor("#066AFF")
        private const val DEFAULT_ANIM_DURATION = 1000L
        private const val DEFAULT_CIRCLE_COUNT = 4
        private const val EPSILON = 0.001f
    }
}