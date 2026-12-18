package com.senkrov.autoeye.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraPolicyTest {

    @Test
    fun s26RangesAvoidFixed60Fps() {
        val ranges = listOf(
            FpsRange(15, 15),
            FpsRange(15, 30),
            FpsRange(24, 30),
            FpsRange(30, 30),
            FpsRange(60, 60)
        )
        val chosen = FrameRatePolicy.choose(ranges)
        assertEquals(FpsRange(15, 30), chosen)
        assertTrue(chosen.lower <= 24 && chosen.upper >= 30)
        assertTrue(chosen != FpsRange(60, 60))
    }

    @Test
    fun variable60RangeIsPreferredWhenTheSensorOffersIt() {
        val ranges = listOf(
            FpsRange(15, 30),
            FpsRange(60, 60),
            FpsRange(24, 60)
        )
        assertEquals(FpsRange(24, 60), FrameRatePolicy.choose(ranges))
    }

    @Test
    fun onlyFixed60FallsBackToARangeThatCanSlowDown() {
        assertEquals(FrameRatePolicy.fallback, FrameRatePolicy.choose(listOf(FpsRange(60, 60))))
        assertEquals(FrameRatePolicy.fallback, FrameRatePolicy.choose(emptyList()))
    }

    @Test
    fun daylightAndOvercastPullNegativeWhileAFastMonitorStaysNeutral() {
        val daylight = ExposurePolicy.desiredIndex(
            exposureTimeNs = 8_000_000L,
            iso = 100,
            currentIndex = 0,
            rangeLower = -6,
            rangeUpper = 6,
            stepStops = 0.5f
        )
        assertTrue(daylight < 0)

        val monitor = ExposurePolicy.desiredIndex(
            exposureTimeNs = 8_330_000L,
            iso = 200,
            currentIndex = -6,
            rangeLower = -20,
            rangeUpper = 20,
            stepStops = 0.1f
        )
        assertEquals(0, monitor)

        var overcast = 0
        repeat(10) {
            overcast = ExposurePolicy.desiredIndex(
                exposureTimeNs = 16_670_000L,
                iso = 430,
                currentIndex = overcast,
                rangeLower = -20,
                rangeUpper = 20,
                stepStops = 0.1f
            )
        }
        assertTrue(overcast in -6..-1)
    }

    @Test
    fun brightOutdoorBiasStaysWithinSixTenthsOfAStop() {
        var index = 0
        repeat(15) {
            index = ExposurePolicy.desiredIndex(
                exposureTimeNs = 8_330_000L,
                iso = 97,
                currentIndex = index,
                rangeLower = -20,
                rangeUpper = 20,
                stepStops = 0.1f
            )
        }
        assertTrue(index in -6..-1)
    }

    @Test
    fun nightGlareLiftsAndASlowShutterDoesNot() {
        val lift = ExposurePolicy.desiredIndex(
            exposureTimeNs = 8_330_000L,
            iso = 4450,
            currentIndex = 0,
            rangeLower = -20,
            rangeUpper = 20,
            stepStops = 0.1f
        )
        assertTrue(lift in 4..6)

        val slow = ExposurePolicy.desiredIndex(
            exposureTimeNs = 40_000_000L,
            iso = 2200,
            currentIndex = 5,
            rangeLower = -20,
            rangeUpper = 20,
            stepStops = 0.1f
        )
        assertTrue(slow <= 0)

        val indoor = ExposurePolicy.desiredIndex(
            exposureTimeNs = 33_000_000L,
            iso = 1200,
            currentIndex = -2,
            rangeLower = -6,
            rangeUpper = 6,
            stepStops = 0.5f
        )
        assertEquals(0, indoor)
    }
}
