package com.senkrov.autoeye.track

import com.senkrov.autoeye.detect.NormalizedBox
import com.senkrov.autoeye.detect.VehicleCategory

data class TrackedTarget(
    val trackId: Int,
    val box: NormalizedBox,
    val score: Float,
    val category: VehicleCategory,
    val ageFrames: Int,
    val hitStreak: Int,
    val timeSinceUpdate: Int,
    val velocityX: Float,
    val velocityY: Float
)

data class SelectedTarget(
    val track: TrackedTarget,
    val salience: Float
)
