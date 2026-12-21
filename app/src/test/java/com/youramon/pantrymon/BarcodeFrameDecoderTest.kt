package com.youramon.pantrymon

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import com.youramon.pantrymon.ui.pantry.BarcodeFrameDecoder
import org.junit.Assert.assertEquals
import org.junit.Test

class BarcodeFrameDecoderTest {

    private val decoder = BarcodeFrameDecoder()

    @Test
    fun decodesEan13FoodBarcode() {
        val code = "4006381333931"
        val (w, h) = 480 to 240
        val yData = renderBarcodeAsLuminance(code, BarcodeFormat.EAN_13, w, h)
        assertEquals(code, decoder.decodeLuminance(yData, w, h))
    }

    @Test
    fun decodesEan8AndUpcABarcodes() {
        val ean8 = "96385074"
        val ean8Frame = renderBarcodeAsLuminance(ean8, BarcodeFormat.EAN_8, 420, 220)
        assertEquals(ean8, decoder.decodeLuminance(ean8Frame, 420, 220))

        val upcA = "036000291452"
        val upcAFrame = renderBarcodeAsLuminance(upcA, BarcodeFormat.UPC_A, 480, 240)
        assertEquals(upcA, decoder.decodeLuminance(upcAFrame, 480, 240))
    }

    @Test
    fun decodesCode128AndQrCode() {
        val code128 = "PANTRYMON-12345"
        val code128Frame = renderBarcodeAsLuminance(code128, BarcodeFormat.CODE_128, 520, 200)
        assertEquals(code128, decoder.decodeLuminance(code128Frame, 520, 200))

        val qr = "https://pantrymon.example"
        val qrFrame = renderBarcodeAsLuminance(qr, BarcodeFormat.QR_CODE, 360, 360)
        assertEquals(qr, decoder.decodeLuminance(qrFrame, 360, 360))
    }

    @Test
    fun decodes90DegreeRotatedEan13Barcode() {
        val code = "4006381333931"
        val (w, h) = 480 to 220
        val horizontal = renderBarcodeAsLuminance(code, BarcodeFormat.EAN_13, w, h)
        val vertical = rotate90Clockwise(horizontal, w, h)
        assertEquals(code, decoder.decodeLuminance(vertical, h, w))
    }

    private fun renderBarcodeAsLuminance(
        content: String,
        format: BarcodeFormat,
        width: Int,
        height: Int
    ): ByteArray {
        val margin = 24
        val innerW = (width - margin * 2).coerceAtLeast(1)
        val innerH = (height - margin * 2).coerceAtLeast(1)
        val matrix = MultiFormatWriter().encode(
            content,
            format,
            innerW,
            innerH,
            mapOf(EncodeHintType.MARGIN to 4)
        )
        val out = ByteArray(width * height) { 0xFF.toByte() }
        for (y in 0 until matrix.height) {
            val rowOffset = (y + margin) * width
            for (x in 0 until matrix.width) {
                if (matrix.get(x, y)) {
                    out[rowOffset + x + margin] = 0x10.toByte()
                }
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
}
