// Portions translated from the Muse Gadget SDK (esp32/components/muse/muse_speaking.h, commit 6a1630e),
// Copyright (c) Meta Platforms, Inc. and affiliates. Licensed under the Apache License, Version 2.0.
// Modified for Swoop for Android. See NOTICE and THIRD_PARTY_NOTICES.md.
// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Shivang Shukla (amshivang)

package gg.amshivang.swoop.avatar

import kotlin.math.floor

/**
 * Normalized, interruptible speaking choreography. Fixed storage, no clock or
 * allocation dependencies; the renderer supplies time and audio level.
 */
internal class MuseSpeakingState {
    var active = false
        private set
    var heardVoice = false
        private set
    private var action = ACTION_REST
    private var next = 0
    private var side = 0
    private var leader = 0
    private var opener = 0
    private var seed = 0
    private var time = 0f
    private var duration = 0f
    private var modeT = 0f
    var quiet = 0f
        private set
    var energy = 0f
        private set

    val lift = FloatArray(2)
    val extend = FloatArray(2)
    val inward = FloatArray(2)
    val wrist = FloatArray(2)

    var mouth = 0f
        private set
    var brow = 0f
        private set
    var eyeWide = 0f
        private set
    var gaze = 0f
        private set
    var nod = 0f
        private set

    private fun nextRandom(): Float {
        seed = seed * 1664525 + 1013904223
        return (seed ushr 16).toFloat() / 65535.0f
    }

    fun update(speaking: Boolean, rawDt: Float, modeTime: Float, rawLevel: Float) {
        val dt = clamp(rawDt, 0f, 0.2f)
        val level = clamp(rawLevel, 0f, 1f)
        if (speaking && (!active || modeTime < modeT)) {
            active = true
            heardVoice = false
            quiet = 0f
            action = ACTION_REST
            // Rotate openers so short replies do not repeat only the first gesture.
            next = ACTION_RAISE_RIGHT + ((opener++).toUInt() % 4u).toInt()
            time = 0f
            duration = 0.12f
            leader = if (nextRandom() > 0.5f) 1 else 0
            modeT = modeTime
        }

        val advance = if (speaking) clamp(modeTime - modeT, 0f, 0.2f) else dt
        modeT = modeTime
        energy += ((if (speaking) level else 0f) - energy) * clamp(dt * 18f, 0f, 1f)
        if (level > 0.06f && speaking) {
            heardVoice = true
            quiet = 0f
        } else {
            quiet += advance
        }

        val pause = speaking && heardVoice && quiet > 0.28f
        if (!speaking || pause) {
            action = ACTION_REST
            time = 0f
            duration = 0.18f
            if (!speaking) active = false
        } else {
            time += advance
            if (time >= duration) {
                time = 0f
                if (action == ACTION_REST) {
                    action = next
                    side = when (action) {
                        ACTION_RAISE_RIGHT -> 1
                        ACTION_RAISE_LEFT -> 0
                        else -> leader
                    }
                    duration = when (action) {
                        ACTION_RAISE_RIGHT, ACTION_RAISE_LEFT -> 1.15f
                        ACTION_STEPS -> 1.90f
                        else -> 1.65f
                    }
                    next = if (action == ACTION_OPEN) ACTION_RAISE_RIGHT else action + 1
                    if (action == ACTION_OPEN) leader = leader xor 1
                } else {
                    action = ACTION_REST
                    duration = 0.42f + 0.30f * nextRandom()
                }
            }
        }

        updateTargets(speaking && !pause, dt, modeTime)
    }

    private fun updateTargets(delivering: Boolean, dt: Float, modeTime: Float) {
        var lift0 = 0f
        var lift1 = 0f
        var ext0 = 0f
        var ext1 = 0f
        var inw0 = 0f
        var inw1 = 0f
        var wri0 = 0f
        var wri1 = 0f
        var targetBrow = 0f
        var targetEyeWide = 0f
        var targetGaze = 0f
        var targetNod = 0f

        if (delivering && action != ACTION_REST) {
            val amplitude = 0.88f + 0.12f * energy
            when (action) {
                ACTION_RAISE_RIGHT, ACTION_RAISE_LEFT -> {
                    val p = pulse(time, 1.10f, 0.28f, 0.34f) * amplitude
                    if (side == 0) {
                        lift0 = p
                        ext0 = p * 0.14f
                        wri0 = p * 0.90f
                    } else {
                        lift1 = p
                        ext1 = p * 0.14f
                        wri1 = -p * 0.90f
                    }
                    targetBrow = 0.75f * p
                    targetGaze = (if (side != 0) 1f else -1f) * 0.65f * p
                    targetNod = -0.12f * p
                }

                ACTION_STEPS -> {
                    val envelope = pulse(time, duration, 0.25f, 0.30f)
                    var beat = 0f
                    var progress = 0f
                    for (i in 0 until 3) {
                        val t = time - 0.24f - i * 0.43f
                        beat += pulse(t, 0.34f, 0.10f, 0.17f)
                        progress += ease(t / 0.12f) / 3f
                    }
                    val handLift = envelope * (0.20f + 0.28f * progress + 0.18f * beat) * amplitude
                    val handInward = envelope * (0.96f - 0.27f * beat)
                    val handWrist = (if (side != 0) 1f else -1f) * envelope * 0.75f
                    val supLift = 0.12f * envelope
                    val supInward = 0.38f * envelope
                    if (side == 0) {
                        lift0 = handLift
                        inw0 = handInward
                        wri0 = handWrist
                        lift1 = supLift
                        inw1 = supInward
                    } else {
                        lift1 = handLift
                        inw1 = handInward
                        wri1 = handWrist
                        lift0 = supLift
                        inw0 = supInward
                    }
                    targetBrow = 0.30f * envelope + 0.40f * beat
                    targetEyeWide = 0.25f * beat
                    targetGaze = (if (side != 0) 1f else -1f) * 0.25f * envelope
                    targetNod = 0.50f * beat
                }

                else -> {
                    val p = pulse(time, duration, 0.36f, 0.42f) * amplitude
                    lift0 = p * 0.48f
                    lift1 = p * 0.48f
                    ext0 = p
                    ext1 = p
                    wri0 = -p * 0.50f
                    wri1 = p * 0.50f
                    targetBrow = 0.85f * p
                    targetEyeWide = 0.80f * p
                    targetNod = -0.40f * p
                }
            }
        }

        val blend = clamp(dt * 12f, 0f, 1f)
        blendPair(lift, lift0, lift1, blend, clampFloor = true)
        blendPair(extend, ext0, ext1, blend, clampFloor = true)
        blendPair(inward, inw0, inw1, blend, clampFloor = true)
        blendPair(wrist, wri0, wri1, blend, clampFloor = false)

        brow += (targetBrow - brow) * blend
        eyeWide += (targetEyeWide - eyeWide) * blend
        gaze += (targetGaze - gaze) * blend
        nod += (targetNod - nod) * blend

        var targetMouth = if (active) clamp((energy - 0.035f) * 1.5f, 0f, 1f) else 0f
        if (active && !heardVoice) {
            val t = if (modeTime > 0.12f) modeTime - 0.12f else 0f
            val syllable = t * 5.2f
            val index = syllable.toInt()
            val phase = syllable - index
            val phrase = t - floor(t / 2.8f) * 2.8f
            val syllablePulse = pulse(phase, 0.90f, 0.18f, 0.40f)
            targetMouth = if (phrase < 2.38f) syllablePulse * SYLLABLES[index % SYLLABLES.size] else 0f
        }
        mouth += (targetMouth - mouth) * clamp(dt * 22f, 0f, 1f)
        if (mouth < 0.001f) mouth = 0f
    }

    private fun blendPair(arr: FloatArray, t0: Float, t1: Float, blend: Float, clampFloor: Boolean) {
        arr[0] += (t0 - arr[0]) * blend
        arr[1] += (t1 - arr[1]) * blend
        for (i in 0..1) {
            if (clampFloor) {
                if (arr[i] < 0.001f) arr[i] = 0f
            } else if (arr[i] > -0.001f && arr[i] < 0.001f) {
                arr[i] = 0f
            }
        }
    }

    companion object {
        private const val ACTION_REST = 0
        private const val ACTION_RAISE_RIGHT = 1
        private const val ACTION_STEPS = 2
        private const val ACTION_RAISE_LEFT = 3
        private const val ACTION_OPEN = 4

        private val SYLLABLES = floatArrayOf(0.50f, 0.90f, 0.65f, 0.80f, 0.40f, 0.75f, 0.60f)

        fun clamp(x: Float, lo: Float, hi: Float): Float = if (x < lo) lo else if (x > hi) hi else x

        fun ease(rawX: Float): Float {
            val x = clamp(rawX, 0f, 1f)
            return x * x * (3f - 2f * x)
        }

        fun pulse(t: Float, length: Float, rise: Float, fall: Float): Float =
            ease(t / rise) * (1f - ease((t - length + fall) / fall))
    }
}
