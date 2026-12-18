package com.senkrov.autoeye.track

import com.senkrov.autoeye.detect.Detection
import com.senkrov.autoeye.detect.NormalizedBox
import com.senkrov.autoeye.detect.VehicleCategory
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/**
 * Two-stage tracker. High-score boxes match first. Low-score boxes can only extend a
 * track that was seen in the last few frames, which keeps a motion-blurred vehicle without
 * letting a faint shadow start a new id. Car and truck labels share an id. A bus does not.
 */
class ByteTracker(
    private val highScore: Float = 0.30f,
    private val lowScore: Float = 0.15f,
    private val matchIou: Float = 0.22f,
    private val newTrackScore: Float = 0.32f,
    private val trackBuffer: Int = 40
) {
    private class Track(
        val trackId: Int,
        var category: VehicleCategory,
        var score: Float,
        val motion: MotionBox = MotionBox()
    ) {
        var ageFrames: Int = 1
        var hitStreak: Int = 1
        var timeSinceUpdate: Int = 0
        var dtSinceHit: Float = 0f
        var predicted: NormalizedBox = NormalizedBox(0f, 0f, 0f, 0f)

        fun predict(dtFrames: Float) {
            motion.predict(dtFrames, lost = timeSinceUpdate > 0)
            timeSinceUpdate += 1
            dtSinceHit += dtFrames
            predicted = motion.box()
        }

        fun confirm(detection: Detection) {
            motion.update(detection.box, dtSinceHit)
            predicted = motion.box()
            score = detection.score
            if (detection.score >= LABEL_SCORE) {
                category = detection.category
            }
            ageFrames += 1
            hitStreak += 1
            timeSinceUpdate = 0
            dtSinceHit = 0f
        }

        fun leavingFrame(): Boolean {
            val cx = motion.centerX
            val cy = motion.centerY
            if (cx <= 0.04f || cx >= 0.96f || cy <= 0.03f || cy >= 0.97f) return true
            val box = predicted
            val vx = motion.velocityX
            val vy = motion.velocityY
            if (box.right >= 0.93f && vx > 0.015f) return true
            if (box.left <= 0.07f && vx < -0.015f) return true
            if (box.bottom >= 0.95f && vy > 0.015f) return true
            if (box.top <= 0.05f && vy < -0.015f) return true
            return false
        }

        fun fullyOutside(): Boolean {
            val halfW = motion.width * 0.5f
            val halfH = motion.height * 0.5f
            val cx = motion.centerX
            val cy = motion.centerY
            return cx + halfW < -0.02f ||
                cx - halfW > 1.02f ||
                cy + halfH < -0.02f ||
                cy - halfH > 1.02f
        }

        fun snapshot(): TrackedTarget = TrackedTarget(
            trackId = trackId,
            box = predicted,
            score = score,
            category = category,
            ageFrames = ageFrames,
            hitStreak = hitStreak,
            timeSinceUpdate = timeSinceUpdate,
            velocityX = motion.velocityX,
            velocityY = motion.velocityY
        )
    }

    private val tracks = ArrayList<Track>(16)
    private var nextId = 1

    fun update(detections: List<Detection>, dtFrames: Float = 1f): List<TrackedTarget> {
        val dt = dtFrames.coerceIn(0.20f, 6f)
        for (track in tracks) {
            track.predict(dt)
        }

        val high = ArrayList<Int>()
        val low = ArrayList<Int>()
        for (index in detections.indices) {
            val score = detections[index].score
            when {
                score >= highScore -> high.add(index)
                score >= lowScore -> low.add(index)
            }
        }

        val matchedTracks = HashSet<Int>()
        val matchedDetections = HashSet<Int>()
        associate(
            detections = detections,
            detectionIndexes = high,
            trackIndexes = tracks.indices.toList(),
            matchedTracks = matchedTracks,
            matchedDetections = matchedDetections,
            tightSize = false
        )
        val recentUnmatched = tracks.indices.filter { index ->
            index !in matchedTracks && tracks[index].timeSinceUpdate in 1..3
        }
        associate(
            detections = detections,
            detectionIndexes = low,
            trackIndexes = recentUnmatched,
            matchedTracks = matchedTracks,
            matchedDetections = matchedDetections,
            tightSize = true
        )

        for (index in high) {
            if (index in matchedDetections) continue
            val detection = detections[index]
            if (detection.score < newTrackScore) continue
            val created = Track(nextId++, detection.category, detection.score)
            created.motion.init(detection.box)
            created.predicted = detection.box
            tracks.add(created)
        }

        tracks.removeAll { track ->
            track.timeSinceUpdate > trackBuffer ||
                (track.timeSinceUpdate > 1 && track.fullyOutside())
        }

        val visible = ArrayList<TrackedTarget>(tracks.size)
        for (track in tracks) {
            val coastLimit = if (track.ageFrames >= 10) 8 else 4
            val visibleNow = track.timeSinceUpdate == 0 ||
                (track.ageFrames >= 3 &&
                    track.timeSinceUpdate <= coastLimit &&
                    !track.leavingFrame())
            if (visibleNow) visible.add(track.snapshot())
        }
        return visible
    }

    fun reset() {
        tracks.clear()
        nextId = 1
    }

    private fun associate(
        detections: List<Detection>,
        detectionIndexes: List<Int>,
        trackIndexes: List<Int>,
        matchedTracks: MutableSet<Int>,
        matchedDetections: MutableSet<Int>,
        tightSize: Boolean
    ) {
        if (detectionIndexes.isEmpty() || trackIndexes.isEmpty()) return
        val openTracks = trackIndexes.toMutableSet()
        val openDetections = detectionIndexes.toMutableSet()
        while (true) {
            var best = -1f
            var bestTrack = -1
            var bestDetection = -1
            for (trackIndex in openTracks) {
                if (trackIndex in matchedTracks) continue
                val track = tracks[trackIndex]
                for (detectionIndex in openDetections) {
                    if (detectionIndex in matchedDetections) continue
                    val detection = detections[detectionIndex]
                    if (!VehicleCategory.sameTrackClass(track.category, detection.category)) continue
                    val affinity = affinity(track, detection, tightSize)
                    if (affinity < matchIou) continue
                    val ranked = affinity - track.timeSinceUpdate * 0.002f
                    if (ranked > best) {
                        best = ranked
                        bestTrack = trackIndex
                        bestDetection = detectionIndex
                    }
                }
            }
            if (bestTrack < 0) break
            matchedTracks.add(bestTrack)
            matchedDetections.add(bestDetection)
            openTracks.remove(bestTrack)
            openDetections.remove(bestDetection)
            tracks[bestTrack].confirm(detections[bestDetection])
        }
    }

    private fun affinity(track: Track, detection: Detection, tightSize: Boolean): Float {
        val trackBox = track.predicted
        val detectionBox = detection.box
        val sizeRatio = minOf(trackBox.area, detectionBox.area) /
            max(1e-4f, maxOf(trackBox.area, detectionBox.area))
        if (tightSize && sizeRatio < 0.50f) return 0f

        val overlap = trackBox.iou(detectionBox)
        if (overlap >= matchIou) return overlap
        if (track.timeSinceUpdate !in 1..trackBuffer) return overlap

        val dx = detectionBox.centerX - trackBox.centerX
        val dy = detectionBox.centerY - trackBox.centerY
        val distance = hypot(dx, dy)
        val span = max(
            0.10f,
            max(
                hypot(detectionBox.width, detectionBox.height),
                hypot(trackBox.width, trackBox.height)
            )
        )
        val reach = if (track.ageFrames == 1 && track.timeSinceUpdate == 1) span * 1.25f else span * 0.90f
        val verticalLimit = max(0.08f, detectionBox.height * 0.85f)
        if (distance > reach || sizeRatio < 0.38f || abs(dy) > verticalLimit) return overlap
        val proximity = 1f - distance / (reach * 1.05f)
        return max(matchIou, 0.42f * proximity + 0.22f * sizeRatio)
    }

    companion object {
        private const val LABEL_SCORE = 0.50f
    }
}
