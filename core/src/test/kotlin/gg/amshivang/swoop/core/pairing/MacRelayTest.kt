// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.core.pairing

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import kotlin.test.*
import kotlinx.coroutines.runBlocking
import gg.amshivang.swoop.core.muse.MuseBleChunkAssembler
import gg.amshivang.swoop.core.muse.MuseJson
import gg.amshivang.swoop.core.muse.string

class MacRelayTest {
    private fun run(input: ByteArray, output: ByteArrayOutputStream) = runBlocking {
        val fake = "mgst_fake_token"
        val responder = PairingResponder(PairingResponder.newSession(fake, "1.0"), fake)
        MacRelay(responder).serve(input.inputStream(), output, {}, { error("no provisioning") })
    }

    @Test fun discoveryRespectsCentralPacketSize() {
        val input = ByteArrayOutputStream()
        DataOutputStream(input).apply {
            writeShort(0)
            val info = """{"action":"get_device_info"}""".encodeToByteArray()
            writeShort(info.size)
            writeShort(20)
            write(info)
        }
        val output = ByteArrayOutputStream()
        assertFailsWith<java.io.EOFException> { run(input.toByteArray(), output) }
        val stream = DataInputStream(output.toByteArray().inputStream())
        assertEquals(0x4d443031, stream.readInt())
        val chunks = MuseBleChunkAssembler()
        var message: ByteArray? = null
        while (stream.available() > 0) {
            val size = stream.readUnsignedShort()
            assertTrue(size in 1..20)
            message = chunks.feed(ByteArray(size).also { stream.readFully(it) })
        }
        assertEquals("device_info", MuseJson.parseObject(message!!)!!.string("type"))
        assertFalse(message.decodeToString().contains("mgst_"))
    }

    @Test fun rejectsOversizedFramesAndInvalidPacketLimits() {
        for (input in listOf(byteArrayOf(32, 1), byteArrayOf(0, 1, 0, 1, 42))) {
            assertFailsWith<IllegalArgumentException> { run(input, ByteArrayOutputStream()) }
        }
    }
}
