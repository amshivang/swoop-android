// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.ui.theme

import android.animation.ValueAnimator
import androidx.compose.animation.core.CubicBezierEasing

/** Shared motion tokens aligned with transitions-polish timings and reduced-motion hygiene. */
object MetaMotion {
    const val QUICK_MS = 150
    const val FAST_MS = 250
    const val PRESS_SCALE = 0.97f
    val SmoothOut = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

    fun enabled(): Boolean = ValueAnimator.areAnimatorsEnabled()
}
