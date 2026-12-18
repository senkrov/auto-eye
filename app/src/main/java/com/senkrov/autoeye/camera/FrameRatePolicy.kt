package com.senkrov.autoeye.camera

data class FpsRange(val lower: Int, val upper: Int)

/**
 * Picks a Camera2 auto-exposure frame-rate range that can slow down at night.
 * A fixed 60 fps range caps exposure at 1/120 s and drives ISO up on the S26 Ultra.
 */
object FrameRatePolicy {
    val fallback = FpsRange(15, 30)

    fun choose(available: List<FpsRange>): FpsRange {
        if (available.isEmpty()) return fallback
        available
            .filter { it.upper == 60 && it.lower in 12..24 }
            .minByOrNull { kotlin.math.abs(it.lower - 24) }
            ?.let { return it }
        available.firstOrNull { it.lower == 30 && it.upper == 60 }?.let { return it }
        available
            .filter { it.upper == 30 && it.lower in 12..24 }
            .minByOrNull { kotlin.math.abs(it.lower - 15) }
            ?.let { return it }
        return available
            .filter { it.upper >= 30 && it.lower <= 30 }
            .maxByOrNull { it.upper * 100 - it.lower }
            ?: fallback
    }
}
