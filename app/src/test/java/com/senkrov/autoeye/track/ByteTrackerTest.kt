package com.senkrov.autoeye.track

import com.senkrov.autoeye.detect.Detection
import com.senkrov.autoeye.detect.NormalizedBox
import com.senkrov.autoeye.detect.VehicleCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ByteTrackerTest {

    @Test
    fun occlusionOfFifteenFramesKeepsTheSameId() {
        val tracker = ByteTracker(trackBuffer = 40)
        var trackId = -1
        for (frame in 0 until 30) {
            val active = tracker.update(listOf(car(movingBox(frame), 0.88f)))
            assertEquals(1, active.size)
            if (frame == 0) trackId = active.first().trackId else assertEquals(trackId, active.first().trackId)
        }

        repeat(15) { tracker.update(emptyList()) }

        val recovered = tracker.update(listOf(car(movingBox(45), 0.86f)))
        assertEquals(1, recovered.size)
        assertEquals(trackId, recovered.first().trackId)
        assertTrue(recovered.first().ageFrames >= 31)
    }

    @Test
    fun gapLongerThanTheTrackBufferMintsANewId() {
        val tracker = ByteTracker(trackBuffer = 40)
        val first = tracker.update(listOf(car(box(0.40f, 0.60f, 0.24f, 0.20f), 0.90f)))
        val id = first.first().trackId
        repeat(41) { tracker.update(emptyList()) }
        val restarted = tracker.update(listOf(car(box(0.40f, 0.60f, 0.24f, 0.20f), 0.90f)))
        assertEquals(1, restarted.size)
        assertNotEquals(id, restarted.first().trackId)
    }

    @Test
    fun lowScoreBlurKeepsTheActiveTrack() {
        val tracker = ByteTracker(highScore = 0.45f, lowScore = 0.18f, trackBuffer = 40)
        val id = tracker.update(listOf(car(box(0.50f, 0.61f, 0.24f, 0.22f), 0.90f))).first().trackId
        for (step in 1..4) {
            val shifted = box(0.50f + step * 0.01f, 0.61f, 0.24f, 0.22f)
            val active = tracker.update(listOf(car(shifted, 0.24f)))
            assertEquals(1, active.size)
            assertEquals(id, active.first().trackId)
            assertEquals(0, active.first().timeSinceUpdate)
        }
    }

    @Test
    fun fastLateralMotionKeepsOneIdAndDropsWhenTheVehicleLeaves() {
        val tracker = ByteTracker(trackBuffer = 40)
        val centers = listOf(0.16f, 0.33f, 0.50f, 0.67f, 0.88f)
        var trackId = -1
        for ((index, center) in centers.withIndex()) {
            val active = tracker.update(listOf(car(box(center, 0.53f, 0.18f, 0.10f), 0.89f)))
            assertEquals(1, active.size)
            val track = active.first()
            if (index == 0) {
                trackId = track.trackId
            } else {
                assertEquals(trackId, track.trackId)
                assertTrue(track.velocityX > 0.08f)
            }
        }
        assertTrue(tracker.update(emptyList()).isEmpty())
    }

    @Test
    fun carAndTruckLabelsShareOneTrackId() {
        val tracker = ByteTracker()
        val first = tracker.update(listOf(detection(box(0.50f, 0.62f, 0.30f, 0.22f), 0.91f, VehicleCategory.CAR)))
        val id = first.single().trackId
        assertEquals(VehicleCategory.CAR, first.single().category)

        val flipped = tracker.update(
            listOf(detection(box(0.51f, 0.62f, 0.30f, 0.22f), 0.87f, VehicleCategory.TRUCK))
        )
        assertEquals(1, flipped.size)
        assertEquals(id, flipped.single().trackId)
        assertEquals(VehicleCategory.TRUCK, flipped.single().category)

        val flippedBack = tracker.update(
            listOf(detection(box(0.52f, 0.63f, 0.29f, 0.22f), 0.84f, VehicleCategory.CAR))
        )
        assertEquals(id, flippedBack.single().trackId)
        assertEquals(VehicleCategory.CAR, flippedBack.single().category)
    }

    @Test
    fun aBusOnTopOfACarDoesNotReuseTheCarId() {
        val tracker = ByteTracker()
        var carId = -1
        repeat(5) {
            carId = tracker.update(listOf(car(box(0.48f, 0.60f, 0.22f, 0.16f), 0.90f))).first().trackId
        }
        val both = tracker.update(
            listOf(detection(box(0.48f, 0.60f, 0.22f, 0.16f), 0.93f, VehicleCategory.BUS))
        )
        val bus = both.single { it.category == VehicleCategory.BUS }
        val car = both.single { it.category == VehicleCategory.CAR }
        assertNotEquals(carId, bus.trackId)
        assertEquals(carId, car.trackId)
    }

    private fun movingBox(frame: Int): NormalizedBox {
        return box(
            centerX = 0.30f + frame * 0.005f,
            centerY = 0.62f + frame * 0.001f,
            width = if (frame >= 45) 0.25f else 0.24f,
            height = if (frame >= 45) 0.21f else 0.20f
        )
    }

    private fun car(box: NormalizedBox, score: Float) = detection(box, score, VehicleCategory.CAR)

    private fun detection(box: NormalizedBox, score: Float, category: VehicleCategory) =
        Detection(box, score, category)

    private fun box(centerX: Float, centerY: Float, width: Float, height: Float): NormalizedBox {
        return NormalizedBox(
            left = (centerX - width * 0.5f).coerceAtLeast(0f),
            top = (centerY - height * 0.5f).coerceAtLeast(0f),
            right = (centerX + width * 0.5f).coerceAtMost(1f),
            bottom = (centerY + height * 0.5f).coerceAtMost(1f)
        )
    }
}
