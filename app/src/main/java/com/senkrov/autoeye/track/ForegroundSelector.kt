package com.senkrov.autoeye.track

import com.senkrov.autoeye.detect.NormalizedBox
import com.senkrov.autoeye.detect.VehicleCategory
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Picks the few vehicles worth a HUD card: drops the hood, the horizon, and speck-sized
 * background traffic, collapses nested boxes, and holds a slot until a challenger is
 * clearly closer for several frames.
 */
class ForegroundSelector(
    private val dominanceRatio: Float = 1.22f,
    private val dominanceFrames: Int = 12
) {
    private val slots = LinkedHashSet<Int>()
    private val challengerFrames = HashMap<Int, Int>()

    fun passesHardGate(box: NormalizedBox): Boolean {
        if (box.isEgoHood()) return false
        if (box.bottom < 0.28f) return false
        if (box.bottom < 0.40f && box.width < 0.25f && box.area < 0.055f) return false
        if (box.area < 0.0105f && box.width < 0.115f) return false
        return true
    }

    fun computeSalience(box: NormalizedBox): Float {
        val areaTerm = (box.area / 0.10f).coerceIn(0f, 1.5f)
        val centerTerm = (1f - abs(box.centerX - 0.5f) * 2f).coerceIn(0f, 1f)
        return (0.56f * areaTerm) + (0.26f * box.bottom) + (0.18f * centerTerm)
    }

    fun select(tracks: List<TrackedTarget>, maxTargets: Int = 2): List<SelectedTarget> {
        val cap = maxTargets.coerceIn(1, 4)
        if (tracks.isEmpty()) {
            reset()
            return emptyList()
        }

        val eligible = ArrayList<SelectedTarget>(tracks.size)
        for (track in tracks) {
            if (!eligibleTrack(track)) continue
            eligible.add(SelectedTarget(track, weightedSalience(track)))
        }
        val unique = dedupe(eligible)
        val byId = unique.associateBy { it.track.trackId }

        val slotIterator = slots.iterator()
        while (slotIterator.hasNext()) {
            if (slotIterator.next() !in byId) slotIterator.remove()
        }
        while (slots.size > cap) {
            val weakest = slots.minByOrNull { byId[it]?.salience ?: -1f } ?: break
            slots.remove(weakest)
        }
        if (slots.size < cap) {
            val open = unique
                .filter { it.track.trackId !in slots }
                .sortedByDescending { it.salience }
            for (candidate in open) {
                if (slots.size >= cap) break
                slots.add(candidate.track.trackId)
                challengerFrames.remove(candidate.track.trackId)
            }
        }

        val seenChallengers = HashSet<Int>()
        if (slots.size == cap) {
            val weakestId = slots.minByOrNull { byId[it]?.salience ?: Float.MAX_VALUE }
            val weakestSalience = weakestId?.let { byId[it]?.salience } ?: 0f
            val challengers = unique
                .filter { it.track.trackId !in slots }
                .sortedByDescending { it.salience }
            for (challenger in challengers) {
                val id = challenger.track.trackId
                seenChallengers.add(id)
                if (weakestId != null && challenger.salience >= weakestSalience * dominanceRatio) {
                    val streak = (challengerFrames[id] ?: 0) + 1
                    if (streak >= dominanceFrames) {
                        slots.remove(weakestId)
                        slots.add(id)
                        challengerFrames.remove(id)
                        break
                    }
                    challengerFrames[id] = streak
                } else {
                    challengerFrames[id] = 0
                }
            }
        }
        challengerFrames.keys.retainAll(seenChallengers)

        return slots.mapNotNull { byId[it] }.sortedByDescending { it.salience }
    }

    fun reset() {
        slots.clear()
        challengerFrames.clear()
    }

    private fun eligibleTrack(track: TrackedTarget): Boolean {
        if (track.trackId in slots) {
            return !track.box.isEgoHood() &&
                (track.box.area >= 0.008f || track.box.width >= 0.10f) &&
                track.box.bottom >= 0.24f &&
                track.timeSinceUpdate <= 12
        }
        val fresh = track.timeSinceUpdate == 0 ||
            (track.timeSinceUpdate == 1 && track.hitStreak >= 2)
        return fresh && passesHardGate(track.box)
    }

    private fun weightedSalience(track: TrackedTarget): Float {
        val base = computeSalience(track.box)
        return when (track.category) {
            VehicleCategory.CAR -> base
            VehicleCategory.TRUCK -> base * 0.72f
            VehicleCategory.BUS -> base * 0.78f
        }
    }

    private fun dedupe(candidates: List<SelectedTarget>): List<SelectedTarget> {
        val ordered = candidates.sortedWith(
            compareByDescending<SelectedTarget> { it.track.trackId in slots }
                .thenBy { it.track.timeSinceUpdate }
                .thenByDescending { it.track.hitStreak }
                .thenByDescending { it.salience }
        )
        val kept = ArrayList<SelectedTarget>(ordered.size)
        for (candidate in ordered) {
            val duplicate = kept.any { sameVehicle(it.track, candidate.track) }
            if (!duplicate) kept.add(candidate)
        }
        return kept
    }

    private fun sameVehicle(first: TrackedTarget, second: TrackedTarget): Boolean {
        val overlap = first.box.iou(second.box)
        val contained = first.box.containment(second.box)
        if ((first.timeSinceUpdate > 0 || second.timeSinceUpdate > 0) &&
            (overlap >= 0.25f || contained >= 0.55f)
        ) {
            return true
        }
        if (contained >= 0.75f || overlap >= 0.50f) return true
        val widthRatio = min(first.box.width, second.box.width) /
            max(1e-4f, max(first.box.width, second.box.width))
        return overlap >= 0.40f && widthRatio >= 0.75f
    }
}
