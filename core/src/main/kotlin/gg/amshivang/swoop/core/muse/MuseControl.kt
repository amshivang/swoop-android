// Portions translated from the Muse Gadget SDK (linux/src/musegadget/link_client.py, commit 6a1630e),
// Copyright (c) Meta Platforms, Inc. and affiliates. Licensed under the Apache License, Version 2.0.
// Modified for Swoop for Android. See NOTICE and THIRD_PARTY_NOTICES.md.
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.core.muse

import kotlinx.serialization.json.JsonObject

/** Little-endian u32 length-prefixed JSON messages on `/api/gadget/control`. */
object MuseControlFraming {
    const val MAX_CONTROL_MESSAGE_BYTES = 256 * 1024
    const val MAX_INBOUND_MESSAGE_BYTES = 4 * 1024 * 1024

    fun encode(message: JsonObject): ByteArray = encodeRaw(MuseJson.sorted(message).encodeToByteArray())

    fun encodeRaw(json: ByteArray): ByteArray {
        val n = json.size
        return byteArrayOf(n.toByte(), (n ushr 8).toByte(), (n ushr 16).toByte(), (n ushr 24).toByte()) + json
    }
}

/** Resizable byte queue that avoids full-buffer copies on every incoming frame or line. */
internal class ByteBufferQueue(private val shrinkThreshold: Int = 64 * 1024) {
    private var buf = ByteArray(0)
    private var head = 0
    private var tail = 0

    val size: Int get() = tail - head

    fun append(bytes: ByteArray) {
        if (bytes.isEmpty()) return
        val avail = tail - head
        val needed = avail + bytes.size
        if (needed <= buf.size && (tail + bytes.size <= buf.size || head >= buf.size / 2)) {
            if (tail + bytes.size > buf.size) {
                if (avail > 0) System.arraycopy(buf, head, buf, 0, avail)
                head = 0
                tail = avail
            }
        } else {
            val next = ByteArray(maxOf(needed, buf.size * 2, 256))
            if (avail > 0) System.arraycopy(buf, head, next, 0, avail)
            buf = next
            head = 0
            tail = avail
        }
        System.arraycopy(bytes, 0, buf, tail, bytes.size)
        tail += bytes.size
    }

    fun consume(count: Int) {
        require(count in 0..size)
        head += count
        if (head == tail) clear()
    }

    fun clear() {
        head = 0
        tail = 0
        if (buf.size > shrinkThreshold) buf = ByteArray(0)
    }

    fun string(offset: Int, length: Int): String = buf.decodeToString(head + offset, head + offset + length)

    fun indexOf(byte: Byte, startOffset: Int = 0): Int {
        for (i in (head + startOffset) until tail) {
            if (buf[i] == byte) return i - head
        }
        return -1
    }

    fun u32LeAt(offset: Int): Long {
        val i = head + offset
        return (buf[i].toLong() and 0xFF) or
            ((buf[i + 1].toLong() and 0xFF) shl 8) or
            ((buf[i + 2].toLong() and 0xFF) shl 16) or
            ((buf[i + 3].toLong() and 0xFF) shl 24)
    }
}

/** Splits the control stream back into JSON objects; a message that is not a JSON object is skipped. */
class MuseControlDecoder {
    private val buffer = ByteBufferQueue()

    fun feed(data: ByteArray): List<JsonObject> {
        buffer.append(data)
        val out = mutableListOf<JsonObject>()
        while (buffer.size >= 4) {
            val length = buffer.u32LeAt(0)
            if (length > MuseControlFraming.MAX_INBOUND_MESSAGE_BYTES) {
                throw MuseNoiseException.PayloadTooLarge(length.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
            }
            val len = length.toInt()
            if (buffer.size < 4 + len) break
            if (len > 0) MuseJson.parseObject(buffer.string(4, len))?.let(out::add)
            buffer.consume(4 + len)
        }
        return out
    }
}
