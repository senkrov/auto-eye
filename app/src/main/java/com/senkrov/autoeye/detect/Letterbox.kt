package com.senkrov.autoeye.detect

import kotlin.math.max

/**
 * Uniform scale of a camera frame into a square detector input, with padding on the short axis.
 * `scale` is input pixels per source pixel.
 */
data class Letterbox(
    val inputSize: Int,
    val scale: Float,
    val padX: Float,
    val padY: Float,
    val sourceWidth: Int,
    val sourceHeight: Int
) {
    fun toSourceBox(
        cx: Float,
        cy: Float,
        width: Float,
        height: Float,
        normalizedInput: Boolean
    ): NormalizedBox {
        val toPixels = if (normalizedInput) inputSize.toFloat() else 1f
        val centerX = cx * toPixels
        val centerY = cy * toPixels
        val boxWidth = width * toPixels
        val boxHeight = height * toPixels
        val invScale = if (scale > 1e-6f) 1f / scale else 1f
        val sourceCx = (centerX - padX) * invScale
        val sourceCy = (centerY - padY) * invScale
        val halfW = boxWidth * invScale * 0.5f
        val halfH = boxHeight * invScale * 0.5f
        val invWidth = 1f / sourceWidth.coerceAtLeast(1).toFloat()
        val invHeight = 1f / sourceHeight.coerceAtLeast(1).toFloat()
        val left = ((sourceCx - halfW) * invWidth).coerceIn(0f, 1f)
        val top = ((sourceCy - halfH) * invHeight).coerceIn(0f, 1f)
        val right = ((sourceCx + halfW) * invWidth).coerceIn(left, 1f)
        val bottom = ((sourceCy + halfH) * invHeight).coerceIn(top, 1f)
        return NormalizedBox(left, top, right, bottom)
    }

    companion object {
        fun identity(inputSize: Int = YoloParser.INPUT_SIZE): Letterbox {
            return Letterbox(
                inputSize = inputSize,
                scale = 1f,
                padX = 0f,
                padY = 0f,
                sourceWidth = inputSize,
                sourceHeight = inputSize
            )
        }

        fun fit(sourceWidth: Int, sourceHeight: Int, inputSize: Int = YoloParser.INPUT_SIZE): Letterbox {
            val longSide = max(sourceWidth, sourceHeight).coerceAtLeast(1)
            val scale = inputSize.toFloat() / longSide.toFloat()
            val resizedWidth = sourceWidth * scale
            val resizedHeight = sourceHeight * scale
            return Letterbox(
                inputSize = inputSize,
                scale = scale,
                padX = (inputSize - resizedWidth) * 0.5f,
                padY = (inputSize - resizedHeight) * 0.5f,
                sourceWidth = sourceWidth,
                sourceHeight = sourceHeight
            )
        }
    }
}
