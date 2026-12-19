package com.senkrov.autoeye.detect

import android.content.Context
import android.util.Log
import com.google.ai.edge.litert.Accelerator
import com.google.ai.edge.litert.CompiledModel
import com.google.ai.edge.litert.Environment
import com.google.ai.edge.litert.TensorBuffer
import java.io.Closeable
import java.io.File

/**
 * YOLO11n on LiteRT. GPU is preferred. CPU is the fallback. A missing asset does not throw:
 * [tryOpen] returns null and the camera preview still runs.
 */
class YoloDetector private constructor(
    private val environment: Environment,
    private val model: CompiledModel,
    private val inputs: List<TensorBuffer>,
    private val outputs: List<TensorBuffer>,
    val backendName: String,
    private val parser: YoloParser = YoloParser()
) : Closeable {
    fun detect(rgb: FloatArray, letterbox: Letterbox): List<Detection> {
        inputs[0].writeFloat(rgb)
        model.run(inputs, outputs)
        return parser.parse(outputs[0].readFloat(), letterbox)
    }

    override fun close() {
        inputs.forEach { runCatching { it.close() } }
        outputs.forEach { runCatching { it.close() } }
        runCatching { model.close() }
        runCatching { environment.close() }
    }

    companion object {
        const val ASSET_NAME = "yolo11n.tflite"
        private const val TAG = "YoloDetector"

        fun tryOpen(context: Context): YoloDetector? {
            val installed = File(context.filesDir, YoloWeights.FILE_NAME)
            if (YoloWeights.accepts(installed)) {
                Log.i(TAG, "Opening downloaded ${installed.name}")
                return open(context, installed.absolutePath, ::gpuOptions, "GPU FP16")
                    ?: open(context, installed.absolutePath, ::cpuOptions, "CPU")
            }
            val bundled = runCatching { context.assets.open(ASSET_NAME).close() }.isSuccess
            if (!bundled) {
                Log.i(TAG, "$ASSET_NAME is not installed; preview will run without detection")
                return null
            }
            return open(context, null, ::gpuOptions, "GPU FP16")
                ?: open(context, null, ::cpuOptions, "CPU")
        }

        private fun gpuOptions(): CompiledModel.Options {
            return CompiledModel.Options(Accelerator.GPU, Accelerator.CPU).apply {
                gpuOptions = CompiledModel.GpuOptions().copy(
                    precision = CompiledModel.GpuOptions.Precision.FP16
                )
                cpuOptions = CompiledModel.CpuOptions().copy(numThreads = 4)
            }
        }

        private fun cpuOptions(): CompiledModel.Options {
            return CompiledModel.Options(Accelerator.CPU).apply {
                cpuOptions = CompiledModel.CpuOptions().copy(numThreads = 4)
            }
        }

        private fun open(
            context: Context,
            filePath: String?,
            options: () -> CompiledModel.Options,
            backendName: String
        ): YoloDetector? {
            var environment: Environment? = null
            var model: CompiledModel? = null
            var inputs: List<TensorBuffer>? = null
            var outputs: List<TensorBuffer>? = null
            return try {
                environment = Environment.create(context)
                val compiledOptions = options()
                model = if (filePath == null) {
                    CompiledModel.create(context.assets, ASSET_NAME, compiledOptions, environment)
                } else {
                    CompiledModel.create(filePath, compiledOptions, environment)
                }
                inputs = model.createInputBuffers()
                outputs = model.createOutputBuffers()
                check(inputs.isNotEmpty() && outputs.isNotEmpty())
                YoloDetector(environment, model, inputs, outputs, backendName)
            } catch (error: Throwable) {
                Log.w(TAG, "$backendName backend failed: ${error.message}")
                inputs?.forEach { runCatching { it.close() } }
                outputs?.forEach { runCatching { it.close() } }
                runCatching { model?.close() }
                runCatching { environment?.close() }
                null
            }
        }
    }
}
