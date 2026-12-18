package com.senkrov.autoeye.detect

enum class VehicleCategory(val cocoClassId: Int) {
    CAR(2),
    BUS(5),
    TRUCK(7);

    companion object {
        fun fromCocoClass(id: Int): VehicleCategory? = when (id) {
            CAR.cocoClassId -> CAR
            BUS.cocoClassId -> BUS
            TRUCK.cocoClassId -> TRUCK
            else -> null
        }

        /**
         * Boxy SUVs and pickups flip between COCO car and truck. Those two labels are one
         * physical track. A bus is not interchangeable with either.
         */
        fun sameTrackClass(first: VehicleCategory, second: VehicleCategory): Boolean {
            if (first == second) return true
            return first != BUS && second != BUS
        }
    }
}
