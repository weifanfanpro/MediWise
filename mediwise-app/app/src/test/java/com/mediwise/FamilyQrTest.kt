package com.mediwise

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import com.mediwise.ui.screen.family.FamilyQr
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FamilyQrTest {

    @Test
    fun parseAccount_acceptsOwnPayloadAndPlainId() {
        assertEquals("u123", FamilyQr.parseAccount("mediwise://family-bind/u123"))
        assertEquals("u123", FamilyQr.parseAccount("  u123  "))
    }

    @Test
    fun parseAccount_rejectsInvalidOrForeignLinks() {
        assertNull(FamilyQr.parseAccount(""))
        assertNull(FamilyQr.parseAccount("https://example.com/a"))
        assertNull(FamilyQr.parseAccount("mediwise://family-bind/"))
        assertNull(FamilyQr.parseAccount(null))
    }

    @Test
    fun zxingRoundTrip_encodesAndDecodesPayload() {
        val content = FamilyQr.payload("user_001")
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 300, 300)
        val size = matrix.width
        val bytes = ByteArray(size * size) { i ->
            if (matrix[i % size, i / size]) 0 else 255.toByte()
        }
        // 黑=0 白=255 的亮度矩阵应能被 ZXing 解码回原文
        val result = QRCodeReader().decode(BinaryBitmap(HybridBinarizer(
            com.google.zxing.PlanarYUVLuminanceSource(bytes, size, size, 0, 0, size, size, false)
        )))
        assertEquals(content, result.text)
        assertEquals("user_001", FamilyQr.parseAccount(result.text))
    }
}
