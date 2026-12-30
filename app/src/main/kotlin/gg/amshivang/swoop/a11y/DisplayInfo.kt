// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.a11y

import android.content.Context
import android.graphics.Point as AndroidPoint
import android.hardware.display.DisplayManager
import android.os.Build
import android.util.DisplayMetrics
import android.view.Display
import android.view.WindowManager
import android.view.WindowMetrics
import androidx.annotation.RequiresApi
import gg.amshivang.swoop.SwoopApp
import gg.amshivang.swoop.core.command.Point

/**
 * The whole display (system bars included), in pixels and dp; Muse's coordinates are dp. Uses [WindowMetrics] on
 * Android 11+ (API 30+) and `Display.getRealMetrics` on earlier releases.
 */
class DisplayInfo(private val context: Context) {
    fun systemDensity(): Float {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            windowMetrics()?.density?.takeIf { it > 0f }?.let { return it }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return context.resources.displayMetrics.density
        }
        return legacyMetrics().density
    }

    fun scaleFactor(): Float {
        val app = context.applicationContext as? SwoopApp ?: return 1f
        return app.prefs.displayScale.value.coerceIn(0.5f, 2.0f)
    }

    fun density(): Float = systemDensity() * scaleFactor()

    fun sizePx(): AndroidPoint {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            windowMetrics()?.bounds?.let { return AndroidPoint(it.width(), it.height()) }
        }
        val m = legacyMetrics()
        return AndroidPoint(m.widthPixels, m.heightPixels)
    }

    fun sizeDp(): Point {
        val px = sizePx()
        val d = density().toDouble()
        return Point(px.x / d, px.y / d)
    }

    fun toPx(dp: Double): Float = (dp * density()).toFloat()

    @RequiresApi(Build.VERSION_CODES.R)
    private fun windowMetrics(): WindowMetrics? =
        context.getSystemService(WindowManager::class.java)?.maximumWindowMetrics

    private fun legacyMetrics(): DisplayMetrics {
        val display = context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
        return DisplayMetrics().also {
            @Suppress("DEPRECATION")
            display?.getRealMetrics(it) ?: it.setTo(context.resources.displayMetrics)
        }
    }
}
