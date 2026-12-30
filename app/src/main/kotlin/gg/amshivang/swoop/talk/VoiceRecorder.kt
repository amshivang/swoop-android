// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.talk

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import gg.amshivang.swoop.core.muse.MuseVoiceNote
import gg.amshivang.swoop.core.muse.VoiceEndDetector
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/** One spoken note: 16 kHz mono PCM until the speaker goes quiet, the length limit, or [finishNow]. */
class VoiceRecorder(private val context: Context) {
    class Note(val pcm: ShortArray, val heardSpeech: Boolean)

    private val finish = AtomicBoolean(false)

    fun reset() {
        finish.set(false)
    }

    fun finishNow() {
        finish.set(true)
    }

    fun permitted() = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** Null when the microphone could not be opened (no permission, or another app holds it). */
    @SuppressLint("MissingPermission")
    suspend fun record(onLevel: (Float) -> Unit = {}): Note? = withContext(Dispatchers.IO) {
        if (!permitted()) return@withContext null
        val rate = MuseVoiceNote.RATE
        val block = rate / 10
        val minBuffer = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val recorder = runCatching {
            AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, rate, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuffer, block * 2 * 4))
        }.getOrNull() ?: return@withContext null
        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            return@withContext null
        }
        val detector = VoiceEndDetector(rate)
        val kept = ArrayList<ShortArray>()
        var skip = rate * SKIP_MS / 1000
        var readError = false
        try {
            val started = runCatching { recorder.startRecording() }.isSuccess
            if (!started || recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                return@withContext null
            }
            val buffer = ShortArray(block)
            while (currentCoroutineContext().isActive && !finish.get()) {
                val n = recorder.read(buffer, 0, block)
                if (n < 0) {
                    readError = true
                    break
                }
                if (n == 0) break
                var chunk = buffer.copyOf(n)
                if (skip > 0) {
                    val drop = minOf(skip, n)
                    skip -= drop
                    chunk = chunk.copyOfRange(drop, n)
                    if (chunk.isEmpty()) continue
                }
                kept += chunk
                onLevel(rmsLevel(chunk))
                if (detector.feed(chunk)) break
            }
        } finally {
            onLevel(0f)
            runCatching { recorder.stop() }
            recorder.release()
        }
        if (readError && kept.isEmpty()) return@withContext null
        val pcm = ShortArray(kept.sumOf { it.size })
        var at = 0
        kept.forEach { it.copyInto(pcm, at); at += it.size }
        Note(pcm, detector.heardSpeech || (finish.get() && pcm.isNotEmpty()))
    }

    private fun rmsLevel(samples: ShortArray): Float {
        if (samples.isEmpty()) return 0f
        var sum = 0.0
        for (sample in samples) {
            val normalized = sample / 32768.0
            sum += normalized * normalized
        }
        return (sqrt(sum / samples.size) * 5.0).toFloat().coerceIn(0f, 1f)
    }

    private companion object {
        /** Drops the start tone from the note (the iPhone drops 0.4 s; Android's tone is shorter). */
        const val SKIP_MS = 300
    }
}
