package com.zorgoz.noisemeter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NoiseMathTest {
    @Test
    fun `correction aligns a measured value with reference`() {
        val correction = NoiseMath.correctionFor(referenceDb = 60f, measuredDb = 52.5f)

        assertEquals(7.5f, correction, 0.001f)
        assertEquals(67f, NoiseMath.applyCorrection(59.5f, correction), 0.001f)
    }

    @Test
    fun `correction is bounded to practical range`() {
        assertEquals(100f, NoiseMath.correctionFor(120f, 0f), 0.001f)
        assertEquals(-100f, NoiseMath.correctionFor(0f, 120f), 0.001f)
    }

    @Test
    fun `thresholds require increasing values in supported range`() {
        assertTrue(Thresholds(30f, 55f, 80f, 100f).isValid)
        assertTrue(Thresholds(20f, 40f, 80f, 120f).isValid)
        assertFalse(Thresholds(55f, 30f, 80f, 100f).isValid)
        assertFalse(Thresholds(30f, 55f, 55f, 100f).isValid)
        assertFalse(Thresholds(30f, 55f, 100f, 100f).isValid)
        assertFalse(Thresholds(19.9f, 55f, 80f, 100f).isValid)
        assertFalse(Thresholds(30f, 55f, 80f, 120.1f).isValid)
        assertFalse(Thresholds(30f, Float.NaN, 80f, 100f).isValid)
    }

    @Test
    fun `running average combines energy and drops samples outside one second`() {
        val average = RunningDbAverage()

        average.add(timestampMs = 0L, levelDb = 40f)
        val combined = average.add(timestampMs = 400L, levelDb = 80f)
        assertTrue(combined > 76.9f && combined < 77.1f)

        assertEquals(80f, average.add(timestampMs = 1_001L, levelDb = 80f), 0.001f)
    }

    @Test
    fun `running average resets after capture lifecycle changes`() {
        val average = RunningDbAverage()
        average.add(timestampMs = 0L, levelDb = 80f)
        average.clear()

        assertEquals(45f, average.add(timestampMs = 5L, levelDb = 45f), 0.001f)
        assertEquals(45f, average.add(timestampMs = 4L, levelDb = 45f), 0.001f)
    }

    @Test
    fun `gauge keeps its bottom segment active at and below the minimum`() {
        listOf(0f, 20f, 29.9f, 30f).forEach { level ->
            assertEquals(
                1,
                NoiseMath.activeGaugeSegments(level, 30f, 100f, 18)
            )
        }
        assertEquals(18, NoiseMath.activeGaugeSegments(100f, 30f, 100f, 18))
        assertEquals(18, NoiseMath.activeGaugeSegments(120f, 30f, 100f, 18))
    }

    @Test
    fun `gauge mapping uses configured minimum and maximum`() {
        assertEquals(1, NoiseMath.activeGaugeSegments(40f, 40f, 90f, 10))
        assertEquals(5, NoiseMath.activeGaugeSegments(65f, 40f, 90f, 10))
        assertEquals(10, NoiseMath.activeGaugeSegments(90f, 40f, 90f, 10))
    }

    @Test
    fun `peak trail records each segment independently and holds until expiry`() {
        val trail = PeakTrail(segmentCount = 4)
        trail.update(activeSegmentCount = 4, nowMs = 1_000L)
        trail.update(activeSegmentCount = 2, nowMs = 2_000L)

        assertTrue(trail.isHeld(0, 2_000L))
        assertTrue(trail.isHeld(3, 5_999L))
        assertFalse(trail.isHeld(3, 6_000L))
        assertTrue(trail.isHeld(0, 6_999L))
    }

    @Test
    fun `peak trail expires exactly five seconds after inactivity`() {
        val trail = PeakTrail(segmentCount = 1)
        trail.update(activeSegmentCount = 1, nowMs = 10_000L)

        assertTrue(trail.hasVisibleTrail(14_999L))
        assertFalse(trail.hasVisibleTrail(15_000L))
        trail.clear()
        assertFalse(trail.hasVisibleTrail(10_000L))
    }

    @Test
    fun `peak hold uses a darker secondary brightness`() {
        assertEquals(0.30f, NoiseMath.PEAK_HOLD_BRIGHTNESS, 0.001f)
    }
}
