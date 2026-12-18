package com.senkrov.autoeye.track

import com.senkrov.autoeye.detect.NormalizedBox
import com.senkrov.autoeye.detect.VehicleCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ForegroundSelectorTest {

    @Test
    fun hardGateRejectsSpecksAndOverpassTraffic() {
        val selector = ForegroundSelector()
        assertFalse(selector.passesHardGate(NormalizedBox(0.45f, 0.55f, 0.55f, 0.65f)))
        assertFalse(selector.passesHardGate(NormalizedBox(0.40f, 0.18f, 0.60f, 0.38f)))
        assertTrue(selector.passesHardGate(NormalizedBox(0.35f, 0.53f, 0.65f, 0.78f)))
    }

    @Test
    fun closeAboveCenterSuvPassesAndADistantOverpassCarDoesNot() {
        val selector = ForegroundSelector()
        assertTrue(selector.passesHardGate(NormalizedBox(0.36f, 0.23f, 0.64f, 0.37f)))
        assertFalse(selector.passesHardGate(NormalizedBox(0.43f, 0.25f, 0.56f, 0.34f)))
    }

    @Test
    fun salienceUsesAreaLaneAndCenter() {
        val selector = ForegroundSelector()
        val box = NormalizedBox(0.30f, 0.50f, 0.70f, 0.80f)
        val areaTerm = (box.area / 0.10f).coerceIn(0f, 1.5f)
        val expected = (0.56f * areaTerm) +
            (0.26f * box.bottom) +
            (0.18f * (1f - abs(box.centerX - 0.5f) * 2f))
        assertEquals(expected, selector.computeSalience(box), 1e-5f)

        val distant = NormalizedBox(0.43f, 0.44f, 0.57f, 0.52f)
        val closeSuv = NormalizedBox(0.57f, 0.44f, 0.99f, 0.66f)
        assertTrue(selector.computeSalience(closeSuv) > selector.computeSalience(distant) * 1.35f)
    }

    @Test
    fun hoodIsDroppedAndANestedTrailerBoxCollapsesToOneSlot() {
        val selector = ForegroundSelector()
        assertFalse(selector.passesHardGate(NormalizedBox(0.01f, 0.68f, 0.99f, 1.00f)))

        val selected = selector.select(
            listOf(
                track(99, 0.01f, 0.68f, 0.99f, 1.00f),
                track(100, 0.22f, 0.44f, 0.52f, 0.64f)
            ),
            maxTargets = 3
        )
        assertEquals(listOf(100), selected.map { it.track.trackId })

        val trailer = selector.select(
            listOf(
                track(201, 0.45f, 0.34f, 0.96f, 0.64f, VehicleCategory.TRUCK),
                track(202, 0.62f, 0.36f, 0.95f, 0.62f, VehicleCategory.CAR)
            ),
            maxTargets = 3
        )
        assertEquals(1, trailer.size)
    }

    @Test
    fun slotHoldsUntilAChallengerLeadsForTwelveFrames() {
        val selector = ForegroundSelector()
        val carA = track(1, 0.25f, 0.45f, 0.75f, 0.88f)
        val carB = track(2, 0.62f, 0.52f, 0.86f, 0.72f)
        assertEquals(listOf(1, 2), selector.select(listOf(carA, carB), 2).map { it.track.trackId })

        val mild = track(3, 0.58f, 0.51f, 0.84f, 0.73f)
        repeat(20) {
            val ids = selector.select(listOf(carA, carB, mild), 2).map { it.track.trackId }.toSet()
            assertEquals(setOf(1, 2), ids)
        }

        val strong = track(4, 0.06f, 0.48f, 0.42f, 0.84f)
        assertTrue(selector.computeSalience(strong.box) > selector.computeSalience(carB.box) * 1.22f)
        for (frame in 1..11) {
            val ids = selector.select(listOf(carA, carB, strong), 2).map { it.track.trackId }.toSet()
            assertEquals(setOf(1, 2), ids)
        }
        val swapped = selector.select(listOf(carA, carB, strong), 2).map { it.track.trackId }.toSet()
        assertEquals(setOf(1, 4), swapped)
    }

    @Test
    fun aStationaryPortraitCarStaysSelectedAndAShadowBoxDoesNotTakeASecondSlot() {
        val selector = ForegroundSelector()
        val sedan = track(10, 0.41f, 0.395f, 0.58f, 0.48f)
        repeat(10) {
            val selected = selector.select(listOf(sedan), 2)
            assertEquals(1, selected.size)
            assertEquals(10, selected.first().track.trackId)
        }
        val shadow = track(11, 0.42f, 0.40f, 0.59f, 0.52f)
        assertEquals(1, selector.select(listOf(sedan, shadow), 2).size)
    }

    private fun track(
        id: Int,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        category: VehicleCategory = VehicleCategory.CAR
    ) = TrackedTarget(
        trackId = id,
        box = NormalizedBox(left, top, right, bottom),
        score = 0.85f,
        category = category,
        ageFrames = 10,
        hitStreak = 10,
        timeSinceUpdate = 0,
        velocityX = 0f,
        velocityY = 0f
    )
}
