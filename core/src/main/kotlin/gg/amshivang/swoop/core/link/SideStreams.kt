// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.core.link

import gg.amshivang.swoop.core.muse.MuseServiceFrame
import gg.amshivang.swoop.core.muse.MuseServiceFrame.Payload
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred

/**
 * The session's streams other than the control stream: requests waiting for one whole reply (uploads, the voice
 * note) and streams read as they arrive (the reply subscription). Frames for unknown streams are dropped.
 */
internal class SideStreams {
    class PendingReply {
        var status = 0
        val body = ByteArrayOutputStream()
        val reply = CompletableDeferred<HttpReply?>()

        fun finish() {
            reply.complete(HttpReply(status, body.toByteArray()))
        }
    }

    private val handlers = ConcurrentHashMap<Long, (MuseServiceFrame) -> Unit>()
    private val pending = ConcurrentHashMap<Long, PendingReply>()

    fun expectReply(streamId: Long): PendingReply = PendingReply().also { pending[streamId] = it }

    fun listen(streamId: Long, onFrame: (MuseServiceFrame) -> Unit) {
        handlers[streamId] = onFrame
    }

    fun forget(streamId: Long) {
        handlers.remove(streamId)
        pending.remove(streamId)
    }

    fun deliver(frame: MuseServiceFrame) {
        val sid = frame.streamId
        handlers[sid]?.let { it(frame); return }
        val waiting = pending[sid] ?: return
        when (val p = frame.payload) {
            is Payload.Response -> synchronized(waiting) {
                if (waiting.reply.isCompleted) return
                waiting.status = p.response.status
                if (!append(sid, waiting, p.response.body)) return
                if (p.response.endBody) waiting.finish()
            }
            is Payload.Body -> synchronized(waiting) {
                if (waiting.reply.isCompleted) return
                if (!append(sid, waiting, p.chunk.data)) return
                if (p.chunk.endBody) waiting.finish()
            }
            is Payload.Reset -> {
                pending.remove(sid, waiting)
                waiting.reply.complete(null)
            }
            is Payload.Request, null -> Unit
        }
    }

    private fun append(sid: Long, waiting: PendingReply, chunk: ByteArray): Boolean {
        if (chunk.size > MAX_BODY_BYTES - waiting.body.size()) {
            pending.remove(sid, waiting)
            waiting.reply.complete(null)
            return false
        }
        waiting.body.write(chunk)
        return true
    }

    /** The session ended: every waiting request gets null. */
    fun closeAll() {
        pending.values.forEach { it.reply.complete(null) }
        pending.clear()
        handlers.clear()
    }

    companion object {
        const val MAX_BODY_BYTES = 1_048_576
    }
}
