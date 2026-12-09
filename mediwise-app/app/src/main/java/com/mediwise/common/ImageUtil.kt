package com.mediwise.common

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/**
 * 图片读取与压缩。
 * 上传前统一压缩，既控制流量也避免后端 10MB 限制。
 */
object ImageUtil {

    /** 从 content Uri 读取图片并压缩。 */
    fun loadCompressed(
        context: Context,
        uri: Uri,
        maxSide: Int = 1600,
        quality: Int = 85
    ): ByteArray? {
        val raw = runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull() ?: return null

        val rotation = readRotation(context, uri)
        return compress(raw, maxSide, quality, rotation)
    }

    /**
     * 压缩图片字节流。
     * [rotationDegrees] 为 0 时自动读 EXIF，避免相机竖拍喂给 AI 时方向颠倒。
     */
    fun compress(
        bytes: ByteArray,
        maxSide: Int = 1600,
        quality: Int = 85,
        rotationDegrees: Int = 0
    ): ByteArray {
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return bytes
        val degrees = if (rotationDegrees != 0) rotationDegrees else readRotationFromBytes(bytes)

        val scaled = run {
            val scale = minOf(1f, maxSide.toFloat() / maxOf(bitmap.width, bitmap.height))
            if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    bitmap,
                    (bitmap.width * scale).toInt().coerceAtLeast(1),
                    (bitmap.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                bitmap
            }
        }

        val rotated = if (degrees != 0) {
            val m = Matrix().apply { postRotate(degrees.toFloat()) }
            Bitmap.createBitmap(scaled, 0, 0, scaled.width, scaled.height, m, true)
        } else {
            scaled
        }

        val out = ByteArrayOutputStream()
        rotated.compress(Bitmap.CompressFormat.JPEG, quality, out)
        if (scaled !== bitmap) scaled.recycle()
        if (rotated !== scaled && rotated !== bitmap) rotated.recycle()
        bitmap.recycle()
        return out.toByteArray()
    }

    /** 读取 EXIF 旋转角，避免相机拍摄的照片方向错乱。 */
    private fun readRotation(context: Context, uri: Uri): Int {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                orientationToDegrees(
                    ExifInterface(stream).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                )
            } ?: 0
        }.getOrDefault(0)
    }

    private fun readRotationFromBytes(bytes: ByteArray): Int {
        return runCatching {
            orientationToDegrees(
                ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            )
        }.getOrDefault(0)
    }

    private fun orientationToDegrees(orientation: Int): Int = when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90
        ExifInterface.ORIENTATION_ROTATE_180 -> 180
        ExifInterface.ORIENTATION_ROTATE_270 -> 270
        else -> 0
    }
}
