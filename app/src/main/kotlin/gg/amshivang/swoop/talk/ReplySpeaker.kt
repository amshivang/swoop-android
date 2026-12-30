// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.talk

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import gg.amshivang.swoop.core.cue.FinishNotice
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Speaks Muse's replies with the phone's text-to-speech (Muse answers gadgets in text). */
class ReplySpeaker(private val context: Context) {
    private val ready = CompletableDeferred<Boolean>()
    private val pending = AtomicInteger(0)
    private val speakLock = Any()
    @Volatile private var dead = false
    private val _speaking = MutableStateFlow(false)
    val speaking: StateFlow<Boolean> = _speaking.asStateFlow()
    private val audio = context.getSystemService(AudioManager::class.java)
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).build())
        .build()

    private val tts: TextToSpeech = TextToSpeech(context) { status -> ready.complete(status == TextToSpeech.SUCCESS) }.apply {
        setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) = finished()
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) = finished()
            override fun onStop(utteranceId: String?, interrupted: Boolean) = finished()
        })
    }

    suspend fun speak(reply: String) {
        val text = FinishNotice.speakable(reply).trim()
        if (text.isEmpty() || dead || !ready.await() || dead) return
        synchronized(speakLock) {
            if (dead) return
            if (pending.getAndIncrement() == 0) {
                _speaking.value = true
                audio.requestAudioFocus(focus)
            }
            tts.language = Locale.ENGLISH
            tts.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).build())
            val queued = runCatching {
                tts.speak(text, TextToSpeech.QUEUE_ADD, null, "reply-${System.nanoTime()}")
            }.getOrDefault(TextToSpeech.ERROR)
            if (queued != TextToSpeech.SUCCESS) {
                finished()
            }
        }
    }

    fun stop() {
        synchronized(speakLock) {
            runCatching { tts.stop() }
            pending.set(0)
            idle()
        }
    }

    fun shutdown() {
        synchronized(speakLock) {
            dead = true
            ready.complete(false)
            runCatching { tts.stop() }
            pending.set(0)
            idle()
            runCatching { tts.shutdown() }
        }
    }

    private fun finished() {
        synchronized(speakLock) {
            if (pending.decrementAndGet() <= 0) {
                pending.set(0)
                idle()
            }
        }
    }

    private fun idle() {
        _speaking.value = false
        audio.abandonAudioFocusRequest(focus)
    }
}
