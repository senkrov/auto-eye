package com.senkrov.autoeye.detect

import kotlin.math.roundToInt

/**
 * Nearest-neighbor letterbox of an upright ARGB frame into the detector's float input.
 * Padding is YOLO gray (114). The returned [Letterbox] is the one the parser must use.
 */
object LetterboxRaster {
    const val PAD_RGB = 114f / 255f

    fun fill(
        argb: IntArray,
        sourceWidth: Int,
        sourceHeight: Int,
        destination: FloatArray,
        inputSize: Int = YoloParser.INPUT_SIZE
    ): Letterbox {
        require(argb.size >= sourceWidth * sourceHeight)
        require(destination.size >= inputSize * inputSize * 3)
        val letterbox = Letterbox.fit(sourceWidth, sourceHeight, inputSize)
        var offset = 0
        for (y in 0 until inputSize) {
            for (x in 0 until inputSize) {
                val srcX = ((x + 0.5f - letterbox.padX) / letterbox.scale) - 0.5f
                val srcY = ((y + 0.5f - letterbox.padY) / letterbox.scale) - 0.5f
                val ix = srcX.roundToInt()
                val iy = srcY.roundToInt()
                if (ix !in 0 until sourceWidth || iy !in 0 until sourceHeight) {
                    destination[offset] = PAD_RGB
                    destination[offset + 1] = PAD_RGB
                    destination[offset + 2] = PAD_RGB
                } else {
                    val pixel = argb[iy * sourceWidth + ix]
                    destination[offset] = ((pixel shr 16) and 0xFF) / 255f
                    destination[offset + 1] = ((pixel shr 8) and 0xFF) / 255f
                    destination[offset + 2] = (pixel and 0xFF) / 255f
                }
                offset += 3
            }
        }
        return letterbox
    }
}
