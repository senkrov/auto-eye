package com.senkrov.autoeye.track

import com.senkrov.autoeye.detect.Detection

/** One analyzed frame: associate detections, then keep the foreground slots. */
class LiveTracks(
    private val tracker: ByteTracker = ByteTracker(),
    private val selector: ForegroundSelector = ForegroundSelector(dominanceFrames = 12),
    private val maxTargets: Int = 2
) {
    fun onFrame(detections: List<Detection>): List<SelectedTarget> {
        val tracks = tracker.update(detections)
        return selector.select(tracks, maxTargets)
    }

    fun reset() {
        tracker.reset()
        selector.reset()
    }
}
