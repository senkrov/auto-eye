package com.senkrov.autoeye.detect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class YoloParserTest {

    @Test
    fun letterboxFitPadsTheShortAxisOfAPortraitFrame() {
        val letterbox = Letterbox.fit(sourceWidth = 1080, sourceHeight = 1920, inputSize = 640)
        assertEquals(640f / 1920f, letterbox.scale, 1e-5f)
        assertEquals(140f, letterbox.padX, 0.01f)
        assertEquals(0f, letterbox.padY, 0.01f)
    }

    @Test
    fun parserKeepsOnlyCarBusAndTruck() {
        val parser = YoloParser(confidenceThreshold = 0.25f, nmsIouThreshold = 0.45f)
        val tensor = tensor { set ->
            set(10, 0.50f, 0.60f, 0.20f, 0.30f, 0, 0.96f)
            set(11, 0.30f, 0.65f, 0.15f, 0.20f, 1, 0.91f)
            set(12, 0.50f, 0.62f, 0.28f, 0.24f, 2, 0.88f)
            set(13, 0.20f, 0.55f, 0.22f, 0.32f, 5, 0.81f)
            set(14, 0.82f, 0.60f, 0.24f, 0.28f, 7, 0.79f)
        }

        val detections = parser.parse(tensor)
        assertEquals(3, detections.size)
        assertEquals(
            setOf(VehicleCategory.CAR, VehicleCategory.BUS, VehicleCategory.TRUCK),
            detections.map { it.category }.toSet()
        )
    }

    @Test
    fun letterboxPixelsMapBackOntoTheSourceFrame() {
        val letterbox = Letterbox.fit(1080, 1920, 640)
        val parser = YoloParser(confidenceThreshold = 0.30f)
        val tensor = tensor { set ->
            set(42, 320f, 400f, 120f, 160f, 2, 0.92f)
        }

        val detections = parser.parse(tensor, letterbox)
        assertEquals(1, detections.size)
        val box = detections.first().box
        assertEquals(0.50f, box.centerX, 0.01f)
        assertEquals(1200f / 1920f, box.centerY, 0.01f)
        assertEquals(360f / 1080f, box.width, 0.01f)
        assertEquals(480f / 1920f, box.height, 0.01f)
    }

    @Test
    fun normalizedCoordinatesRoundTripThroughAnIdentityLetterbox() {
        val parser = YoloParser(confidenceThreshold = 0.30f)
        val tensor = tensor { set ->
            set(3, 0.40f, 0.70f, 0.20f, 0.16f, 2, 0.90f)
        }

        val box = parser.parse(tensor).single().box
        assertEquals(0.40f, box.centerX, 1e-3f)
        assertEquals(0.70f, box.centerY, 1e-3f)
        assertEquals(0.20f, box.width, 1e-3f)
        assertEquals(0.16f, box.height, 1e-3f)
    }

    @Test
    fun nmsDropsOverlappingDuplicatesIncludingADifferentClass() {
        val parser = YoloParser(confidenceThreshold = 0.25f, nmsIouThreshold = 0.45f)
        val tensor = tensor { set ->
            set(100, 0.50f, 0.65f, 0.30f, 0.25f, 2, 0.93f)
            set(101, 0.51f, 0.65f, 0.29f, 0.25f, 2, 0.78f)
            set(102, 0.50f, 0.64f, 0.31f, 0.26f, 7, 0.64f)
            set(200, 0.18f, 0.62f, 0.20f, 0.18f, 2, 0.85f)
        }

        val detections = parser.parse(tensor)
        assertEquals(2, detections.size)
        assertEquals(0.93f, detections[0].score, 1e-4f)
        assertEquals(0.85f, detections[1].score, 1e-4f)
        assertTrue(detections[0].box.iou(detections[1].box) < 0.1f)
    }

    @Test
    fun egoHoodIsRemovedBeforeItCanSuppressAVehicle() {
        val parser = YoloParser(confidenceThreshold = 0.25f)
        val tensor = tensor { set ->
            set(1, 0.50f, 0.84f, 0.96f, 0.30f, 2, 0.99f)
            set(2, 0.50f, 0.60f, 0.24f, 0.20f, 2, 0.80f)
        }

        val detections = parser.parse(tensor)
        assertEquals(1, detections.size)
        assertEquals(0.80f, detections.single().score, 1e-4f)
        assertTrue(detections.single().box.centerY < 0.75f)
    }

    private fun tensor(
        anchors: Int = YoloParser.ANCHORS,
        populate: (set: (anchor: Int, cx: Float, cy: Float, w: Float, h: Float, classId: Int, score: Float) -> Unit) -> Unit
    ): FloatArray {
        val raw = FloatArray(YoloParser.CHANNELS * anchors)
        populate { anchor, cx, cy, w, h, classId, score ->
            raw[anchor] = cx
            raw[anchors + anchor] = cy
            raw[2 * anchors + anchor] = w
            raw[3 * anchors + anchor] = h
            raw[(4 + classId) * anchors + anchor] = score
        }
        return raw
    }
}
