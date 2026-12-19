package com.senkrov.autoeye.detect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YoloWeightsTest {

    @Test
    fun sha256OfAbc() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            YoloWeights.sha256("abc".toByteArray(Charsets.US_ASCII))
        )
    }

    @Test
    fun rejectsAShortFileOrADifferentHash() {
        assertFalse(YoloWeights.accepts(10L, YoloWeights.SHA256))
        assertFalse(YoloWeights.accepts(YoloWeights.MIN_BYTES, "0".repeat(64)))
    }

    @Test
    fun acceptsOnlyThePinnedHash() {
        val pinned = YoloWeights.SHA256
        if (pinned.isEmpty()) {
            assertFalse(YoloWeights.accepts(YoloWeights.MIN_BYTES, "ab".repeat(32)))
            return
        }
        assertTrue(pinned.matches(Regex("[0-9a-f]{64}")))
        assertTrue(YoloWeights.accepts(YoloWeights.MIN_BYTES, pinned))
        assertTrue(YoloWeights.accepts(YoloWeights.MIN_BYTES, pinned.uppercase()))
    }
}
