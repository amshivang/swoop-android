// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.talk

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import gg.amshivang.swoop.R
import gg.amshivang.swoop.core.cue.TalkPhase
import gg.amshivang.swoop.core.cue.TalkPress
import gg.amshivang.swoop.core.link.GadgetSession
import gg.amshivang.swoop.core.link.VoiceTurn
import gg.amshivang.swoop.cue.Tones
import gg.amshivang.swoop.swoop
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * A spoken turn with Muse, started by any talk trigger: listen, send the note over the gadget's own session, speak
 * the replies (DESIGN.md 8.3). A press while Muse answers starts a new turn; Muse's work on the phone goes on.
 */
class TalkController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val session: () -> GadgetSession?,
    private val nodeId: () -> String?,
    private val onReply: (String) -> Unit,
) {
    private val app = context.swoop
    private val status = app.status
    private val recorder = VoiceRecorder(context)
    private val speaker = ReplySpeaker(context)
    private val audio = context.getSystemService(AudioManager::class.java)
    private val turns = AtomicInteger(0)
    private val turnLock = Any()
    private var turn: Job? = null

    fun press() {
        when (TalkPress.action(status.talk.value)) {
            TalkPress.Action.SEND_NOW -> recorder.finishNow()
            TalkPress.Action.START_LISTENING, TalkPress.Action.NEW_TURN -> startTurn()
        }
    }

    fun shutdown() {
        turns.incrementAndGet()
        synchronized(turnLock) {
            turn?.cancel()
            turn = null
        }
        recorder.finishNow()
        speaker.shutdown()
        status.audioLevel.value = 0f
        status.talk.value = TalkPhase.IDLE
    }

    private fun startTurn() {
        val id = turns.incrementAndGet()
        synchronized(turnLock) {
            val previous = turn
            speaker.stop()
            recorder.finishNow()
            turn = scope.launch {
                try {
                    previous?.cancelAndJoin()
                    if (turns.get() != id) return@launch
                    runTurn(id)
                } finally {
                    if (turns.get() == id) {
                        status.audioLevel.value = 0f
                        status.talk.value = TalkPhase.IDLE
                    }
                }
            }
        }
    }

    private suspend fun runTurn(id: Int) {
        status.talk.value = TalkPhase.PREPARING
        if (!recorder.permitted()) return tell(R.string.talk_no_mic)
        val live = withTimeoutOrNull(CONNECT_WAIT_MS) {
            while (session()?.isRegistered != true) delay(POLL_MS)
            session()
        }
        val node = nodeId()
        if (live == null || node == null) return tell(R.string.talk_not_connected)
        val chat = app.prefs.voiceChat() ?: return tell(R.string.talk_failed)
        val listenFocus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).build())
            .build()
        val note = try {
            audio.requestAudioFocus(listenFocus)
            Tones.listen()
            recorder.reset()
            status.talk.value = TalkPhase.LISTENING
            recorder.record { level ->
                if (turns.get() == id) status.audioLevel.value = level
            }
        } finally {
            if (turns.get() == id) status.audioLevel.value = 0f
            audio.abandonAudioFocusRequest(listenFocus)
        } ?: return tell(R.string.talk_no_mic)
        if (!note.heardSpeech) return tell(R.string.talk_nothing_heard)
        status.talk.value = TalkPhase.SENDING
        status.heard.value = ""
        val speakLock = Any()
        val speakJobs = mutableListOf<Job>()
        val outcome = coroutineScope {
            VoiceTurn(
                session = live,
                onHeard = { heard ->
                    if (turns.get() == id) {
                        status.heard.value = heard
                        if (status.talk.value == TalkPhase.SENDING) status.talk.value = TalkPhase.THINKING
                    }
                },
                onReply = { text ->
                    if (turns.get() == id) {
                        status.reply.value = text
                        status.talk.value = TalkPhase.ANSWERING
                    }
                    onReply(text)
                    if (app.prefs.speakReplies.value) {
                        val job = launch {
                            runCatching { speaker.speak(text) }
                        }
                        synchronized(speakLock) { speakJobs += job }
                    }
                },
            ).run(chat, node, note.pcm)
        }
        val jobs = synchronized(speakLock) { speakJobs.toList() }
        jobs.forEach { it.join() }
        if (outcome is VoiceTurn.Outcome.Failed) tell(R.string.talk_failed)
        if (speaker.speaking.value) {
            withTimeoutOrNull(MAX_SPEAK_WAIT_MS) { speaker.speaking.first { !it } } ?: speaker.stop()
        }
    }

    private fun tell(message: Int) {
        Handler(Looper.getMainLooper()).post { Toast.makeText(context, message, Toast.LENGTH_SHORT).show() }
    }

    private companion object {
        /** A press right after Start may come before the link is up. */
        const val CONNECT_WAIT_MS = 10_000L
        const val POLL_MS = 200L
        /** Safety bound so a wedged TTS engine never locks the turn phase in ANSWERING. */
        const val MAX_SPEAK_WAIT_MS = 60_000L
    }
}
