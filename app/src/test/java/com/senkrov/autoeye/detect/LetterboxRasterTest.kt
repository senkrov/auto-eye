package com.senkrov.autoeye.detect

import org.junit.Assert.assertEquals
import org.junit.Test

class LetterboxRasterTest {

    @Test
    fun portraitFramePadsTheLeftAndRightWithGray() {
        val sourceWidth = 2
        val sourceHeight = 4
        val argb = IntArray(sourceWidth * sourceHeight) { 0xFFFF0000.toInt() }
        val destination = FloatArray(4 * 4 * 3)
        val letterbox = LetterboxRaster.fill(argb, sourceWidth, sourceHeight, destination, inputSize = 4)

        assertEquals(1f, letterbox.scale, 1e-5f)
        assertEquals(1f, letterbox.padX, 1e-3f)
        assertEquals(0f, letterbox.padY, 1e-3f)
        assertEquals(LetterboxRaster.PAD_RGB, destination[0], 1e-5f)
        assertEquals(LetterboxRaster.PAD_RGB, destination[1], 1e-5f)
        assertEquals(LetterboxRaster.PAD_RGB, destination[2], 1e-5f)

        val interior = (0 * 4 + 1) * 3
        assertEquals(1f, destination[interior], 1e-5f)
        assertEquals(0f, destination[interior + 1], 1e-5f)
        assertEquals(0f, destination[interior + 2], 1e-5f)
    }
}
