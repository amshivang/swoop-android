// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.pairing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Offline QR code decoder using ZXing for camera frames and imported QR images. */
object QrImageDecoder {
    private const val MAX_IMAGE_DIM = 2048
    private const val MAX_IMAGE_BYTES = 16 * 1024 * 1024

    fun decodeFromBitmap(bitmap: Bitmap): String? {
        if (bitmap.width <= 0 || bitmap.height <= 0) return null
        val readable = prepareBitmap(bitmap) ?: return null
        try {
            val w = readable.width
            val h = readable.height
            val pixels = IntArray(w * h)
            readable.getPixels(pixels, 0, w, 0, 0, w, h)
            val source = RGBLuminanceSource(w, h, pixels)
            val reader = MultiFormatReader().apply {
                setHints(
                    mapOf(
                        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                        DecodeHintType.TRY_HARDER to true,
                    ),
                )
            }
            val attempts = listOf(
                BinaryBitmap(HybridBinarizer(source)),
                BinaryBitmap(HybridBinarizer(source.invert())),
                BinaryBitmap(GlobalHistogramBinarizer(source)),
            )
            for (candidate in attempts) {
                try {
                    return reader.decodeWithState(candidate).text
                } catch (_: ReaderException) {
                    reader.reset()
                }
            }
            return null
        } finally {
            if (readable !== bitmap) readable.recycle()
        }
    }

    suspend fun decodeFromUri(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        val bitmap = decodeBitmapFromUri(context, uri) ?: return@withContext null
        try {
            decodeFromBitmap(bitmap)
        } finally {
            bitmap.recycle()
        }
    }

    private fun prepareBitmap(bitmap: Bitmap): Bitmap? {
        val hardware = bitmap.config == Bitmap.Config.HARDWARE
        val maxSide = maxOf(bitmap.width, bitmap.height)
        if (!hardware && maxSide <= MAX_IMAGE_DIM) return bitmap
        val scale = if (maxSide > MAX_IMAGE_DIM) MAX_IMAGE_DIM.toFloat() / maxSide else 1f
        val targetW = (bitmap.width * scale).toInt().coerceAtLeast(1)
        val targetH = (bitmap.height * scale).toInt().coerceAtLeast(1)
        val source = if (hardware) {
            bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: return null
        } else {
            bitmap
        }
        if (targetW == source.width && targetH == source.height) return source
        return try {
            Bitmap.createScaledBitmap(source, targetW, targetH, true)
        } finally {
            if (source !== bitmap) source.recycle()
        }
    }

    private fun readBoundedBytes(context: Context, uri: Uri): ByteArray? {
        val afd = runCatching { context.contentResolver.openAssetFileDescriptor(uri, "r") }.getOrNull()
        if (afd != null) {
            val length = afd.use { it.length }
            if (length > MAX_IMAGE_BYTES) return null
        }
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                var total = 0
                while (true) {
                    val toRead = minOf(buffer.size, MAX_IMAGE_BYTES + 1 - total)
                    val n = stream.read(buffer, 0, toRead)
                    if (n < 0) break
                    total += n
                    if (total > MAX_IMAGE_BYTES) return@use null
                    out.write(buffer, 0, n)
                }
                out.toByteArray()
            }
        }.getOrNull()
    }

    private fun decodeBitmapFromUri(context: Context, uri: Uri): Bitmap? {
        val bytes = readBoundedBytes(context, uri) ?: return null
        if (bytes.isEmpty()) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val decoded = runCatching {
                val src = ImageDecoder.createSource(ByteBuffer.wrap(bytes))
                ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.isMutableRequired = false
                    val w = info.size.width
                    val h = info.size.height
                    val maxSide = maxOf(w, h)
                    if (maxSide > MAX_IMAGE_DIM) {
                        val scale = MAX_IMAGE_DIM.toFloat() / maxSide
                        decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
                    }
                }
            }.getOrNull()
            if (decoded != null) return decoded
        }
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            var maxSide = maxOf(bounds.outWidth, bounds.outHeight)
            while (maxSide / sample > MAX_IMAGE_DIM) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        }.getOrNull()
    }
}
