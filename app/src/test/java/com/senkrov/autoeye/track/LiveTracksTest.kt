package com.senkrov.autoeye.track

import com.senkrov.autoeye.detect.Detection
import com.senkrov.autoeye.detect.NormalizedBox
import com.senkrov.autoeye.detect.VehicleCategory
import org.junit.Assert.assertEquals
import org.junit.Test

class LiveTracksTest {

    @Test
    fun aLargeDimDetectionIsTrackedAndSelected() {
        val live = LiveTracks()
        val box = NormalizedBox(0.30f, 0.44f, 0.62f, 0.70f)
        var selected = emptyList<SelectedTarget>()
        repeat(4) {
            selected = live.onFrame(listOf(Detection(box, 0.34f, VehicleCategory.CAR)))
        }
        assertEquals(1, selected.size)
        assertEquals(VehicleCategory.CAR, selected.single().track.category)
    }
}
