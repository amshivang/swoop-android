// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.avatar

import org.junit.Assert.*
import org.junit.Test

class MusePixelTest {
    @Test fun overlayHasClearBackgroundAndOpaqueCharacter() {
        for (mode in listOf(MuseMode.IDLE, MuseMode.LISTENING, MuseMode.THINKING, MuseMode.SPEAKING)) {
            val pose = MusePose.still(MuseLook(mode))
            val pixels = IntArray(4096)
            assertTrue(MusePixel.render(MusePixel.Renderer.OVERLAY, pose, pixels))
            assertEquals(0, pixels.first())
            assertTrue(pixels.count { it == 0 } > 500)
            assertTrue(pixels.count { it ushr 24 == 255 } > 200)
            assertTrue(MusePixel.render(MusePixel.Renderer.LIVE, pose, pixels))
            assertTrue(pixels.all { it ushr 24 == 255 })
        }
    }

    @Test fun availabilityMatchesBuild() {
        assertTrue(MusePixel.available)
        assertNotNull(MusePixel.accent(MuseMode.IDLE, false))
        assertNotNull(MuseStills.frame(MuseLook(MuseMode.IDLE), false))
    }

    @Test fun sdkPaletteMatchesModeOrder() {
        val expected = listOf(0xa9c0ff, 0xa77dff, 0x5cb8ff, 0xe07bff, 0x6ff0bf, 0xff5c5c, 0x7c72d0)
        assertEquals(expected, MuseMode.entries.map { MusePixel.accent(it, false) })
        assertEquals(0xffb54d, MusePixel.accent(MuseMode.THINKING, true))
        assertEquals(0xa77dff, MusePixel.accent(MuseMode.IDLE, true))
        assertEquals(0xffb54d, museAccent(MuseLook(MuseMode.THINKING, working = true))?.let {
            ((it.red * 255f + 0.5f).toInt() shl 16) or
                ((it.green * 255f + 0.5f).toInt() shl 8) or
                (it.blue * 255f + 0.5f).toInt()
        })
    }

    @Test fun portraitsContainOpaqueArtAndLiveMouthMoves() {
        for (mode in MuseMode.entries) {
            val pixels = checkNotNull(MuseStills.frame(MuseLook(mode), false))
            assertTrue(pixels.all { it ushr 24 == 255 })
            assertTrue(mode.name, pixels.toSet().size > 2)
        }
        val pose = MusePose.still(MuseLook(MuseMode.SPEAKING))
        fun live(level: Float) = IntArray(4096).also {
            assertTrue(MusePixel.render(MusePixel.Renderer.LIVE, pose.copy(level = level), it))
        }
        assertFalse(live(0f).contentEquals(live(1f)))
    }

    @Test fun allModesAndHappyRenderCleanlyInLiveAndOverlay() {
        val engineLive = MusePixelEngine()
        val engineOverlay = MusePixelEngine()
        val liveOut = IntArray(MusePixel.SIZE * MusePixel.SIZE)
        val overlayOut = IntArray(MusePixel.SIZE * MusePixel.SIZE)
        val looks = MuseMode.entries.map { MuseLook(it) } + MuseLook(MuseMode.THINKING, working = true)
        for (look in looks) {
            val pose = MusePose.still(look, happy = 0.8f)
            engineLive.render(pose, liveOut, transparentBg = false)
            engineOverlay.render(pose, overlayOut, transparentBg = true)
            assertTrue(liveOut.all { it ushr 24 == 255 })
            assertEquals(0, overlayOut.first())
            assertTrue(overlayOut.count { it ushr 24 == 255 } > 200)
        }
    }

    @Test fun rendererInstancesKeepIndependentPaletteAndGestureState() {
        val baseline = MusePixelEngine()
        val liveOut = IntArray(MusePixel.SIZE * MusePixel.SIZE)
        val overlayOut = IntArray(MusePixel.SIZE * MusePixel.SIZE)
        val stillOut = IntArray(MusePixel.SIZE * MusePixel.SIZE)
        val baselineOut = IntArray(MusePixel.SIZE * MusePixel.SIZE)

        // Independent MusePixelEngine instances never perturb one another
        val idlePose = MusePose.still(MuseLook(MuseMode.IDLE))
        val errorPose = MusePose.still(MuseLook(MuseMode.ERROR))
        val speakingPose = MusePose(MuseMode.SPEAKING, time = 30.0f, modeTime = 1.2f, level = 0.85f, happy = 0f, working = false)

        val isolatedLive = MusePixelEngine()
        val isolatedOverlay = MusePixelEngine()
        val isolatedStill = MusePixelEngine()

        isolatedStill.render(errorPose, stillOut, transparentBg = false)
        isolatedOverlay.render(speakingPose, overlayOut, transparentBg = true)
        isolatedLive.render(idlePose, liveOut, transparentBg = false)
        baseline.render(idlePose, baselineOut, transparentBg = false)
        assertArrayEquals(baselineOut, liveOut)

        // End-to-end MusePixel.Renderer isolation: settle STILL=ERROR, LIVE=IDLE, OVERLAY=LISTENING,
        // then render with tiny dt=0.001f so any shared palette state would bleed across renderers.
        for (i in 0..60) {
            val t = 100f + i * 0.04f
            val mt = 3f + i * 0.04f
            MusePixel.render(MusePixel.Renderer.STILL, MusePose(MuseMode.ERROR, t, mt, 0f, 0f, false), stillOut)
            MusePixel.render(MusePixel.Renderer.LIVE, MusePose(MuseMode.IDLE, t, mt, 0f, 0f, false), liveOut)
            MusePixel.render(MusePixel.Renderer.OVERLAY, MusePose(MuseMode.LISTENING, t, mt, 0.5f, 0f, false), overlayOut)
        }
        MusePixel.render(MusePixel.Renderer.STILL, MusePose(MuseMode.ERROR, 102.401f, 5.401f, 0f, 0f, false), stillOut)
        MusePixel.render(MusePixel.Renderer.LIVE, MusePose(MuseMode.IDLE, 102.401f, 5.401f, 0f, 0f, false), liveOut)
        MusePixel.render(MusePixel.Renderer.OVERLAY, MusePose(MuseMode.LISTENING, 102.401f, 5.401f, 0.5f, 0f, false), overlayOut)

        fun aura1Argb(acc: Int): Int {
            val r = (((acc ushr 16) and 0xff) * 0.16f + 0.5f).toInt().coerceIn(0, 255)
            val g = (((acc ushr 8) and 0xff) * 0.16f + 0.5f).toInt().coerceIn(0, 255)
            val b = ((acc and 0xff) * 0.16f + 0.5f).toInt().coerceIn(0, 255)
            val c565 = ((r ushr 3) shl 11) or ((g ushr 2) shl 5) or (b ushr 3)
            val r8 = ((c565 ushr 11) and 0x1f) * 255 / 31
            val g8 = ((c565 ushr 5) and 0x3f) * 255 / 63
            val b8 = (c565 and 0x1f) * 255 / 31
            return (0xff shl 24) or (r8 shl 16) or (g8 shl 8) or b8
        }

        val errorAura1 = aura1Argb(0xff5c5c)
        val idleAura1 = aura1Argb(0xa77dff)
        val listenAura1 = aura1Argb(0x5cb8ff)

        assertTrue(stillOut.contains(errorAura1))
        assertFalse(stillOut.contains(idleAura1))
        assertTrue(liveOut.contains(idleAura1))
        assertFalse(liveOut.contains(errorAura1))
        assertFalse(liveOut.contains(listenAura1))
        assertTrue(overlayOut.contains(listenAura1))
        assertFalse(overlayOut.contains(idleAura1))
        assertFalse(overlayOut.contains(errorAura1))
        assertEquals(0, overlayOut.first())
        assertEquals(0xff000000.toInt(), liveOut.first())
    }

    @Test fun speakingChoreographyDistinguishesSilenceFromVoiceAndCaptionFallback() {
        val state = MuseSpeakingState()
        // Caption-only speaking (level = 0): fallback rhythm opens mouth after 0.12s
        var maxCaptionMouth = 0f
        for (step in 0..30) {
            state.update(speaking = true, rawDt = 0.04f, modeTime = step * 0.04f, rawLevel = 0f)
            if (state.mouth > maxCaptionMouth) maxCaptionMouth = state.mouth
        }
        assertFalse(state.heardVoice)
        assertTrue(maxCaptionMouth > 0.1f)

        // Once real voice arrives and drops silent, mouth closes during pause
        state.update(speaking = true, rawDt = 0.04f, modeTime = 1.24f, rawLevel = 0.9f)
        assertTrue(state.heardVoice)
        for (step in 0..20) {
            state.update(speaking = true, rawDt = 0.04f, modeTime = 1.28f + step * 0.04f, rawLevel = 0f)
        }
        assertTrue(state.quiet > 0.28f)
        assertTrue(state.mouth < 0.05f)
    }

    @Test fun renderRequiresFullGridBuffer() {
        assertThrows(IllegalArgumentException::class.java) {
            MusePixel.render(MusePixel.Renderer.LIVE, MusePose.still(MuseLook(MuseMode.IDLE)), IntArray(4095))
        }
    }
}
