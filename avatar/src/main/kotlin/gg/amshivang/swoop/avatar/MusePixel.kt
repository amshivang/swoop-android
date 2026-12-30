// Portions translated from the Muse Gadget SDK (esp32/avatar/muse_pixel.c, esp32/components/muse/muse_pixel.h, commit 6a1630e),
// Copyright (c) Meta Platforms, Inc. and affiliates. Licensed under the Apache License, Version 2.0.
// Modified for Swoop for Android. See NOTICE and THIRD_PARTY_NOTICES.md.
// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Shivang Shukla (amshivang)

package gg.amshivang.swoop.avatar

/**
 * Pure-Kotlin port of the gadget's standard 64×64 avatar renderer (`muse_pixel.c` of the Muse Gadget SDK).
 * Each [Renderer] owns an independent [MusePixelEngine] instance so LIVE, STILL, and OVERLAY never
 * share or disturb one another's palette blend, gaze, or gesture state.
 */
object MusePixel {
    const val SIZE = MusePixelEngine.SIZE

    enum class Renderer { LIVE, STILL, OVERLAY }

    val available: Boolean = true

    private val engines = Array(Renderer.entries.size) { MusePixelEngine() }

    /** One frame into [out] (SIZE × SIZE, ARGB, optional [backgroundRgb] tint and transparent background). */
    fun render(
        renderer: Renderer,
        pose: MusePose,
        out: IntArray,
        transparentBg: Boolean = renderer == Renderer.OVERLAY,
        backgroundRgb: Int? = null,
    ): Boolean {
        require(out.size >= SIZE * SIZE)
        val engine = engines[renderer.ordinal]
        synchronized(engine) {
            if (backgroundRgb != null) engine.setBackground(backgroundRgb)
            engine.render(pose, out, transparentBg = transparentBg)
        }
        return true
    }

    /** The mode's accent as 0xRRGGBB, the colour the gadget's lamp shows. */
    fun accent(mode: MuseMode, working: Boolean): Int? =
        MusePixelEngine.accent(mode, working && mode == MuseMode.THINKING)
}

/** Portraits per look, painted once. */
internal object MuseStills {
    private data class Key(val look: MuseLook, val happy: Boolean, val transparentBg: Boolean, val backgroundRgb: Int?)
    private val cache = HashMap<Key, IntArray>()

    @Synchronized
    fun frame(
        look: MuseLook,
        happy: Boolean,
        transparentBg: Boolean = false,
        backgroundRgb: Int? = null,
    ): IntArray? {
        if (!MusePixel.available) return null
        val key = Key(look.copy(level = null), happy, transparentBg, backgroundRgb)
        cache[key]?.let { return it }
        val pose = MusePose.still(look, if (happy) 1f else 0f)
        val out = IntArray(MusePixel.SIZE * MusePixel.SIZE)
        // The renderer blends its colours over time: 2.4 s of frames lets a portrait settle on its mode's palette.
        for (back in SETTLE_FRAMES downTo 0) {
            val shift = back * FRAME_S
            MusePixel.render(
                MusePixel.Renderer.STILL,
                pose.copy(time = pose.time - shift, modeTime = pose.modeTime - shift),
                out,
                transparentBg = transparentBg,
                backgroundRgb = backgroundRgb,
            )
        }
        cache[key] = out
        return out
    }

    private const val SETTLE_FRAMES = 60
    private const val FRAME_S = 1f / MuseClock.FPS
}
