package com.senkrov.autoeye.detect

data class Detection(
    val box: NormalizedBox,
    val score: Float,
    val category: VehicleCategory
)
