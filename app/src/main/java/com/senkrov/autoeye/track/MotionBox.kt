package com.senkrov.autoeye.track

import com.senkrov.autoeye.detect.NormalizedBox
import kotlin.math.max

/**
 * Constant-velocity box. The second observation writes velocity from the measured step
 * so a vehicle crossing the frame is not still marked stationary.
 */
class MotionBox {
    var centerX: Float = 0f
        private set
    var centerY: Float = 0f
        private set
    var width: Float = 0f
        private set
    var height: Float = 0f
        private set
    var velocityX: Float = 0f
        private set
    var velocityY: Float = 0f
        private set

    private var hits: Int = 0
    private var previousCenterX: Float = 0f
    private var previousCenterY: Float = 0f

    fun init(box: NormalizedBox) {
        centerX = box.centerX
        centerY = box.centerY
        width = box.width
        height = box.height
        velocityX = 0f
        velocityY = 0f
        hits = 1
        previousCenterX = centerX
        previousCenterY = centerY
    }

    fun predict(dtFrames: Float, lost: Boolean) {
        val dt = dtFrames.coerceIn(0.20f, 6f)
        if (lost) {
            velocityX *= LOST_VELOCITY_DECAY
            velocityY *= LOST_VELOCITY_DECAY
        }
        centerX += velocityX * dt
        centerY += velocityY * dt
    }

    fun update(box: NormalizedBox, dtFramesSinceHit: Float) {
        val dt = dtFramesSinceHit.coerceAtLeast(0.25f)
        val measuredVx = ((box.centerX - previousCenterX) / dt).coerceIn(-MAX_VX, MAX_VX)
        val measuredVy = ((box.centerY - previousCenterY) / dt).coerceIn(-MAX_VY, MAX_VY)
        if (hits == 1) {
            velocityX = measuredVx
            velocityY = measuredVy
        } else {
            velocityX = (0.65f * measuredVx + 0.35f * velocityX).coerceIn(-MAX_VX, MAX_VX)
            velocityY = (0.65f * measuredVy + 0.35f * velocityY).coerceIn(-MAX_VY, MAX_VY)
        }
        centerX = box.centerX
        centerY = box.centerY
        width = box.width
        height = box.height
        hits += 1
        previousCenterX = box.centerX
        previousCenterY = box.centerY
    }

    fun box(): NormalizedBox {
        val halfW = max(0.005f, width * 0.5f)
        val halfH = max(0.005f, height * 0.5f)
        val left = (centerX - halfW).coerceIn(0f, 1f)
        val top = (centerY - halfH).coerceIn(0f, 1f)
        val right = (centerX + halfW).coerceIn(left, 1f)
        val bottom = (centerY + halfH).coerceIn(top, 1f)
        return NormalizedBox(left, top, right, bottom)
    }

    companion object {
        private const val LOST_VELOCITY_DECAY = 0.92f
        private const val MAX_VX = 0.45f
        private const val MAX_VY = 0.35f
    }
}
