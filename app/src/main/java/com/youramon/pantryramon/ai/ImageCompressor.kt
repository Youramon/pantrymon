package com.youramon.pantryramon.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

object ImageCompressor {
    private const val MAX_EDGE_PX = 1280
    private const val JPEG_QUALITY = 80

    suspend fun compressForVision(rawBytes: ByteArray): ByteArray = withContext(Dispatchers.Default) {
        if (rawBytes.isEmpty()) return@withContext rawBytes
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
            val width = bounds.outWidth
            val height = bounds.outHeight
            if (width <= 0 || height <= 0) return@withContext rawBytes

            var sampleSize = 1
            while (max(width / sampleSize, height / sampleSize) > MAX_EDGE_PX * 2) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
                ?: return@withContext rawBytes

            val longest = max(decoded.width, decoded.height)
            val scaled = if (longest > MAX_EDGE_PX) {
                val ratio = MAX_EDGE_PX.toDouble() / longest.toDouble()
                val targetW = max(1, (decoded.width * ratio).roundToInt())
                val targetH = max(1, (decoded.height * ratio).roundToInt())
                Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also {
                    if (it !== decoded) decoded.recycle()
                }
            } else {
                decoded
            }

            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            scaled.recycle()
            val compressed = out.toByteArray()
            if (compressed.isNotEmpty() && compressed.size < rawBytes.size) compressed else rawBytes
        }.getOrDefault(rawBytes)
    }
}
