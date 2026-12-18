package com.senkrov.autoeye.camera

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.core.graphics.createBitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import androidx.camera.core.ImageProxy
import com.senkrov.autoeye.detect.Letterbox
import com.senkrov.autoeye.detect.YoloParser
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.min

/** Turns one RGBA camera frame into the upright letterbox the detector expects. */
class FramePrep(private val inputSize: Int = YoloParser.INPUT_SIZE) {
    private val floats = FloatArray(inputSize * inputSize * 3)
    private val pixels = IntArray(inputSize * inputSize)
    private val matrix = Matrix()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private var sourceBitmap: Bitmap? = null
    private var uprightBitmap: Bitmap? = null
    private var letterboxBitmap: Bitmap? = null
    private var letterboxCanvas: Canvas? = null
    private var copyBuffer: ByteBuffer = ByteBuffer.allocate(1920 * 1080 * 4)

    fun prepare(image: ImageProxy): PreparedFrame {
        val plane = image.planes[0]
        val width = image.width
        val height = image.height
        val bitmap = bitmap(width, height, reuse = sourceBitmap).also { sourceBitmap = it }
        copyRgba(plane.buffer, plane.rowStride, plane.pixelStride, width, height, bitmap)

        val crop = image.cropRect
        val rotation = ((image.imageInfo.rotationDegrees % 360) + 360) % 360
        val upright = drawUpright(bitmap, crop, rotation)
        val letterbox = Letterbox.fit(upright.width, upright.height, inputSize)
        val square = bitmap(inputSize, inputSize, letterboxBitmap).also { letterboxBitmap = it }
        val canvas = letterboxCanvas ?: Canvas(square).also { letterboxCanvas = it }
        canvas.drawColor(Color.rgb(114, 114, 114))
        matrix.reset()
        matrix.postScale(letterbox.scale, letterbox.scale)
        matrix.postTranslate(letterbox.padX, letterbox.padY)
        canvas.drawBitmap(upright, matrix, paint)
        square.getPixels(pixels, 0, inputSize, 0, 0, inputSize, inputSize)
        var offset = 0
        for (pixel in pixels) {
            floats[offset] = ((pixel shr 16) and 0xFF) / 255f
            floats[offset + 1] = ((pixel shr 8) and 0xFF) / 255f
            floats[offset + 2] = (pixel and 0xFF) / 255f
            offset += 3
        }
        return PreparedFrame(letterbox, floats)
    }

    private fun drawUpright(source: Bitmap, crop: Rect, rotation: Int): Bitmap {
        val left = crop.left.coerceIn(0, max(0, source.width - 1))
        val top = crop.top.coerceIn(0, max(0, source.height - 1))
        val right = crop.right.coerceIn(left + 1, source.width)
        val bottom = crop.bottom.coerceIn(top + 1, source.height)
        val cropWidth = max(1, right - left)
        val cropHeight = max(1, bottom - top)
        val uprightWidth = if (rotation == 90 || rotation == 270) cropHeight else cropWidth
        val uprightHeight = if (rotation == 90 || rotation == 270) cropWidth else cropHeight
        val upright = bitmap(uprightWidth, uprightHeight, uprightBitmap).also { uprightBitmap = it }
        matrix.reset()
        matrix.postTranslate(-left.toFloat(), -top.toFloat())
        when (rotation) {
            90 -> {
                matrix.postRotate(90f)
                matrix.postTranslate(uprightWidth.toFloat(), 0f)
            }
            180 -> {
                matrix.postRotate(180f)
                matrix.postTranslate(uprightWidth.toFloat(), uprightHeight.toFloat())
            }
            270 -> {
                matrix.postRotate(270f)
                matrix.postTranslate(0f, uprightHeight.toFloat())
            }
        }
        Canvas(upright).drawBitmap(source, matrix, paint)
        return upright
    }

    private fun copyRgba(
        buffer: ByteBuffer,
        rowStride: Int,
        pixelStride: Int,
        width: Int,
        height: Int,
        bitmap: Bitmap
    ) {
        buffer.rewind()
        if (rowStride == width * 4 && pixelStride == 4) {
            bitmap.copyPixelsFromBuffer(buffer)
            return
        }
        val tight = width * height * 4
        if (copyBuffer.capacity() < tight) {
            copyBuffer = ByteBuffer.allocate(tight)
        }
        copyBuffer.clear()
        val row = ByteArray(rowStride)
        for (y in 0 until height) {
            buffer.position(min(y * rowStride, buffer.limit()))
            val count = min(rowStride, buffer.remaining())
            buffer.get(row, 0, count)
            copyBuffer.put(row, 0, width * 4)
        }
        copyBuffer.flip()
        bitmap.copyPixelsFromBuffer(copyBuffer)
    }

    private fun bitmap(width: Int, height: Int, reuse: Bitmap?): Bitmap {
        if (reuse != null && reuse.width == width && reuse.height == height) return reuse
        reuse?.recycle()
        return createBitmap(width, height, Bitmap.Config.ARGB_8888)
    }
}

data class PreparedFrame(
    val letterbox: com.senkrov.autoeye.detect.Letterbox,
    val rgb: FloatArray
)
