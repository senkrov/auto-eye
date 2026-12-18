package com.senkrov.autoeye.detect

import kotlin.math.max
import kotlin.math.min

data class NormalizedBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    val area: Float get() = width * height
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f

    fun iou(other: NormalizedBox): Float {
        val overlap = intersectionArea(other)
        if (overlap <= 0f) return 0f
        val union = area + other.area - overlap
        return if (union > 1e-6f) overlap / union else 0f
    }

    fun containment(other: NormalizedBox): Float {
        val overlap = intersectionArea(other)
        if (overlap <= 0f) return 0f
        val smaller = min(area, other.area)
        return if (smaller > 1e-6f) overlap / smaller else 0f
    }

    /** Dashboard, cowl, and hood spanning the bottom of a portrait frame. */
    fun isEgoHood(): Boolean {
        if (bottom >= 0.92f && width >= 0.68f && top >= 0.48f) return true
        return bottom >= 0.95f && left <= 0.05f && right >= 0.95f && top >= 0.44f
    }

    private fun intersectionArea(other: NormalizedBox): Float {
        val widthOverlap = min(right, other.right) - max(left, other.left)
        val heightOverlap = min(bottom, other.bottom) - max(top, other.top)
        if (widthOverlap <= 0f || heightOverlap <= 0f) return 0f
        return widthOverlap * heightOverlap
    }
}
