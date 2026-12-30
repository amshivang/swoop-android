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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Speaks Muse's replies with the phone's text-to-speech (Muse answers gadgets in text). */
class ReplySpeaker(private val context: Context) {
    private var ready: CompletableDeferred<Boolean>? = null
    private var tts: TextToSpeech? = null
    private var hasFocus = false
    private val activeUtterances = HashSet<String>()
    private val speakLock = Any()
    @Volatile private var dead = false
    private val _speaking = MutableStateFlow(false)
    val speaking: StateFlow<Boolean> = _speaking.asStateFlow()
    private val audio = context.getSystemService(AudioManager::class.java)
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).build())
        .build()

    private val progressListener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) = Unit
        override fun onDone(utteranceId: String?) = finished(utteranceId)
        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) = finished(utteranceId)
        override fun onError(utteranceId: String?, errorCode: Int) = finished(utteranceId)
        override fun onStop(utteranceId: String?, interrupted: Boolean) = finished(utteranceId)
    }

    init {
        synchronized(speakLock) { ensureEngineLocked() }
    }

    suspend fun speak(reply: String) {
        val text = FinishNotice.speakable(reply).trim()
        if (text.isEmpty() || dead) return
        val (engine, engineReady) = synchronized(speakLock) { ensureEngineLocked() } ?: return
        if (!engineReady.await() || dead) return
        synchronized(speakLock) {
            if (dead || tts !== engine) return
            val id = "reply-${System.nanoTime()}"
            val wasIdle = activeUtterances.isEmpty()
            activeUtterances.add(id)
            if (wasIdle) {
                _speaking.value = true
                hasFocus = audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            }
            engine.language = Locale.ENGLISH
            engine.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).build())
            val queued = runCatching {
                engine.speak(text, TextToSpeech.QUEUE_ADD, null, id)
            }.getOrDefault(TextToSpeech.ERROR)
            if (queued != TextToSpeech.SUCCESS) {
                finishedLocked(id)
            }
        }
    }

    fun stop() {
        synchronized(speakLock) {
            tts?.let { runCatching { it.stop() } }
            activeUtterances.clear()
            idle()
        }
    }

    fun shutdown() {
        synchronized(speakLock) {
            dead = true
            ready?.complete(false)
            ready = null
            val engine = tts
            tts = null
            engine?.let { runCatching { it.stop() } }
            activeUtterances.clear()
            idle()
            engine?.let { runCatching { it.shutdown() } }
        }
    }

    private fun ensureEngineLocked(): Pair<TextToSpeech, CompletableDeferred<Boolean>>? {
        if (dead) return null
        val currentTts = tts
        val currentReady = ready
        if (currentTts != null && currentReady != null) return currentTts to currentReady
        val deferred = CompletableDeferred<Boolean>()
        ready = deferred
        val engine = TextToSpeech(context) { status ->
            val ok = status == TextToSpeech.SUCCESS
            if (!ok) {
                synchronized(speakLock) {
                    if (ready === deferred) {
                        tts?.let { runCatching { it.shutdown() } }
                        tts = null
                        ready = null
                    }
                }
            }
            deferred.complete(ok)
        }
        engine.setOnUtteranceProgressListener(progressListener)
        if (dead || ready !== deferred) {
            runCatching { engine.shutdown() }
            return null
        }
        tts = engine
        return engine to deferred
    }

    private fun finished(utteranceId: String?) {
        if (utteranceId == null) return
        synchronized(speakLock) {
            finishedLocked(utteranceId)
        }
    }

    private fun finishedLocked(utteranceId: String) {
        if (activeUtterances.remove(utteranceId) && activeUtterances.isEmpty()) {
            idle()
        }
    }

    private fun idle() {
        _speaking.value = false
        if (hasFocus) {
            audio.abandonAudioFocusRequest(focus)
            hasFocus = false
        }
    }
}
