// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.a11y

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.os.Build
import android.view.Display
import androidx.annotation.RequiresApi
import gg.amshivang.swoop.core.command.Screenshot
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine

/** Screenshots through the accessibility service (Android 11+), as a JPEG whose longest side is capped. */
class Screenshotter(private val service: AccessibilityService) {
    private val executor = Dispatchers.IO.asExecutor()

    suspend fun jpeg(maxSide: Int, quality: Double, maxBytes: Int = Int.MAX_VALUE): Screenshot {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return Screenshot.Unavailable("api_level")
        var shot = take()
        // The system allows about three screenshots a second.
        if (shot is Shot.Failed && shot.code == AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT) {
            delay(RETRY_MS)
            shot = take()
        }
        return when (shot) {
            is Shot.Taken -> encode(shot.bitmap, maxSide, quality, maxBytes)
            is Shot.Failed -> Screenshot.Unavailable(reason(shot.code))
        }
    }

    private sealed class Shot {
        class Taken(val bitmap: Bitmap) : Shot()
        class Failed(val code: Int) : Shot()
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private suspend fun take(): Shot = suspendCancellableCoroutine { cont ->
        service.takeScreenshot(Display.DEFAULT_DISPLAY, executor, object : AccessibilityService.TakeScreenshotCallback {
            override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                val buffer = result.hardwareBuffer
                var hardware: Bitmap? = null
                val software = try {
                    hardware = Bitmap.wrapHardwareBuffer(buffer, result.colorSpace)
                    hardware?.copy(Bitmap.Config.ARGB_8888, false)
                } finally {
                    hardware?.recycle()
                    buffer.close()
                }
                if (cont.isActive) {
                    cont.resume(if (software != null) Shot.Taken(software) else Shot.Failed(-1))
                } else {
                    software?.recycle()
                }
            }

            override fun onFailure(errorCode: Int) {
                if (cont.isActive) cont.resume(Shot.Failed(errorCode))
            }
        })
    }

    private fun encode(bitmap: Bitmap, maxSide: Int, quality: Double, maxBytes: Int): Screenshot {
        val scaled = mutableMapOf<Int, Bitmap>()
        val candidates = if (maxBytes < Int.MAX_VALUE) {
            listOf(maxSide to quality) +
                FALLBACK_QUALITIES.filter { it < quality }.map { maxSide to it } +
                (minOf(maxSide, FALLBACK_SIDE) to FALLBACK_QUALITIES.last())
        } else {
            listOf(maxSide to quality)
        }
        return try {
            var last: Screenshot.Jpeg? = null
            for ((side, q) in candidates.distinct()) {
                val scale = minOf(1.0, side.toDouble() / maxOf(bitmap.width, bitmap.height))
                val target = if (scale < 1.0) {
                    scaled.getOrPut(side) {
                        val w = (bitmap.width * scale).toInt().coerceAtLeast(1)
                        val h = (bitmap.height * scale).toInt().coerceAtLeast(1)
                        Bitmap.createScaledBitmap(bitmap, w, h, true)
                    }
                } else {
                    bitmap
                }
                val out = ByteArrayOutputStream()
                target.compress(Bitmap.CompressFormat.JPEG, (q * 100).toInt().coerceIn(1, 100), out)
                val jpeg = Screenshot.Jpeg(out.toByteArray(), target.width, target.height)
                last = jpeg
                if (jpeg.bytes.size <= maxBytes) return jpeg
            }
            last ?: Screenshot.Unavailable("failed")
        } finally {
            scaled.values.forEach { if (it !== bitmap) it.recycle() }
            bitmap.recycle()
        }
    }

    private fun reason(code: Int): String = when (code) {
        AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT -> "rate_limited"
        SECURE_WINDOW -> "secure_window"
        else -> "failed"
    }

    private companion object {
        const val RETRY_MS = 400L
        /** `ERROR_TAKE_SCREENSHOT_SECURE_WINDOW` (Android 14); a FLAG_SECURE window refuses screenshots. */
        const val SECURE_WINDOW = 6
        val FALLBACK_QUALITIES = listOf(0.5, 0.35)
        const val FALLBACK_SIDE = 512
    }
}
