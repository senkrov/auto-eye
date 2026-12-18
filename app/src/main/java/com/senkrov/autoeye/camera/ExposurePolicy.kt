package com.senkrov.autoeye.camera

import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * Exposure-compensation index for traffic. Daylight and overcast pulls are capped at
 * about -0.6 EV. Night headlight glare gets a small positive lift. A shutter already
 * slower than 1/28 s is not pushed brighter.
 */
object ExposurePolicy {
    fun desiredIndex(
        exposureTimeNs: Long,
        iso: Int,
        currentIndex: Int,
        rangeLower: Int,
        rangeUpper: Int,
        stepStops: Float
    ): Int {
        if (stepStops <= 0f || rangeLower >= 0) return 0
        if (iso >= DIM_ISO) {
            if (exposureTimeNs > SLOW_SHUTTER_NS) {
                if (iso <= EXTREME_DARK_ISO) {
                    val floor = maxOf(rangeLower, -(0.5f / stepStops).roundToInt().coerceAtLeast(1))
                    return floor.coerceAtMost(-1)
                }
                return 0
            }
            if (iso >= NIGHT_ISO && exposureTimeNs <= NIGHT_LIFT_MAX_NS && rangeUpper > 0) {
                val lift = minOf(rangeUpper, (0.5f / stepStops).roundToInt().coerceAtLeast(1))
                return lift.coerceAtLeast(0)
            }
            return 0
        }

        val product = exposureTimeNs * iso.coerceAtLeast(50).toLong()
        if (iso >= 140 && exposureTimeNs <= FAST_ALREADY_NS) return 0

        if (iso < 140 && product <= BRIGHT_PRODUCT) {
            return pullShorter(
                exposureTimeNs = exposureTimeNs,
                targetNs = DAYLIGHT_TARGET_NS,
                currentIndex = currentIndex,
                rangeLower = rangeLower,
                rangeUpper = rangeUpper,
                stepStops = stepStops,
                maxStops = 0.6f,
                alreadyFastNs = ALREADY_FAST_NS
            )
        }
        if (product <= OVERCAST_PRODUCT) {
            return pullShorter(
                exposureTimeNs = exposureTimeNs,
                targetNs = OVERCAST_TARGET_NS,
                currentIndex = currentIndex,
                rangeLower = rangeLower,
                rangeUpper = rangeUpper,
                stepStops = stepStops,
                maxStops = 0.6f,
                alreadyFastNs = OVERCAST_TARGET_NS
            )
        }
        return 0
    }

    private fun pullShorter(
        exposureTimeNs: Long,
        targetNs: Long,
        currentIndex: Int,
        rangeLower: Int,
        rangeUpper: Int,
        stepStops: Float,
        maxStops: Float,
        alreadyFastNs: Long
    ): Int {
        val floor = maxOf(rangeLower, -(maxStops / stepStops).roundToInt().coerceAtLeast(1))
        if (exposureTimeNs <= targetNs || (currentIndex < 0 && exposureTimeNs <= alreadyFastNs)) {
            return currentIndex.coerceIn(floor, 0)
        }
        val stops = (ln(exposureTimeNs.toDouble() / targetNs.toDouble()) / ln(2.0)).toFloat()
        val delta = -(stops / stepStops).roundToInt().coerceAtLeast(1)
        return (currentIndex + delta).coerceIn(floor, minOf(0, rangeUpper))
    }

    private const val DAYLIGHT_TARGET_NS = 2_000_000L
    private const val OVERCAST_TARGET_NS = 6_500_000L
    private const val ALREADY_FAST_NS = 8_600_000L
    private const val FAST_ALREADY_NS = 9_200_000L
    private const val SLOW_SHUTTER_NS = 36_000_000L
    private const val NIGHT_LIFT_MAX_NS = 28_000_000L
    private const val BRIGHT_PRODUCT = 1_250_000_000L
    private const val OVERCAST_PRODUCT = 14_000_000_000L
    private const val DIM_ISO = 950
    private const val NIGHT_ISO = 1500
    private const val EXTREME_DARK_ISO = 3400
}
