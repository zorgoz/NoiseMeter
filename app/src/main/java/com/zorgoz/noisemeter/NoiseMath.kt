package com.zorgoz.noisemeter

import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt
import java.util.ArrayDeque

data class Thresholds(
    val minimumDb: Float,
    val orangeDb: Float,
    val redDb: Float,
    val maximumDb: Float
) {
    val isValid: Boolean
        get() = minimumDb in MINIMUM_DB..MAXIMUM_DB &&
            orangeDb in MINIMUM_DB..MAXIMUM_DB &&
            redDb in MINIMUM_DB..MAXIMUM_DB &&
            maximumDb in MINIMUM_DB..MAXIMUM_DB &&
            minimumDb < orangeDb &&
            orangeDb < redDb &&
            redDb < maximumDb

    companion object {
        const val MINIMUM_DB = 20f
        const val MAXIMUM_DB = 120f
        val DEFAULT = Thresholds(30f, 55f, 80f, 100f)
    }
}

object NoiseMath {
    const val PEAK_HOLD_BRIGHTNESS = 0.30f

    private const val REFERENCE_LEVEL_DB = 100f
    private const val PCM_MAX_AMPLITUDE = 32768.0

    fun measuredLevelDb(samples: ShortArray, count: Int): Float {
        if (count <= 0) return 30f

        var sumOfSquares = 0.0
        val usableCount = count.coerceAtMost(samples.size)
        for (index in 0 until usableCount) {
            val normalized = samples[index] / PCM_MAX_AMPLITUDE
            sumOfSquares += normalized * normalized
        }

        val rms = sqrt(sumOfSquares / usableCount)
        if (rms == 0.0) return 30f
        return (REFERENCE_LEVEL_DB + 20 * log10(rms)).toFloat().coerceIn(20f, 120f)
    }

    fun correctionFor(referenceDb: Float, measuredDb: Float): Float =
        (referenceDb - measuredDb).coerceIn(-100f, 100f)

    fun applyCorrection(measuredDb: Float, correctionDb: Float): Float =
        (measuredDb + correctionDb).coerceIn(20f, 120f)

    fun activeGaugeSegments(
        levelDb: Float,
        minimumDb: Float,
        maximumDb: Float,
        segmentCount: Int
    ): Int {
        require(segmentCount > 0)
        require(maximumDb > minimumDb)
        if (!levelDb.isFinite()) return 1

        val fraction = (
            (levelDb - minimumDb) / (maximumDb - minimumDb)
            ).coerceIn(0f, 1f)
        return (fraction * segmentCount).toInt().coerceIn(1, segmentCount)
    }
}

class RunningDbAverage(
    private val windowMs: Long = 1_000L
) {
    private data class Sample(
        val timestampMs: Long,
        val power: Double
    )

    private val samples = ArrayDeque<Sample>()
    private var powerSum = 0.0
    private var latestTimestampMs = Long.MIN_VALUE

    fun add(timestampMs: Long, levelDb: Float): Float {
        if (timestampMs < latestTimestampMs) clear()
        latestTimestampMs = timestampMs

        val oldestIncludedTimestamp = timestampMs - windowMs
        while (samples.firstOrNull()?.let { it.timestampMs <= oldestIncludedTimestamp } == true) {
            powerSum -= samples.removeFirst().power
        }

        val power = 10.0.pow(levelDb / 10.0)
        samples.addLast(Sample(timestampMs, power))
        powerSum += power

        return (10 * log10(powerSum / samples.size)).toFloat()
    }

    fun clear() {
        samples.clear()
        powerSum = 0.0
        latestTimestampMs = Long.MIN_VALUE
    }
}

class PeakTrail(
    segmentCount: Int,
    private val durationMs: Long = 5_000L
) {
    private val lastActiveTimestamps = LongArray(segmentCount) { NO_ACTIVE_SAMPLE }

    init {
        require(segmentCount > 0)
        require(durationMs > 0)
    }

    fun update(activeSegmentCount: Int, nowMs: Long) {
        val activeCount = activeSegmentCount.coerceIn(0, lastActiveTimestamps.size)
        for (index in 0 until activeCount) {
            lastActiveTimestamps[index] = nowMs
        }
    }

    fun isHeld(index: Int, nowMs: Long): Boolean {
        if (index !in lastActiveTimestamps.indices) return false
        val lastActive = lastActiveTimestamps[index]
        if (lastActive == NO_ACTIVE_SAMPLE) return false

        val ageMs = (nowMs - lastActive).coerceAtLeast(0L)
        return ageMs < durationMs
    }

    fun hasVisibleTrail(nowMs: Long): Boolean =
        lastActiveTimestamps.indices.any { isHeld(it, nowMs) }

    fun clear() {
        lastActiveTimestamps.fill(NO_ACTIVE_SAMPLE)
    }

    private companion object {
        const val NO_ACTIVE_SAMPLE = Long.MIN_VALUE
    }
}
