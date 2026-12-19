package com.senkrov.autoeye.detect

import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * YOLO11n LiteRT file published by CI. The app downloads it into private storage and
 * refuses to open a file whose size or SHA-256 does not match this contract.
 */
object YoloWeights {
    const val FILE_NAME = "yolo11n.tflite"
    const val MIN_BYTES = 1_000_000L
    const val URL =
        "https://github.com/senkrov/auto-eye/releases/download/yolo11n/yolo11n.tflite"

    /** SHA-256 of the `yolo11n` release asset. A different file is rejected. */
    const val SHA256 = "cdc04e987afa048fd5e9c32c6982aa6624ec5e9a6685aeef5ca905027117e564"

    fun sha256(bytes: ByteArray): String = hex(MessageDigest.getInstance("SHA-256").digest(bytes))

    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(1024 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return hex(digest.digest())
    }

    fun accepts(size: Long, sha256: String): Boolean {
        return SHA256.length == 64 &&
            size >= MIN_BYTES &&
            sha256.equals(SHA256, ignoreCase = true)
    }

    fun accepts(file: File): Boolean {
        if (!file.isFile) return false
        return accepts(file.length(), sha256(file))
    }

    private fun hex(raw: ByteArray): String {
        val alphabet = "0123456789abcdef"
        val out = CharArray(raw.size * 2)
        var index = 0
        for (byte in raw) {
            val value = byte.toInt() and 0xff
            out[index++] = alphabet[value ushr 4]
            out[index++] = alphabet[value and 0x0f]
        }
        return String(out)
    }
}

/** Downloads [YoloWeights.URL] into [directory] and keeps the file only when it verifies. */
object YoloWeightInstaller {
    fun install(directory: File): File {
        directory.mkdirs()
        val destination = File(directory, YoloWeights.FILE_NAME)
        if (YoloWeights.accepts(destination)) return destination
        if (destination.exists() && !destination.delete()) {
            throw YoloWeightException("Could not replace ${destination.name}")
        }
        val partial = File(directory, YoloWeights.FILE_NAME + ".partial")
        if (partial.exists() && !partial.delete()) {
            throw YoloWeightException("Could not clear ${partial.name}")
        }
        try {
            download(YoloWeights.URL, partial)
            if (!YoloWeights.accepts(partial)) {
                throw YoloWeightException("Downloaded weights failed the size or SHA-256 check")
            }
            if (!partial.renameTo(destination) || !YoloWeights.accepts(destination)) {
                throw YoloWeightException("Could not store ${destination.name}")
            }
            return destination
        } catch (error: YoloWeightException) {
            partial.delete()
            destination.delete()
            throw error
        } catch (error: Exception) {
            partial.delete()
            throw YoloWeightException("Weight download failed: ${error.message}")
        }
    }

    private fun download(url: String, destination: File) {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 20_000
            readTimeout = 120_000
            setRequestProperty("User-Agent", "AutoEye")
            setRequestProperty("Accept", "application/octet-stream")
        }
        try {
            val code = connection.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                throw YoloWeightException("Weight download failed with HTTP $code")
            }
            connection.inputStream.use { input ->
                destination.outputStream().use { output -> input.copyTo(output) }
            }
        } finally {
            connection.disconnect()
        }
    }
}

class YoloWeightException(message: String) : Exception(message)
