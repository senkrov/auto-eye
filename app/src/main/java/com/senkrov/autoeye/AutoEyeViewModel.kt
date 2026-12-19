package com.senkrov.autoeye

import android.app.Application
import android.util.Log
import androidx.camera.core.ImageProxy
import androidx.lifecycle.AndroidViewModel
import com.senkrov.autoeye.camera.FramePrep
import com.senkrov.autoeye.detect.YoloDetector
import com.senkrov.autoeye.detect.YoloWeightInstaller
import com.senkrov.autoeye.detect.YoloWeights
import com.senkrov.autoeye.track.LiveTracks
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

class AutoEyeViewModel(application: Application) : AndroidViewModel(application) {
    data class Box(
        val trackId: Int,
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float
    )

    enum class Status {
        Starting,
        FetchingModel,
        NeedsModel,
        Live,
        CameraFailed
    }

    private val liveTracks = LiveTracks()
    private val framePrep = FramePrep()
    @Volatile private var detector: YoloDetector? = null

    private val _boxes = MutableStateFlow<List<Box>>(emptyList())
    val boxes: StateFlow<List<Box>> = _boxes.asStateFlow()

    private val _status = MutableStateFlow(Status.Starting)
    val status: StateFlow<Status> = _status.asStateFlow()

    private val _detail = MutableStateFlow("")
    val detail: StateFlow<String> = _detail.asStateFlow()

    init {
        Thread({
            val installed = File(application.filesDir, YoloWeights.FILE_NAME)
            if (!YoloWeights.accepts(installed)) {
                _status.value = Status.FetchingModel
                val downloaded = runCatching { YoloWeightInstaller.install(application.filesDir) }
                if (downloaded.isFailure) {
                    Log.w(TAG, "Weights unavailable", downloaded.exceptionOrNull())
                    _status.value = Status.NeedsModel
                    return@Thread
                }
            }
            val opened = YoloDetector.tryOpen(application)
            detector = opened
            if (opened == null) {
                _status.value = Status.NeedsModel
            } else {
                _detail.value = opened.backendName
                _status.value = Status.Live
            }
        }, "AutoEyeModel").start()
    }

    fun onFrame(image: ImageProxy) {
        val active = detector ?: return
        try {
            val prepared = framePrep.prepare(image)
            val selected = liveTracks.onFrame(active.detect(prepared.rgb, prepared.letterbox))
            _boxes.value = selected.map { target ->
                Box(
                    trackId = target.track.trackId,
                    left = target.track.box.left,
                    top = target.track.box.top,
                    right = target.track.box.right,
                    bottom = target.track.box.bottom
                )
            }
        } catch (error: Throwable) {
            Log.e(TAG, "Frame failed", error)
        }
    }

    fun onCameraFailed(message: String) {
        _status.value = Status.CameraFailed
        _detail.value = message
        _boxes.value = emptyList()
    }

    override fun onCleared() {
        detector?.close()
        detector = null
        super.onCleared()
    }

    private companion object {
        const val TAG = "AutoEyeViewModel"
    }
}
