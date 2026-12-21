package com.youramon.pantrymon.ui.pantry

import androidx.camera.core.ImageProxy
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer

/**
 * Pure FOSS (Apache 2.0) barcode decoder backed by ZXing core.
 * Supports center-cropped, full-frame, and 90-degree rotated Y-plane decoding
 * so food barcodes decode reliably in both horizontal and vertical orientations.
 */
class BarcodeFrameDecoder {
    private val reader = MultiFormatReader().apply {
        setHints(
            mapOf(
                DecodeHintType.POSSIBLE_FORMATS to SUPPORTED_FORMATS,
                DecodeHintType.TRY_HARDER to true
            )
        )
    }

    fun decode(proxy: ImageProxy): String? {
        val plane = proxy.planes.firstOrNull() ?: return null
        val yBytes = extractLuminance(plane.buffer, proxy.width, proxy.height, plane.rowStride, plane.pixelStride)
        return decodeLuminance(yBytes, proxy.width, proxy.height)
    }

    fun decodeLuminance(yData: ByteArray, width: Int, height: Int): String? {
        if (width <= 0 || height <= 0 || yData.size < width * height) return null

        val hasCrop = width >= 320 && height >= 240
        if (hasCrop) {
            val cropW = (width * 0.75).toInt()
            val cropH = (height * 0.65).toInt()
            val cropLeft = (width - cropW) / 2
            val cropTop = (height - cropH) / 2
            val cropped = PlanarYUVLuminanceSource(yData, width, height, cropLeft, cropTop, cropW, cropH, false)
            tryDecodeSource(cropped)?.let { return it }
        }

        val full = PlanarYUVLuminanceSource(yData, width, height, 0, 0, width, height, false)
        tryDecodeSource(full)?.let { return it }

        val rotated = rotate90Clockwise(yData, width, height)
        val rotatedSource = PlanarYUVLuminanceSource(rotated, height, width, 0, 0, height, width, false)
        return tryDecodeSource(rotatedSource)
    }

    private fun tryDecodeSource(source: PlanarYUVLuminanceSource): String? {
        return decodeWithBinarizer(BinaryBitmap(HybridBinarizer(source)))
            ?: decodeWithBinarizer(BinaryBitmap(GlobalHistogramBinarizer(source)))
    }

    private fun decodeWithBinarizer(bitmap: BinaryBitmap): String? = try {
        reader.decodeWithState(bitmap).text?.trim()?.takeIf { it.isNotEmpty() }
    } catch (_: NotFoundException) {
        null
    } catch (_: Throwable) {
        null
    } finally {
        reader.reset()
    }

    private fun extractLuminance(
        buffer: java.nio.ByteBuffer,
        width: Int,
        height: Int,
        rowStride: Int,
        pixelStride: Int
    ): ByteArray {
        val dup = buffer.duplicate()
        val out = ByteArray(width * height)
        if (pixelStride == 1 && rowStride == width) {
            dup.rewind()
            dup.get(out, 0, minOf(out.size, dup.remaining()))
            return out
        }
        val rowBuffer = ByteArray(rowStride)
        val limit = dup.limit()
        for (row in 0 until height) {
            val rowStart = row * rowStride
            if (rowStart >= limit) break
            val available = minOf(rowStride, limit - rowStart)
            dup.position(rowStart)
            dup.get(rowBuffer, 0, available)
            val outOffset = row * width
            for (col in 0 until width) {
                val srcIndex = col * pixelStride
                out[outOffset + col] = if (srcIndex < available) rowBuffer[srcIndex] else 0
            }
        }
        return out
    }

    private fun rotate90Clockwise(data: ByteArray, width: Int, height: Int): ByteArray {
        val rotated = ByteArray(width * height)
        for (y in 0 until height) {
            val rowOffset = y * width
            val targetCol = height - 1 - y
            for (x in 0 until width) {
                rotated[x * height + targetCol] = data[rowOffset + x]
            }
        }
        return rotated
    }

    companion object {
        val SUPPORTED_FORMATS = listOf(
            BarcodeFormat.EAN_13,
            BarcodeFormat.EAN_8,
            BarcodeFormat.UPC_A,
            BarcodeFormat.UPC_E,
            BarcodeFormat.UPC_EAN_EXTENSION,
            BarcodeFormat.CODE_128,
            BarcodeFormat.CODE_39,
            BarcodeFormat.ITF,
            BarcodeFormat.QR_CODE,
            BarcodeFormat.DATA_MATRIX
        )
    }
}
