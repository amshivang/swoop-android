// Portions translated from the Muse Gadget SDK (esp32/avatar/muse_pixel.c, esp32/components/muse/muse_pixel.h, commit 6a1630e),
// Copyright (c) Meta Platforms, Inc. and affiliates. Licensed under the Apache License, Version 2.0.
// Modified for Swoop for Android. See NOTICE and THIRD_PARTY_NOTICES.md.
// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Shivang Shukla (amshivang)

package gg.amshivang.swoop.avatar

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure-Kotlin port of the Muse 64x64 procedural pixel-art renderer.
 *
 * Each [MusePixel.Renderer] owns an independent [MusePixelEngine] instance so
 * live, overlay, and portrait rendering maintain isolated palette blends,
 * blink/gaze timers, and speaking choreography.
 */
internal class MusePixelEngine {
    private val schemeR = FloatArray(5)
    private val schemeG = FloatArray(5)
    private val schemeB = FloatArray(5)
    private var schemeInit = false
    private var background = 0

    private val palArgb = IntArray(C_COUNT)
    private val fb = ByteArray(PIXEL_COUNT)
    private val mask = ByteArray(PIXEL_COUNT)

    private var rng = 0x9e3779b9.toInt()

    // Eye blink & gaze state
    private var nextBlink = 1.5f
    private var blinkStart = -10f
    private var nextGaze = 1.0f
    private var gx = 0f
    private var gy = 0f
    private var tgx = 0f
    private var tgy = 0f
    private var lastT = 0f

    // Speaking choreography & arm-transition state
    private val speech = MuseSpeakingState()
    private val prevArms = Array(2) { Limb() }
    private val fromArms = Array(2) { Limb() }
    private var prevMode = MuseMode.BOOT
    private var prevT = 0f
    private var armTransition = 1f

    // Scratch buffers reused across frames to avoid allocations
    private val faceU2 = IntArray(W)
    private val faceU4 = IntArray(W)
    private val armQ = Array(2) { LimbQ() }
    private val footQ = Array(2) { LimbQ() }
    private val arms = Array(2) { Limb() }
    private val feet = Array(2) { Limb() }
    private val armRow = BooleanArray(2)
    private val footRow = BooleanArray(2)
    private val row = RowState()
    private val body = AvatarGeom()
    private val ringAngles = Array(2) { RingAngles() }
    private val tempR = FloatArray(C_COUNT)
    private val tempG = FloatArray(C_COUNT)
    private val tempB = FloatArray(C_COUNT)

    fun setBackground(rgb: Int) {
        background = rgb and 0xffffff
    }

    fun render(pose: MusePose, out: IntArray, transparentBg: Boolean) {
        require(out.size >= PIXEL_COUNT)
        val dt = if (lastT > 0f) clampf(pose.time - lastT, 0f, 0.2f) else 0.04f
        lastT = pose.time

        val mode = pose.mode
        val fade = if (mode == MuseMode.OFF) clampf(1.0f - pose.modeTime / 1.3f, 0f, 1f) else 1.0f
        val happy = pose.happy
        val level = pose.level
        val t = pose.time
        val working = mode == MuseMode.THINKING && pose.working

        speech.update(mode == MuseMode.SPEAKING, dt, pose.modeTime, level)
        updatePalette(if (working) WORKING_SCHEME else SCHEMES[mode.ordinal], dt)
        val blink = updateEyes(pose, dt)

        fb.fill(C_BG.toByte())

        // Body motion
        var bob: Float
        val breatheRate = 2.0f
        var lean = 0f
        var hop = 0f
        when (mode) {
            MuseMode.LISTENING -> {
                bob = sin(t * 3.0f) * 0.6f
            }
            MuseMode.THINKING -> {
                if (working) {
                    bob = sin(t * 4.2f) * 0.5f
                } else {
                    bob = sin(t * 2.4f) * 0.8f
                    lean = sin(t * 1.3f) * 1.2f
                }
            }
            MuseMode.SPEAKING -> {
                bob = sin(t * 2.5f) * 0.25f - speech.energy * 0.65f
                lean = (speech.lift[1] - speech.lift[0]) * 0.65f
            }
            MuseMode.ERROR -> {
                bob = 1.0f
                lean = sin(t * 18.0f) * (if (pose.modeTime < 0.6f) 1.0f else 0.0f)
            }
            else -> {
                bob = sin(t * 1.8f) * 1.0f
            }
        }
        if (happy > 0f) {
            hop = abs(sin(t * 9.0f)) * 3.0f * happy
        }

        // Boot squash-and-pop
        val boot = if (mode == MuseMode.BOOT) clampf(pose.modeTime / 1.4f, 0f, 1f) else 1.0f
        val pop = if (mode == MuseMode.BOOT) clampf(pose.modeTime / 0.6f, 0f, 1f) else 1.0f
        val squash = 1.0f - (1.0f - pop) * 0.35f + sin(pop * 3.1416f) * 0.06f

        val breathe = sin(t * breatheRate + 1.0f) * 0.03f
        body.a = 16.0f * (1f + breathe) * (2.0f - squash) + level * 0.8f
        body.b = 23.0f * (1f - breathe) * squash
        body.cx = 32.0f + lean
        body.cy = 56.5f - body.b + bob * 0.5f - hop
        body.fa = body.a * 0.66f
        body.fb = 7.4f * squash
        body.fx = body.cx + lean * 0.3f
        body.fy = body.cy - body.b * 0.30f + bob * 0.3f
        if (mode == MuseMode.SPEAKING) {
            body.fy += speech.nod * 0.8f
        }

        // Background layers
        val auraR = 29.0f + level * 4.0f + sin(t * 1.5f) * 1.0f
        val auraS = (0.75f * boot + level * 0.4f) * fade
        drawAura(body.cx, body.cy - 3f, auraR, auraS)
        if (mode == MuseMode.LISTENING) {
            drawRings(body.cx, body.fy + 2f, t, level, 0.9f)
        } else if (mode == MuseMode.SPEAKING) {
            drawRings(body.cx, body.fy + 2f, t, level, 0.6f)
        }
        drawShadow(body.cx, 58.5f, 13.0f - hop * 0.8f)

        val spkSpeed = when {
            working -> 1.8f
            mode == MuseMode.THINKING -> 2.8f
            mode == MuseMode.LISTENING -> 1.2f
            mode == MuseMode.SPEAKING -> 1.5f
            else -> 0.6f
        }
        val spkCount = when {
            mode == MuseMode.BOOT -> (boot * 6f).toInt()
            working -> 3
            else -> (6f * fade).toInt()
        }
        drawSparkles(t, body.cx, body.cy, front = false, spkSpeed, spkCount)

        // Limbs
        val base = body.cy + body.b
        feet[0].set(body.cx - 7.0f, base - 0.5f + (if (happy > 0f) hop * 0.3f else 0f), -0.15f)
        feet[1].set(body.cx + 7.0f, base - 0.5f + (if (happy > 0f) hop * 0.3f else 0f), 0.15f)

        val adx = body.a + 0.3f
        val ay = body.cy + 4.0f
        when (mode) {
            MuseMode.LISTENING -> {
                arms[0].set(body.cx - adx + 1.0f, body.fy + 5.0f, 0.55f)
                arms[1].set(body.cx + adx - 1.0f, body.fy + 5.0f, -0.55f)
            }
            MuseMode.THINKING -> {
                if (working) {
                    val tapL = max(0f, sin(t * 11.0f)) * 1.6f
                    val tapR = max(0f, -sin(t * 11.0f)) * 1.6f
                    arms[0].set(body.cx - 6.0f, ay + 2.0f - tapL, 1.15f)
                    arms[1].set(body.cx + 6.0f, ay + 2.0f - tapR, -1.15f)
                } else {
                    arms[0].set(body.cx - adx, ay, -0.35f)
                    arms[1].set(body.cx + 7.5f, body.fy + body.fb + 3.5f, -1.1f)
                }
            }
            MuseMode.OFF -> {
                val w = sin(t * 12.0f) * 0.35f * fade
                arms[0].set(body.cx - adx, ay, -0.3f)
                arms[1].set(body.cx + adx + 1.0f, body.cy - 4.0f, -2.3f - w)
            }
            MuseMode.SPEAKING -> {
                for (i in 0..1) {
                    val side = if (i != 0) 1f else -1f
                    arms[i].set(
                        body.cx + side * (adx + speech.extend[i] * 3.2f - speech.inward[i] * 8.5f),
                        ay - speech.lift[i] * 10.0f - speech.extend[i] * 2.0f,
                        side * (0.30f + speech.lift[i] * 1.05f) + speech.wrist[i],
                    )
                }
            }
            else -> {
                val sway = sin(t * 1.8f + 0.6f) * 0.08f
                if (happy > 0f) {
                    val wig = sin(t * 14.0f) * 0.25f
                    arms[0].set(body.cx - adx - 1.0f, body.cy - 4.0f, 2.4f + wig)
                    arms[1].set(body.cx + adx + 1.0f, body.cy - 4.0f, -2.4f - wig)
                } else {
                    arms[0].set(body.cx - adx, ay, -0.3f + sway)
                    arms[1].set(body.cx + adx, ay, 0.3f - sway)
                }
            }
        }

        // Smooth hand blend across speaking transitions
        if (prevT > 0f && t - prevT < 0.25f && mode != prevMode &&
            (mode == MuseMode.SPEAKING || prevMode == MuseMode.SPEAKING)
        ) {
            fromArms[0].copyFrom(prevArms[0])
            fromArms[1].copyFrom(prevArms[1])
            armTransition = 0f
        }
        if (t - prevT > 0.25f) armTransition = 1f
        if (armTransition < 1f) {
            armTransition = clampf(armTransition + dt / 0.28f, 0f, 1f)
            val blend = MuseSpeakingState.ease(armTransition)
            for (i in 0..1) {
                arms[i].x = fromArms[i].x + (arms[i].x - fromArms[i].x) * blend
                arms[i].y = fromArms[i].y + (arms[i].y - fromArms[i].y) * blend
                arms[i].angle = fromArms[i].angle + (arms[i].angle - fromArms[i].angle) * blend
            }
        }
        prevArms[0].copyFrom(arms[0])
        prevArms[1].copyFrom(arms[1])
        prevMode = mode
        prevT = t

        drawAvatar(body, arms, feet)

        // Face
        val eyeY = body.fy - 0.5f
        val eyeDx = body.fa * 0.48f
        var eyeStyle = EYE_NORMAL
        var open = 1.0f - blink
        var mouth = MOUTH_SMILE
        var mouthOpen = 0f

        when (mode) {
            MuseMode.BOOT -> {
                open = if (pose.modeTime < 0.9f) 0.0f else clampf((pose.modeTime - 0.9f) / 0.3f, 0f, 1f)
            }
            MuseMode.LISTENING -> {
                eyeStyle = EYE_WIDE
                mouth = MOUTH_O
            }
            MuseMode.THINKING -> {
                open *= if (working) 1.0f else 0.85f
                mouth = if (working) MOUTH_SMILE else MOUTH_HMM
            }
            MuseMode.SPEAKING -> {
                mouth = MOUTH_TALK
                mouthOpen = clampf(speech.mouth * (if (speech.heardVoice) 2.0f / 3.0f else 0.5f), 0f, 0.45f)
                if (speech.heardVoice && speech.quiet > 0.52f) {
                    eyeStyle = EYE_HAPPY
                    mouth = MOUTH_GRIN
                    mouthOpen = 0f
                } else if (mouthOpen > 0.16f && (!speech.heardVoice || level < speech.energy * 0.8f)) {
                    mouth = MOUTH_O
                }
                if (speech.eyeWide > 0.4f) eyeStyle = EYE_WIDE
            }
            MuseMode.ERROR -> {
                eyeStyle = EYE_X
                mouth = MOUTH_FLAT
            }
            MuseMode.OFF -> {
                open = clampf((1.0f - pose.modeTime) * 1.5f, 0f, 1f)
                mouth = MOUTH_SMILE
            }
            else -> Unit
        }
        if (happy > 0.2f && mode != MuseMode.ERROR) {
            eyeStyle = EYE_HAPPY
            mouth = MOUTH_GRIN
        }

        var gazeX = gx
        if (mode == MuseMode.SPEAKING) {
            gazeX = clampf(gazeX + speech.gaze, -1f, 1f)
        }
        drawEye(body.fx - eyeDx, eyeY, open, eyeStyle, gazeX, gy)
        drawEye(body.fx + eyeDx, eyeY, open, eyeStyle, gazeX, gy)

        // Brows
        val bl = iround(body.fx - eyeDx)
        val br = iround(body.fx + eyeDx)
        val by = iround(eyeY) - 4
        when {
            working -> {
                px(bl - 1, by - 1, C_BROW); px(bl, by - 1, C_BROW)
                px(br - 1, by - 1, C_BROW); px(br, by - 1, C_BROW)
            }
            mode == MuseMode.THINKING -> {
                px(bl - 1, by + 1, C_BROW); px(bl, by + 1, C_BROW)
                px(br - 1, by, C_BROW); px(br, by - 1, C_BROW)
            }
            mode == MuseMode.LISTENING -> {
                px(bl - 1, by - 1, C_BROW); px(bl, by - 1, C_BROW)
                px(br - 1, by - 1, C_BROW); px(br, by - 1, C_BROW)
            }
            mode == MuseMode.SPEAKING -> {
                val raise = iround(speech.brow * 2f)
                px(bl - 1, by - raise, C_BROW); px(bl, by - raise, C_BROW)
                px(br - 1, by - raise, C_BROW); px(br, by - raise, C_BROW)
            }
        }

        val blush = 0.55f + happy * 0.45f + (if (mode == MuseMode.SPEAKING) 0.15f else 0.0f)
        drawBlush(iround(body.fx - body.fa * 0.72f), iround(eyeY + 2f), blush)
        drawBlush(iround(body.fx + body.fa * 0.72f), iround(eyeY + 2f), blush)

        drawMouth(iround(body.fx), iround(eyeY + 3f), mouth, mouthOpen)

        // Foreground
        drawSparkles(t, body.cx, body.cy, front = true, spkSpeed, spkCount)

        val top = body.cy - body.b
        if (mode == MuseMode.LISTENING || mode == MuseMode.SPEAKING) {
            drawWaves(body.cx, body.fy + 2f, body.a, level, t)
        }
        if (working) {
            drawKeys(body.cx, ay + 4.5f, t)
            drawSpinner(body.cx + 16f, top + 3f, t)
        } else if (mode == MuseMode.THINKING) {
            drawThoughtDots(body.cx + 14f, top + 2f, t)
        }
        if (happy > 0f) {
            drawHearts(body.cx, top + 1f, t, happy)
        }
        if (mode == MuseMode.ERROR) {
            drawAlert(iround(body.cx + 18f), iround(top - 1f))
        }

        for (i in 0 until PIXEL_COUNT) {
            val idx = fb[i].toInt() and 0xff
            out[i] = if (transparentBg && idx == C_BG) 0 else palArgb[idx]
        }
    }

    private fun updatePalette(target: Scheme, dt: Float) {
        val k = if (schemeInit) 1.0f - exp(-dt * 7.0f) else 1.0f
        for (i in 0 until 4) {
            val c = target.ramp[i]
            val tr = ((c ushr 16) and 0xff).toFloat()
            val tg = ((c ushr 8) and 0xff).toFloat()
            val tb = (c and 0xff).toFloat()
            schemeR[i] += (tr - schemeR[i]) * k
            schemeG[i] += (tg - schemeG[i]) * k
            schemeB[i] += (tb - schemeB[i]) * k
        }
        val ac = target.accent
        val ar = ((ac ushr 16) and 0xff).toFloat()
        val ag = ((ac ushr 8) and 0xff).toFloat()
        val ab = (ac and 0xff).toFloat()
        schemeR[4] += (ar - schemeR[4]) * k
        schemeG[4] += (ag - schemeG[4]) * k
        schemeB[4] += (ab - schemeB[4]) * k

        if (!schemeInit) {
            for (i in 0 until C_COUNT) {
                val c = FIXED[i]
                tempR[i] = ((c ushr 16) and 0xff).toFloat()
                tempG[i] = ((c ushr 8) and 0xff).toFloat()
                tempB[i] = (c and 0xff).toFloat()
            }
        } else {
            val bl = FIXED[C_BL]
            tempR[C_BL] = ((bl ushr 16) and 0xff).toFloat()
            tempG[C_BL] = ((bl ushr 8) and 0xff).toFloat()
            tempB[C_BL] = (bl and 0xff).toFloat()
            val wh = FIXED[C_WHITE]
            tempR[C_WHITE] = ((wh ushr 16) and 0xff).toFloat()
            tempG[C_WHITE] = ((wh ushr 8) and 0xff).toFloat()
            tempB[C_WHITE] = (wh and 0xff).toFloat()
        }

        tempR[C_BG] = ((background ushr 16) and 0xff).toFloat()
        tempG[C_BG] = ((background ushr 8) and 0xff).toFloat()
        tempB[C_BG] = (background and 0xff).toFloat()

        val accR = schemeR[4]
        val accG = schemeG[4]
        val accB = schemeB[4]

        tempR[C_G0] = schemeR[0]; tempG[C_G0] = schemeG[0]; tempB[C_G0] = schemeB[0]
        tempR[C_G1] = schemeR[1]; tempG[C_G1] = schemeG[1]; tempB[C_G1] = schemeB[1]
        tempR[C_G2] = schemeR[2]; tempG[C_G2] = schemeG[2]; tempB[C_G2] = schemeB[2]
        tempR[C_G3] = schemeR[3]; tempG[C_G3] = schemeG[3]; tempB[C_G3] = schemeB[3]
        tempR[C_ACC] = accR; tempG[C_ACC] = accG; tempB[C_ACC] = accB

        mixSlot(C_RIM, C_BL, accR, accG, accB, 0.45f)
        mixSlot(C_AURA1, C_BG, accR, accG, accB, 0.16f)
        mixSlot(C_AURA2, C_BG, accR, accG, accB, 0.34f)
        tempR[C_SPK] = accR + (tempR[C_WHITE] - accR) * 0.45f
        tempG[C_SPK] = accG + (tempG[C_WHITE] - accG) * 0.45f
        tempB[C_SPK] = accB + (tempB[C_WHITE] - accB) * 0.45f

        if (!schemeInit) {
            for (i in 0 until C_COUNT) {
                palArgb[i] = rgb565ToArgb(to565(tempR[i], tempG[i], tempB[i]))
            }
        }
        for (c in LIVE_SLOTS) {
            palArgb[c] = rgb565ToArgb(to565(tempR[c], tempG[c], tempB[c]))
        }
        schemeInit = true
    }

    private fun mixSlot(dst: Int, src: Int, br: Float, bg: Float, bb: Float, t: Float) {
        tempR[dst] = tempR[src] + (br - tempR[src]) * t
        tempG[dst] = tempG[src] + (bg - tempG[src]) * t
        tempB[dst] = tempB[src] + (bb - tempB[src]) * t
    }

    private fun updateEyes(p: MusePose, dt: Float): Float {
        if (p.time >= nextBlink) {
            blinkStart = p.time
            nextBlink = p.time + (if (frand() < 0.2f) 0.28f else 2.2f + frand() * 3.0f)
        }
        if (p.time >= nextGaze) {
            nextGaze = p.time + 1.2f + frand() * 2.4f
            if (frand() < 0.35f) {
                tgx = 0f
                tgy = 0f
            } else {
                tgx = frand() * 2f - 1f
                tgy = (frand() * 2f - 1f) * 0.6f
            }
        }

        var targetX = tgx
        var targetY = tgy
        if (p.mode == MuseMode.THINKING && p.working) {
            targetX = 0.35f * sin(p.modeTime * 2.1f)
            targetY = 0.45f
        } else {
            when (p.mode) {
                MuseMode.LISTENING -> {
                    targetX = 0f
                    targetY = 0.1f
                }
                MuseMode.THINKING -> {
                    targetX = 0.75f * sin(p.modeTime * 1.3f) + 0.25f
                    targetY = -0.85f
                }
                MuseMode.SPEAKING -> {
                    targetX *= 0.55f
                    targetY = 0f
                }
                else -> Unit
            }
        }

        val k = 1.0f - exp(-dt * 14.0f)
        gx += (targetX - gx) * k
        gy += (targetY - gy) * k

        val bt = (p.time - blinkStart) / 0.16f
        return if (bt < 0f || bt > 1f) 0f else 1.0f - abs(bt * 2f - 1f)
    }

    private fun frand(): Float {
        rng = rng xor (rng shl 13)
        rng = rng xor (rng ushr 17)
        rng = rng xor (rng shl 5)
        return (rng and 0xffffff).toFloat() / 0x1000000.toFloat()
    }

    private fun px(x: Int, y: Int, c: Int) {
        if (x in 0 until W && y in 0 until H) {
            fb[y * W + x] = c.toByte()
        }
    }

    private fun getPx(x: Int, y: Int): Int =
        if (x in 0 until W && y in 0 until H) fb[y * W + x].toInt() and 0xff else C_BG

    private fun stamp(rows: Array<String>, startRow: Int, x0: Int, y0: Int, fill: Int, alt: Int) {
        for (r in startRow until rows.size) {
            val row = rows[r]
            for (c in row.indices) {
                when (row[c]) {
                    '#' -> px(x0 + c, y0 + r - startRow, fill)
                    'o' -> px(x0 + c, y0 + r - startRow, alt)
                }
            }
        }
    }

    private fun drawAura(cx: Float, cy: Float, radius: Float, strength: Float) {
        if (radius <= 0f) return
        val x0 = (cx - radius - 1f).toInt()
        val x1 = (cx + radius + 1f).toInt()
        val y0 = (cy - radius - 1f).toInt()
        val y1 = (cy + radius + 1f).toInt()
        val cx16 = (cx * 16f).toInt()
        val r2 = (radius * radius * 256f).toInt()
        if (r2 <= 0) return
        val toIdx = (SQRT_LUT_N.toFloat() * 65536f / r2).toInt()
        val str = qf(strength)
        val tHigh = qf(0.55f)
        val q35 = qf(0.35f)
        val q90 = qf(0.9f)

        for (y in y0..y1) {
            val dy = ((y + 0.5f - cy) * 1.1f * 16f).toInt()
            val dy2 = dy * dy
            if (dy2 >= r2) continue
            for (x in x0..x1) {
                val dx = x * 16 + 8 - cx16
                val d2 = dx * dx + dy2
                if (d2 >= r2) continue
                val sqrtVal = SQRT_LUT[((d2 * toIdx) ushr 16).coerceIn(0, SQRT_LUT_N)]
                val intensity = ((ONE - sqrtVal) * str) shr Q
                val b = bayerQ(x, y)
                if (intensity > tHigh + ((b * q35) shr Q)) {
                    px(x, y, C_AURA2)
                } else if (intensity > (b * q90) shr Q) {
                    px(x, y, C_AURA1)
                }
            }
        }
    }

    private fun drawRings(cx: Float, cy: Float, t: Float, level: Float, speed: Float) {
        for (k in 0 until 2) {
            val ph = fracf(t * speed + k * 0.5f)
            val r = 20f + ph * 11f
            val fade = (1f - ph) * (0.35f + level)
            val n = (r * 2.2f).toInt()
            val cache = if (n in 1..RING_N_MAX) ringAngles[k] else null
            if (cache != null && cache.n != n) {
                for (i in 0 until n) {
                    val a = i * TAU / n
                    cache.c[i] = cos(a)
                    cache.s[i] = sin(a)
                }
                cache.n = n
            }
            for (i in 0 until n) {
                val c: Float
                val s: Float
                if (cache != null) {
                    c = cache.c[i]
                    s = cache.s[i]
                } else {
                    val a = i * TAU / n
                    c = cos(a)
                    s = sin(a)
                }
                val x = iround(cx + c * r)
                val y = iround(cy + s * r * 0.92f)
                val cur = getPx(x, y)
                if (cur == C_BG || cur == C_AURA1) {
                    if (bayer(x, y) < fade) {
                        px(x, y, if (fade > 0.6f) C_ACC else C_AURA2)
                    }
                }
            }
        }
    }

    private fun drawShadow(cx: Float, y: Float, halfW: Float) {
        for (r in 0 until 3) {
            val hw = halfW * (if (r == 1) 1.0f else 0.72f)
            if (hw <= 0f) continue
            val yRow = y.toInt() + r
            for (x in iround(cx - hw)..iround(cx + hw)) {
                val edge = abs(x + 0.5f - cx) / hw
                if (bayer(x, yRow) > edge * 0.8f) {
                    px(x, yRow, C_SHADOW)
                }
            }
        }
    }

    private fun fur(nx: Int, ny: Int, x: Int, y: Int, ox: Int, oy: Int): Int {
        val r2 = (nx * nx + ny * ny) shr Q
        val nz = if (r2 >= ONE) 0 else sqrtQ(ONE - r2)
        val l = (-QF_040 * nx - QF_050 * ny + QF_076 * nz) shr Q
        val b = bayerQ(x, y)
        val rx = x - ox
        val ry = y - oy
        val streak = (hash16(rx, (ry + (rx and 1) * 2) / 3) shr 4) - ONE / 2
        val lv = l + (((b - ONE / 2) * QF_020) shr Q) + ((streak * QF_022) shr Q)
        if (r2 > QF_086 && ((nx * QF_060 + ny * QF_080) shr Q) > QF_072 && b < QF_040) {
            return C_RIM
        }
        return when {
            lv > QF_095 -> C_BH
            lv > QF_062 -> C_BL
            lv > QF_028 -> C_BM
            else -> C_BD
        }
    }

    private fun drawAvatar(j: AvatarGeom, armsIn: Array<Limb>, feetIn: Array<Limb>) {
        mask.fill(M_NONE.toByte())
        for (i in 0..1) {
            armQ[i].setup(armsIn[i], 2.9f, 5.2f)
            footQ[i].setup(feetIn[i], 4.4f, 2.6f)
        }

        var x0 = (j.cx - j.a * 1.1f - 8f).toInt()
        var x1 = (j.cx + j.a * 1.1f + 8f).toInt()
        var y0 = (j.cy - j.b - 8f).toInt()
        var y1 = (j.cy + j.b + 5f).toInt()
        for (i in 0..1) {
            val lx = (armsIn[i].x - 6f).toInt()
            val rx = (armsIn[i].x + 6f).toInt()
            val ty = (armsIn[i].y - 6f).toInt()
            val by = (armsIn[i].y + 6f).toInt()
            if (lx < x0) x0 = lx
            if (rx > x1) x1 = rx
            if (ty < y0) y0 = ty
            if (by > y1) y1 = by
        }
        x0 = max(0, x0)
        y0 = max(0, y0)
        x1 = min(W - 1, x1)
        y1 = min(H - 1, y1)

        val ox = iround(j.cx)
        val oy = iround(j.cy)
        val cx = qf(j.cx)
        val fcx = qf(j.fx)
        val invFa = qf(1.0f / j.fa)

        for (x in x0..x1) {
            var fu = (((x * ONE + ONE / 2) - fcx) * invFa) shr Q
            fu = if (fu > 3 * ONE) 3 * ONE else if (fu < -3 * ONE) -3 * ONE else fu
            val fu2 = (fu * fu) shr Q
            faceU2[x] = fu2
            faceU4[x] = (fu2 * fu2) shr Q
        }

        val tuftAmp = qf(0.16f)
        val bodyInnerLimit = ONE - (tuftAmp + 1) / 2
        val bodyOuterLimit = ONE + tuftAmp / 2

        for (y in y0..y1) {
            row.setup(j, y + 0.5f)
            val fy = y * ONE + ONE / 2
            for (i in 0..1) {
                armRow[i] = abs(fy - armQ[i].y) <= armQ[i].r
                footRow[i] = abs(fy - footQ[i].y) <= footQ[i].r
            }
            val rowOff = y * W
            for (x in x0..x1) {
                val fx = x * ONE + ONE / 2

                var armHit = false
                for (a in 0..1) {
                    val aq = armQ[a]
                    if (armRow[a] && aq.contains(fx, fy)) {
                        mask[rowOff + x] = M_ARM.toByte()
                        val nx = ((aq.hitU * QF_085) shr Q) + (if (a != 0) QF_025 else -QF_025)
                        px(x, y, fur(nx, (aq.hitV * QF_080) shr Q, x, y, ox, oy))
                        armHit = true
                        break
                    }
                }
                if (armHit) continue

                val v = row.bodyField(fx - cx)
                val uy = row.v
                val ux = row.lastUx
                var inBody = v <= bodyInnerLimit
                if (!inBody && v <= bodyOuterLimit) {
                    val tuft = ((hash16(x - ox, y - oy) - 32768) * tuftAmp) shr 16
                    inBody = v <= ONE + tuft
                }
                if (inBody) {
                    val fu2 = faceU2[x]
                    val ff = if (row.fv4 >= QF_175) QF_175 else faceU4[x] + row.fv4
                    val b = bayerQ(x, y)
                    if (ff <= ONE) {
                        mask[rowOff + x] = M_FACE.toByte()
                        val fv = row.fv
                        val fv1 = fv + QF_015
                        var c = C_SKIN
                        if (fv < -QF_055 && b < ((-fv - QF_045) * QF_180) shr Q) {
                            c = C_SKIND
                        } else if (((fu2 * QF_140) shr Q) + ((fv1 * fv1) shr Q) < QF_032 && b < QF_055) {
                            c = C_SKINL
                        } else if (fv > QF_075 && b < QF_040) {
                            c = C_SKIND
                        }
                        px(x, y, c)
                    } else {
                        mask[rowOff + x] = M_BODY.toByte()
                        if (ff < QF_175 && (ff < QF_130 || b < ((QF_175 - ff) * QF_140) shr Q)) {
                            px(x, y, if (ff < QF_130) C_OUT2 else C_BD)
                        } else {
                            px(x, y, fur((ux * QF_095) shr Q, (uy * QF_095) shr Q, x, y, ox, oy))
                        }
                    }
                    continue
                }

                for (f in 0..1) {
                    val fq = footQ[f]
                    if (footRow[f] && fq.contains(fx, fy)) {
                        mask[rowOff + x] = M_FOOT.toByte()
                        px(x, y, if (fq.hitV < -QF_020) C_BM else C_BD)
                        break
                    }
                }
            }
        }

        // Silhouette and part seam outlines
        var bx0 = (j.cx - j.a * 1.12f).toInt() - 1
        var bx1 = (j.cx + j.a * 1.12f).toInt() + 1
        var by0 = (j.cy - j.b * 1.04f).toInt() - 1
        var by1 = (j.cy + j.b * 1.04f).toInt() + 1
        for (i in 0..1) {
            val a = armQ[i]
            bx0 = min(bx0, (a.x - a.r) / ONE - 1)
            bx1 = max(bx1, (a.x + a.r) / ONE + 1)
            by0 = min(by0, (a.y - a.r) / ONE - 1)
            by1 = max(by1, (a.y + a.r) / ONE + 1)
            val f = footQ[i]
            bx0 = min(bx0, (f.x - f.r) / ONE - 1)
            bx1 = max(bx1, (f.x + f.r) / ONE + 1)
            by0 = min(by0, (f.y - f.r) / ONE - 1)
            by1 = max(by1, (f.y + f.r) / ONE + 1)
        }
        bx0 = max(bx0, x0)
        bx1 = min(bx1, x1)
        by0 = max(by0, y0)
        by1 = min(by1, y1)

        for (y in by0..by1) {
            val rowOff = y * W
            for (x in bx0..bx1) {
                val e = EDGE[mask[rowOff + x].toInt() and 0xff]
                if (e == 0) continue
                val nr = if (x + 1 < W) mask[rowOff + x + 1].toInt() and 0xff else M_NONE
                val nl = if (x > 0) mask[rowOff + x - 1].toInt() and 0xff else M_NONE
                val nd = if (y + 1 < H) mask[rowOff + x + W].toInt() and 0xff else M_NONE
                val nu = if (y > 0) mask[rowOff + x - W].toInt() and 0xff else M_NONE
                if (((e ushr nr) or (e ushr nl) or (e ushr nd) or (e ushr nu)) and 1 != 0) {
                    px(x, y, C_OUT)
                }
            }
        }
    }

    private fun drawEye(ex: Float, ey: Float, openness: Float, style: Int, gazeX: Float, gazeY: Float) {
        val cx = iround(ex + gazeX * 0.8f)
        val cy = iround(ey + gazeY * 0.7f)
        when (style) {
            EYE_HAPPY -> stamp(EYE_HAPPY_BMP, 0, iround(ex) - 2, iround(ey), C_IRIS, C_IRIS)
            EYE_X -> stamp(EYE_X_BMP, 0, iround(ex) - 2, iround(ey) - 1, C_IRIS, C_IRIS)
            else -> if (openness < 0.3f) {
                stamp(EYE_SHUT_BMP, 0, iround(ex) - 2, iround(ey) + 1, C_IRIS, C_IRIS)
            } else {
                val rows = if (style == EYE_WIDE) EYE_BIG_BMP else EYE_BEAD_BMP
                val n = rows.size
                val skip = iround((1f - openness) * (n - 1)).coerceIn(0, n - 1)
                stamp(rows, skip, cx - 2, cy - 2 + skip, C_IRIS, if (skip != 0) C_IRIS else C_SHINE)
            }
        }
    }

    private fun drawBlush(x: Int, y: Int, strength: Float) {
        for (j in 0 until 3) {
            val row = CHEEK_BMP[j]
            for (i in 0 until 4) {
                if (row[i] != '#') continue
                val b = bayer(x + i, y + j)
                if (b < strength) {
                    px(x - 2 + i, y + j, if (j == 1 && b < strength * 0.5f) C_BLUSHD else C_BLUSH)
                }
            }
        }
    }

    private fun drawMouth(x: Int, y: Int, m: Int, open: Float) {
        when (m) {
            MOUTH_SMILE -> stamp(MOUTH_SMILE_BMP, 0, x - 2, y, C_MOUTH, C_MOUTH)
            MOUTH_O -> stamp(MOUTH_O_BMP, 0, x - 2, y - 1, C_MOUTH, C_TONGUE)
            MOUTH_HMM -> stamp(MOUTH_HMM_BMP, 0, x - 1, y, C_MOUTH, C_MOUTH)
            MOUTH_TALK -> {
                val h = 1 + iround(clampf(open, 0f, 0.45f) * 4.0f)
                val w = if (h > 2) 5 else 4
                for (j in 0 until h) {
                    val inset = if ((j == 0 || j == h - 1) && h > 2) 1 else 0
                    for (i in inset until w - inset) {
                        val tongue = h >= 3 && j == h - 2 && i > inset && i < w - inset - 1
                        px(x - w / 2 + i, y + j, if (tongue) C_TONGUE else C_MOUTH)
                    }
                }
            }
            MOUTH_GRIN -> stamp(MOUTH_GRIN_BMP, 0, x - 2, y, C_MOUTH, C_TONGUE)
            MOUTH_FLAT -> stamp(MOUTH_FLAT_BMP, 0, x - 1, y + 1, C_MOUTH, C_MOUTH)
        }
    }

    private fun drawSparkle(x: Int, y: Int, twinkle: Float, front: Boolean) {
        val arm = if (front) C_ACC else C_AURA2
        val core = if (front) C_WHITE else C_SPK
        when {
            twinkle > 0.8f -> {
                px(x, y, core)
                for (k in 1..2) {
                    val c = if (k == 1 && front) C_SPK else arm
                    px(x + k, y, c)
                    px(x - k, y, c)
                    px(x, y + k, c)
                    px(x, y - k, c)
                }
            }
            twinkle > 0.45f -> {
                px(x, y, if (front) C_SPK else arm)
                px(x + 1, y, arm)
                px(x - 1, y, arm)
                px(x, y + 1, arm)
                px(x, y - 1, arm)
            }
            twinkle > 0.15f -> px(x, y, arm)
        }
    }

    private fun drawSparkles(t: Float, cx: Float, cy: Float, front: Boolean, speed: Float, count: Int) {
        for (i in 0 until count) {
            val a = t * speed + i * TAU / count
            val s = sin(a)
            if ((s > 0f) != front) continue
            val rr = 25.0f + 2.0f * sin(i * 1.9f + t * 0.7f)
            val x = iround(cx + cos(a) * rr)
            val y = iround(cy - 3f + s * rr * 0.42f)
            val tw = 0.5f + 0.5f * sin(t * 5.0f + i * 1.7f)
            drawSparkle(x, y, tw, front)
        }
    }

    private fun drawWaves(cx: Float, cy: Float, bodyRx: Float, level: Float, t: Float) {
        val n = (1 + (clampf(level, 0f, 1f) * 3.2f).toInt()).coerceAtMost(3)
        for (k in 0 until n) {
            val r = bodyRx + 5.0f + k * 3.0f
            val span = 2 + k
            val flick = 0.5f + 0.5f * sin(t * 12.0f - k * 1.4f)
            val c = if (k == 0) C_ACC else if (k == 1) C_G1 else C_G2
            var side = -1
            while (side <= 1) {
                for (j in -span..span) {
                    val xo = r - (j * j).toFloat() / (2.0f * r) * 3.0f
                    val x = iround(cx + side * xo)
                    val y = iround(cy - 2f + j)
                    if (k == 0 || bayer(x, y) < 0.35f + flick * 0.65f) {
                        px(x, y, c)
                    }
                }
                side += 2
            }
        }
    }

    private fun drawThoughtDots(x: Float, y: Float, t: Float) {
        val active = (fracf(t * 1.6f) * 3.0f).toInt()
        for (i in 0 until 3) {
            val bx = iround(x + i * 4f)
            val by = iround(y - i * 3f) - (if (i == active) 1 else 0)
            val c = if (i == active) C_G0 else C_ACC
            px(bx, by, c)
            px(bx + 1, by, c)
            px(bx, by + 1, c)
            px(bx + 1, by + 1, if (i == active) C_G1 else C_G2)
        }
    }

    private fun drawSpinner(x: Float, y: Float, t: Float) {
        val head = (fracf(t * 1.25f) * 8.0f).toInt()
        val cx = iround(x)
        val cy = iround(y)
        for (i in 0 until 8) {
            val behind = (head - i + 8) % 8
            val c = when (behind) {
                0 -> C_G0
                1 -> C_G1
                2 -> C_G2
                else -> C_G3
            }
            px(cx + SPINNER_RING[i * 2], cy + SPINNER_RING[i * 2 + 1], c)
        }
    }

    private fun drawKeys(cx: Float, y: Float, t: Float) {
        val x0 = iround(cx) - 7
        val y0 = iround(y)
        for (c in 0 until 15) {
            px(x0 + c, y0, C_G1)
            px(x0 + c, y0 + 1, C_G3)
        }
        val lit = (if (sin(t * 11.0f) > 0f) 4 else 10) + (fracf(t * 0.9f) * 2.0f).toInt()
        px(x0 + lit, y0, C_WHITE)
    }

    private fun drawHearts(cx: Float, top: Float, t: Float, amount: Float) {
        for (i in 0..1) {
            val ph = fracf(t * 0.9f + i * 0.5f)
            if (ph > amount) continue
            val hx = iround(cx + (if (i != 0) 13f else -18f) + sin(ph * TAU + i) * 2f)
            val hy = iround(top - ph * 10f)
            stamp(HEART_BMP, 0, hx, hy, C_HEART, C_WHITE)
        }
    }

    private fun drawAlert(x: Int, y: Int) {
        stamp(BANG_BMP, 0, x - 2, y, C_ACC, C_ACC)
    }

    private class Scheme(val ramp: IntArray, val accent: Int)

    private class AvatarGeom {
        var cx = 0f
        var cy = 0f
        var a = 0f
        var b = 0f
        var fx = 0f
        var fy = 0f
        var fa = 0f
        var fb = 0f
    }

    private class Limb {
        var x = 0f
        var y = 0f
        var angle = 0f

        fun set(nx: Float, ny: Float, na: Float) {
            x = nx
            y = ny
            angle = na
        }

        fun copyFrom(other: Limb) {
            x = other.x
            y = other.y
            angle = other.angle
        }
    }

    private class LimbQ {
        var x = 0
        var y = 0
        var c = 0
        var s = 0
        var invRx = 0
        var invRy = 0
        var r = 0
        var hitU = 0
        var hitV = 0

        fun setup(l: Limb, rx: Float, ry: Float) {
            x = qf(l.x)
            y = qf(l.y)
            c = qf(cos(l.angle))
            s = qf(sin(l.angle))
            invRx = qf(1.0f / rx)
            invRy = qf(1.0f / ry)
            r = qf(max(rx, ry))
        }

        fun contains(px: Int, py: Int): Boolean {
            val dx = px - x
            val dy = py - y
            if (abs(dx) > r || abs(dy) > r) return false
            val u = ((((dx * c) shr Q) + ((dy * s) shr Q)) * invRx) shr Q
            val v = ((((dy * c) shr Q) - ((dx * s) shr Q)) * invRy) shr Q
            hitU = u
            hitV = v
            return u * u + v * v <= ONE * ONE
        }
    }

    private class RowState {
        var v = 0
        var invA = 0
        var lut: IntArray = POW_BASE_LUT
        var body = false
        var vPow = 0
        var fv = 0
        var fv4 = 0
        var lastUx = 0

        fun setup(j: AvatarGeom, y: Float) {
            val vf = (y - j.cy) / j.b
            val a = j.a * (1f + 0.07f * clampf(vf, -1f, 1f))
            v = qf(vf)
            invA = qf(1.0f / a)
            lut = if (vf < 0f) POW_DOME_LUT else POW_BASE_LUT
            val absV = abs(v)
            body = absV <= POW_LUT_MAX_Q
            vPow = if (body) powQ(lut, absV) else 0
            val fvf = clampf((y - j.fy) / j.fb, -8f, 8f)
            fv = qf(fvf)
            val fv2 = fvf * fvf
            fv4 = qf(min(fv2 * fv2, 16f))
        }

        fun bodyField(dx: Int): Int {
            val u = (dx * invA) shr Q
            lastUx = u
            val absU = abs(u)
            if (!body || absU > POW_LUT_MAX_Q) return 2 * ONE
            return powQ(lut, absU) + vPow
        }
    }

    private class RingAngles {
        var n = 0
        val c = FloatArray(RING_N_MAX)
        val s = FloatArray(RING_N_MAX)
    }

    companion object {
        const val SIZE = 64
        private const val W = SIZE
        private const val H = SIZE
        private const val PIXEL_COUNT = W * H
        private const val TAU = 6.2831853f

        private const val C_BG = 0
        private const val C_OUT = 1
        private const val C_OUT2 = 2
        private const val C_BD = 3
        private const val C_BM = 4
        private const val C_BL = 5
        private const val C_BH = 6
        private const val C_RIM = 7
        private const val C_SKIND = 8
        private const val C_SKIN = 9
        private const val C_SKINL = 10
        private const val C_IRIS = 11
        private const val C_SHINE = 12
        private const val C_BROW = 13
        private const val C_BLUSH = 14
        private const val C_BLUSHD = 15
        private const val C_MOUTH = 16
        private const val C_TONGUE = 17
        private const val C_G0 = 18
        private const val C_G1 = 19
        private const val C_G2 = 20
        private const val C_G3 = 21
        private const val C_AURA1 = 22
        private const val C_AURA2 = 23
        private const val C_SPK = 24
        private const val C_ACC = 25
        private const val C_SHADOW = 26
        private const val C_HEART = 27
        private const val C_WHITE = 28
        private const val C_COUNT = 29

        private const val M_NONE = 0
        private const val M_BODY = 1
        private const val M_ARM = 2
        private const val M_FOOT = 3
        private const val M_FACE = 4

        private const val EYE_NORMAL = 0
        private const val EYE_WIDE = 1
        private const val EYE_HAPPY = 2
        private const val EYE_X = 3

        private const val MOUTH_SMILE = 0
        private const val MOUTH_O = 1
        private const val MOUTH_HMM = 2
        private const val MOUTH_TALK = 3
        private const val MOUTH_GRIN = 4
        private const val MOUTH_FLAT = 5

        private const val Q = 12
        private const val ONE = 1 shl Q
        private const val POW_LUT_N = 256
        private val POW_LUT_MAX_Q = qf(1.2f)
        private val POW_SCALE = POW_LUT_N * 65536 / POW_LUT_MAX_Q
        private const val SQRT_LUT_N = 1024
        private const val RING_N_MAX = 68

        private val QF_015 = qf(0.15f)
        private val QF_020 = qf(0.20f)
        private val QF_022 = qf(0.22f)
        private val QF_025 = qf(0.25f)
        private val QF_028 = qf(0.28f)
        private val QF_032 = qf(0.32f)
        private val QF_040 = qf(0.40f)
        private val QF_045 = qf(0.45f)
        private val QF_050 = qf(0.50f)
        private val QF_055 = qf(0.55f)
        private val QF_060 = qf(0.60f)
        private val QF_062 = qf(0.62f)
        private val QF_072 = qf(0.72f)
        private val QF_075 = qf(0.75f)
        private val QF_076 = qf(0.76f)
        private val QF_080 = qf(0.80f)
        private val QF_085 = qf(0.85f)
        private val QF_086 = qf(0.86f)
        private val QF_095 = qf(0.95f)
        private val QF_130 = qf(1.30f)
        private val QF_140 = qf(1.40f)
        private val QF_175 = qf(1.75f)
        private val QF_180 = qf(1.80f)

        private val SCHEMES = arrayOf(
            Scheme(intArrayOf(0xffffff, 0xcfe0ff, 0x8fa8ff, 0x5a5fe0), 0xa9c0ff), // BOOT
            Scheme(intArrayOf(0xf4e8ff, 0xc7a4ff, 0x9a6bff, 0x5b3fd9), 0xa77dff), // IDLE
            Scheme(intArrayOf(0xe8faff, 0x8fdcff, 0x3fa2ff, 0x2a5bd7), 0x5cb8ff), // LISTENING
            Scheme(intArrayOf(0xffe6ff, 0xff9cf0, 0xd35bff, 0x7a2bd9), 0xe07bff), // THINKING
            Scheme(intArrayOf(0xeafff4, 0x9ff5cf, 0x3fd9a0, 0x1f9a7a), 0x6ff0bf), // SPEAKING
            Scheme(intArrayOf(0xffd6d6, 0xff6b6b, 0xc7304a, 0x6b1a3a), 0xff5c5c), // ERROR
            Scheme(intArrayOf(0xd8d4ff, 0x8f86d9, 0x5a4fb0, 0x2e2870), 0x7c72d0), // OFF
        )

        private val WORKING_SCHEME = Scheme(intArrayOf(0xfff4dc, 0xffcf7a, 0xffa23f, 0xc9651f), 0xffb54d)

        private val FIXED = IntArray(C_COUNT).apply {
            this[C_BG] = 0x000000
            this[C_OUT] = 0x3a2b22
            this[C_OUT2] = 0x8c7560
            this[C_BD] = 0xae987e
            this[C_BM] = 0xcfbc9f
            this[C_BL] = 0xe6d7bd
            this[C_BH] = 0xf8eedc
            this[C_SKIND] = 0xe9cba4
            this[C_SKIN] = 0xf6dfbd
            this[C_SKINL] = 0xfdeed6
            this[C_IRIS] = 0x120d0b
            this[C_SHINE] = 0xffffff
            this[C_BROW] = 0x6b5444
            this[C_BLUSH] = 0xf4aaa0
            this[C_BLUSHD] = 0xea8f8e
            this[C_MOUTH] = 0x3a1f1a
            this[C_TONGUE] = 0xe86a7a
            this[C_SHADOW] = 0x16101f
            this[C_HEART] = 0xff4f8b
            this[C_WHITE] = 0xffffff
        }

        private val LIVE_SLOTS = intArrayOf(C_BG, C_G0, C_G1, C_G2, C_G3, C_ACC, C_RIM, C_AURA1, C_AURA2, C_SPK)

        private val BAYER4 = arrayOf(
            intArrayOf(0, 8, 2, 10),
            intArrayOf(12, 4, 14, 6),
            intArrayOf(3, 11, 1, 9),
            intArrayOf(15, 7, 13, 5),
        )

        private val BAYER_F = arrayOf(
            floatArrayOf(0.03125f, 0.53125f, 0.15625f, 0.65625f),
            floatArrayOf(0.78125f, 0.28125f, 0.90625f, 0.40625f),
            floatArrayOf(0.21875f, 0.71875f, 0.09375f, 0.59375f),
            floatArrayOf(0.96875f, 0.46875f, 0.84375f, 0.34375f),
        )

        private val POW_DOME_LUT = IntArray(POW_LUT_N + 1) { i ->
            val u = i.toFloat() * POW_LUT_MAX_Q / POW_LUT_N / ONE
            (u.pow(2.7f) * ONE).toInt()
        }

        private val POW_BASE_LUT = IntArray(POW_LUT_N + 1) { i ->
            val u = i.toFloat() * POW_LUT_MAX_Q / POW_LUT_N / ONE
            (u.pow(3.6f) * ONE).toInt()
        }

        private val SQRT_LUT = IntArray(SQRT_LUT_N + 1) { i ->
            (sqrt(i.toFloat() / SQRT_LUT_N) * ONE).toInt()
        }

        private val EDGE = intArrayOf(
            0,                                              // M_NONE
            (1 shl M_NONE) or (1 shl M_FOOT),               // M_BODY
            (1 shl M_NONE) or (1 shl M_BODY) or (1 shl M_FACE), // M_ARM
            1 shl M_NONE,                                   // M_FOOT
            0,                                              // M_FACE
        )

        private val EYE_HAPPY_BMP = arrayOf(".##.", "#..#")
        private val EYE_X_BMP = arrayOf("#..#", ".##.", ".##.", "#..#")
        private val EYE_SHUT_BMP = arrayOf("#..#", ".##.")
        private val EYE_BEAD_BMP = arrayOf(".##.", "#o##", "####", ".##.")
        private val EYE_BIG_BMP = arrayOf(".##.", "#o##", "#o##", "####", ".##.")

        private val CHEEK_BMP = arrayOf(".##.", "####", ".##.")
        private val MOUTH_SMILE_BMP = arrayOf("#..#", ".##.")
        private val MOUTH_O_BMP = arrayOf(".##.", "#oo#", ".##.")
        private val MOUTH_HMM_BMP = arrayOf("..#", "##.")
        private val MOUTH_GRIN_BMP = arrayOf("#####", ".#o#.", "..#..")
        private val MOUTH_FLAT_BMP = arrayOf("##")

        private val SPINNER_RING = intArrayOf(0, -3, 2, -2, 3, 0, 2, 2, 0, 3, -2, 2, -3, 0, -2, -2)
        private val HEART_BMP = arrayOf(".#.#.", "#o###", "#####", ".###.", "..#..")
        private val BANG_BMP = arrayOf(".##.", ".##.", ".##.", ".##.", "....", ".##.")

        fun accent(mode: MuseMode, working: Boolean): Int =
            if (working && mode == MuseMode.THINKING) WORKING_SCHEME.accent else SCHEMES[mode.ordinal].accent

        private fun qf(v: Float): Int = (v * ONE).toInt()

        private fun powQ(lut: IntArray, a: Int): Int =
            lut[((a * POW_SCALE) ushr 16).coerceIn(0, POW_LUT_N)]

        private fun sqrtQ(x: Int): Int =
            SQRT_LUT[(x ushr 2).coerceIn(0, SQRT_LUT_N)]

        private fun bayerQ(x: Int, y: Int): Int =
            BAYER4[y and 3][x and 3] * (ONE / 16) + ONE / 32

        private fun bayer(x: Int, y: Int): Float = BAYER_F[y and 3][x and 3]

        private fun iround(v: Float): Int = floor(v + 0.5f).toInt()

        private fun clampf(v: Float, lo: Float, hi: Float): Float =
            if (v < lo) lo else if (v > hi) hi else v

        private fun fracf(v: Float): Float = v - floor(v)

        private fun hash16(x: Int, y: Int): Int {
            var h = x * 374761393 + y * 668265263
            h = (h xor (h ushr 13)) * 1274126177
            return (h xor (h ushr 16)) and 0xffff
        }

        private fun to565(rf: Float, gf: Float, bf: Float): Int {
            val r = (rf + 0.5f).toInt().coerceIn(0, 255)
            val g = (gf + 0.5f).toInt().coerceIn(0, 255)
            val b = (bf + 0.5f).toInt().coerceIn(0, 255)
            return ((r ushr 3) shl 11) or ((g ushr 2) shl 5) or (b ushr 3)
        }

        private fun rgb565ToArgb(c: Int): Int {
            val r = ((c ushr 11) and 0x1f) * 255 / 31
            val g = ((c ushr 5) and 0x3f) * 255 / 63
            val b = (c and 0x1f) * 255 / 31
            return (0xff shl 24) or (r shl 16) or (g shl 8) or b
        }
    }
}
