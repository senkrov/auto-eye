package com.senkrov.autoeye.camera

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.os.Process
import android.util.Log
import android.util.Range
import android.util.Size
import android.view.View
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * 1x rear camera. Preview and analysis share the preview viewport, analysis keeps only the
 * latest RGBA frame, and exposure compensation follows [ExposurePolicy].
 */
@SuppressLint("UnsafeOptInUsageError")
class RearCamera(
    private val context: Context,
    private val onFrame: (ImageProxy) -> Unit,
    private val onBindFailed: (String) -> Unit = {}
) {
    private val executor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_DISPLAY)
            runnable.run()
        }, "AutoEyeAnalyzer")
    }

    private var provider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var previewView: PreviewView? = null
    private var layoutListener: View.OnLayoutChangeListener? = null
    private var boundWidth = 0
    private var boundHeight = 0
    private val exposureIndex = AtomicInteger(0)
    private val frameCount = AtomicInteger(0)

    fun bind(lifecycleOwner: LifecycleOwner, view: PreviewView) {
        if (previewView !== view) {
            detachListener()
            previewView = view
            val listener = View.OnLayoutChangeListener { _, left, top, right, bottom, _, _, _, _ ->
                val width = right - left
                val height = bottom - top
                if (width > 0 && height > 0 && (width != boundWidth || height != boundHeight)) {
                    bindSized(lifecycleOwner, view, width, height)
                }
            }
            layoutListener = listener
            view.addOnLayoutChangeListener(listener)
        }
        if (view.width > 0 && view.height > 0) {
            bindSized(lifecycleOwner, view, view.width, view.height)
        }
    }

    fun shutdown() {
        detachListener()
        runCatching { provider?.unbindAll() }
        camera = null
        executor.shutdownNow()
    }

    private fun bindSized(
        lifecycleOwner: LifecycleOwner,
        view: PreviewView,
        viewWidth: Int,
        viewHeight: Int
    ) {
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            val cameraProvider = runCatching { future.get() }.getOrElse { error ->
                onBindFailed(error.message ?: "camera provider unavailable")
                return@addListener
            }
            provider = cameraProvider
            cameraProvider.unbindAll()
            val selector = rearWideSelector()
            val fps = readFps(cameraProvider, selector)
            val resolution = ResolutionSelector.Builder()
                .setAspectRatioStrategy(AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY)
                .setResolutionStrategy(
                    ResolutionStrategy(
                        Size(1920, 1080),
                        ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                    )
                )
                .build()
            val preview = Preview.Builder()
                .setResolutionSelector(resolution)
                .also { builder ->
                    Camera2Interop.Extender(builder).setCaptureRequestOption(
                        CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE,
                        fps
                    )
                }
                .build()
                .also { it.surfaceProvider = view.surfaceProvider }

            val analysis = ImageAnalysis.Builder()
                .setResolutionSelector(resolution)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                .also { builder ->
                    Camera2Interop.Extender(builder).apply {
                        setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, fps)
                        setCaptureRequestOption(
                            CaptureRequest.CONTROL_AF_MODE,
                            CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
                        )
                        setCaptureRequestOption(
                            CaptureRequest.NOISE_REDUCTION_MODE,
                            CameraMetadata.NOISE_REDUCTION_MODE_FAST
                        )
                        setSessionCaptureCallback(object : CameraCaptureSession.CaptureCallback() {
                            override fun onCaptureCompleted(
                                session: CameraCaptureSession,
                                request: CaptureRequest,
                                result: TotalCaptureResult
                            ) {
                                val exposureNs = result.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: return
                                val iso = result.get(CaptureResult.SENSOR_SENSITIVITY) ?: return
                                if (frameCount.incrementAndGet() % 12 == 0) {
                                    applyExposure(exposureNs, iso)
                                }
                            }
                        })
                    }
                }
                .build()
                .also { useCase ->
                    useCase.setAnalyzer(executor) { image ->
                        try {
                            onFrame(image)
                        } finally {
                            image.close()
                        }
                    }
                }

            try {
                val group = UseCaseGroup.Builder()
                    .addUseCase(preview)
                    .addUseCase(analysis)
                view.viewPort?.let { group.setViewPort(it) }
                val bound = cameraProvider.bindToLifecycle(lifecycleOwner, selector, group.build())
                camera = bound
                boundWidth = viewWidth
                boundHeight = viewHeight
                exposureIndex.set(0)
                bound.cameraControl.setZoomRatio(1f)
            } catch (error: Throwable) {
                Log.e(TAG, "Camera bind failed", error)
                onBindFailed(error.message ?: "bind failed")
            }
        }, ContextCompat.getMainExecutor(context))
    }

    private fun rearWideSelector(): CameraSelector {
        return CameraSelector.Builder()
            .requireLensFacing(CameraSelector.LENS_FACING_BACK)
            .addCameraFilter { cameras ->
                if (cameras.size <= 1) return@addCameraFilter cameras
                val best = cameras.maxByOrNull { info ->
                    runCatching {
                        val camera2 = Camera2CameraInfo.from(info)
                        val idBonus = if (camera2.cameraId == "0") 100.0 else 0.0
                        val focal = camera2.getCameraCharacteristic(
                            CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS
                        )?.firstOrNull() ?: 6.3f
                        val wideBonus = if (focal in 4f..8.5f) 50.0 else 0.0
                        val size = camera2.getCameraCharacteristic(
                            CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE
                        )
                        val area = if (size != null) size.width.toDouble() * size.height else 10.0
                        idBonus + wideBonus + area
                    }.getOrDefault(0.0)
                }
                if (best != null) listOf(best) else listOf(cameras.first())
            }
            .build()
    }

    private fun readFps(cameraProvider: ProcessCameraProvider, selector: CameraSelector): Range<Int> {
        val chosen = runCatching {
            val info = selector.filter(cameraProvider.availableCameraInfos).firstOrNull()
                ?: return@runCatching FrameRatePolicy.fallback
            val ranges = Camera2CameraInfo.from(info)
                .getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
                ?: return@runCatching FrameRatePolicy.fallback
            FrameRatePolicy.choose(ranges.map { FpsRange(it.lower, it.upper) })
        }.getOrDefault(FrameRatePolicy.fallback)
        return Range(chosen.lower, chosen.upper)
    }

    private fun applyExposure(exposureNs: Long, iso: Int) {
        val active = camera ?: return
        val state = active.cameraInfo.exposureState
        if (!state.isExposureCompensationSupported) return
        val desired = ExposurePolicy.desiredIndex(
            exposureTimeNs = exposureNs,
            iso = iso,
            currentIndex = exposureIndex.get(),
            rangeLower = state.exposureCompensationRange.lower,
            rangeUpper = state.exposureCompensationRange.upper,
            stepStops = state.exposureCompensationStep.toFloat()
        )
        if (desired != exposureIndex.get()) {
            exposureIndex.set(desired)
            active.cameraControl.setExposureCompensationIndex(desired)
        }
    }

    private fun detachListener() {
        val listener = layoutListener
        val view = previewView
        if (listener != null && view != null) view.removeOnLayoutChangeListener(listener)
        layoutListener = null
        previewView = null
        boundWidth = 0
        boundHeight = 0
    }

    companion object {
        private const val TAG = "RearCamera"
    }
}
