package com.senkrov.autoeye.detect

/**
 * Reads a YOLO11 / YOLOv8 detection head laid out as `[1, 84, 8400]`
 * (cx, cy, w, h, then 80 class scores, anchor-major within each channel).
 * Keeps COCO car, bus, and truck, maps letterbox pixels back to the source frame,
 * and suppresses overlapping boxes across those classes.
 */
class YoloParser(
    private val confidenceThreshold: Float = 0.25f,
    private val nmsIouThreshold: Float = 0.45f,
    private val maxDetections: Int = 64
) {
    fun parse(
        rawOutput: FloatArray,
        letterbox: Letterbox = Letterbox.identity(),
        anchors: Int = ANCHORS
    ): List<Detection> {
        if (anchors <= 0 || rawOutput.size < CHANNELS * anchors) return emptyList()

        val carChannel = (4 + VehicleCategory.CAR.cocoClassId) * anchors
        val busChannel = (4 + VehicleCategory.BUS.cocoClassId) * anchors
        val truckChannel = (4 + VehicleCategory.TRUCK.cocoClassId) * anchors
        val passing = ArrayList<RawAnchor>(64)
        var maxCoord = 0f

        for (anchor in 0 until anchors) {
            val car = rawOutput[carChannel + anchor]
            val bus = rawOutput[busChannel + anchor]
            val truck = rawOutput[truckChannel + anchor]
            var score = car
            var category = VehicleCategory.CAR
            if (bus > score) {
                score = bus
                category = VehicleCategory.BUS
            }
            if (truck > score) {
                score = truck
                category = VehicleCategory.TRUCK
            }
            if (score < confidenceThreshold) continue

            val cx = rawOutput[anchor]
            val cy = rawOutput[anchors + anchor]
            val width = rawOutput[2 * anchors + anchor]
            val height = rawOutput[3 * anchors + anchor]
            if (width <= 0f || height <= 0f) continue
            maxCoord = maxOf(maxCoord, cx, cy, width, height)
            passing.add(RawAnchor(cx, cy, width, height, score, category))
        }

        if (passing.isEmpty()) return emptyList()
        val normalizedInput = maxCoord <= 2f
        val located = ArrayList<Detection>(passing.size)
        for (anchor in passing) {
            val box = letterbox.toSourceBox(
                cx = anchor.cx,
                cy = anchor.cy,
                width = anchor.width,
                height = anchor.height,
                normalizedInput = normalizedInput
            )
            if (box.width < MIN_BOX || box.height < MIN_BOX) continue
            if (box.isEgoHood()) continue
            located.add(Detection(box, anchor.score, anchor.category))
        }
        return suppressOverlaps(located)
    }

    private fun suppressOverlaps(candidates: List<Detection>): List<Detection> {
        if (candidates.isEmpty()) return emptyList()
        val ranked = candidates.sortedByDescending { it.score }
        val suppressed = BooleanArray(ranked.size)
        val kept = ArrayList<Detection>(minOf(ranked.size, maxDetections))
        for (index in ranked.indices) {
            if (suppressed[index]) continue
            val winner = ranked[index]
            kept.add(winner)
            if (kept.size >= maxDetections) break
            for (other in index + 1 until ranked.size) {
                if (suppressed[other]) continue
                val loser = ranked[other]
                val overlaps = winner.box.iou(loser.box) > nmsIouThreshold ||
                    winner.box.containment(loser.box) > CONTAINED_BOX
                if (overlaps) suppressed[other] = true
            }
        }
        return kept
    }

    private data class RawAnchor(
        val cx: Float,
        val cy: Float,
        val width: Float,
        val height: Float,
        val score: Float,
        val category: VehicleCategory
    )

    companion object {
        const val INPUT_SIZE = 640
        const val CHANNELS = 84
        const val ANCHORS = 8400
        private const val MIN_BOX = 0.015f
        private const val CONTAINED_BOX = 0.72f
    }
}
