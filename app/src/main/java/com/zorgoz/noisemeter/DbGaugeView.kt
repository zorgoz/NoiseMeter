package com.zorgoz.noisemeter

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View

class DbGaugeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {
    private val segmentPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val segmentCount = 18
    private val peakTrail = PeakTrail(segmentCount)
    private var trailAnimationScheduled = false
    private var minimumDb = Thresholds.DEFAULT.minimumDb
    private var maximumDb = Thresholds.DEFAULT.maximumDb
    private val fadeUpdate = Runnable {
        trailAnimationScheduled = false
        invalidate()
    }

    var levelDb: Float = 42f
        set(value) {
            field = value.coerceIn(minimumDb, maximumDb)
            updatePeakTrail()
            invalidate()
        }

    fun setThresholds(thresholds: Thresholds) {
        if (!thresholds.isValid) return
        minimumDb = thresholds.minimumDb
        orangeBoundaryDb = thresholds.orangeDb
        redBoundaryDb = thresholds.redDb
        maximumDb = thresholds.maximumDb
        levelDb = levelDb
        invalidate()
    }

    private var orangeBoundaryDb = Thresholds.DEFAULT.orangeDb
    private var redBoundaryDb = Thresholds.DEFAULT.redDb

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val screenWidth = resources.displayMetrics.widthPixels
        val desiredWidth = (screenWidth * GAUGE_SCREEN_WIDTH_FRACTION).toInt()
        val desiredHeight = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(
            resolveSize(desiredWidth, widthMeasureSpec),
            desiredHeight
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val density = resources.displayMetrics.density
        val horizontalPadding = 8 * density
        val drawableHeight = height - paddingTop - paddingBottom
        val slotHeight = drawableHeight / segmentCount.toFloat()
        val segmentHeight = (slotHeight - 5 * density) * SEGMENT_HEIGHT_FRACTION
        val activeSegments = NoiseMath.activeGaugeSegments(
            levelDb = levelDb,
            minimumDb = minimumDb,
            maximumDb = maximumDb,
            segmentCount = segmentCount
        )
        val nowMs = SystemClock.elapsedRealtime()
        peakTrail.update(activeSegments, nowMs)

        for (index in 0 until segmentCount) {
            val segmentNumberFromBottom = index
            val slotTop = paddingTop + (segmentCount - 1 - index) * slotHeight
            val top = slotTop + (slotHeight - segmentHeight) / 2
            val baseColor = colorForDb(
                minimumDb + segmentNumberFromBottom * (maximumDb - minimumDb) / segmentCount
            )
            segmentPaint.color = when {
                segmentNumberFromBottom < activeSegments -> baseColor
                else -> heldColor(baseColor, peakTrail.isHeld(index, nowMs))
                    ?: Color.rgb(38, 38, 38)
            }
            canvas.drawRoundRect(
                paddingLeft + horizontalPadding,
                top,
                width - paddingRight - horizontalPadding,
                top + segmentHeight,
                segmentHeight / 2,
                segmentHeight / 2,
                segmentPaint
            )
        }

        if (peakTrail.hasVisibleTrail(nowMs) && !trailAnimationScheduled) {
            trailAnimationScheduled = true
            postOnAnimationDelayed(fadeUpdate, TRAIL_REFRESH_MS)
        }
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(fadeUpdate)
        trailAnimationScheduled = false
        peakTrail.clear()
        super.onDetachedFromWindow()
    }

    private fun updatePeakTrail() {
        val activeSegments = NoiseMath.activeGaugeSegments(
            levelDb = levelDb,
            minimumDb = minimumDb,
            maximumDb = maximumDb,
            segmentCount = segmentCount
        )
        peakTrail.update(activeSegments, SystemClock.elapsedRealtime())
    }

    private fun colorForDb(db: Float): Int = when {
        db >= redBoundaryDb -> Color.rgb(244, 67, 54)
        db >= orangeBoundaryDb -> Color.rgb(255, 152, 0)
        else -> Color.rgb(76, 175, 80)
    }

    private fun heldColor(baseColor: Int, isHeld: Boolean): Int? {
        if (!isHeld) return null
        return Color.rgb(
            (Color.red(baseColor) * NoiseMath.PEAK_HOLD_BRIGHTNESS).toInt(),
            (Color.green(baseColor) * NoiseMath.PEAK_HOLD_BRIGHTNESS).toInt(),
            (Color.blue(baseColor) * NoiseMath.PEAK_HOLD_BRIGHTNESS).toInt()
        )
    }

    private companion object {
        const val SEGMENT_HEIGHT_FRACTION = 0.8f
        const val GAUGE_SCREEN_WIDTH_FRACTION = 0.75f
        const val TRAIL_REFRESH_MS = 50L
    }
}
