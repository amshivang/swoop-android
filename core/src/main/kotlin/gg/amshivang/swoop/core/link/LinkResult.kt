// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.core.link

import gg.amshivang.swoop.core.muse.MuseControlFraming
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

/** `link.result` bodies, and the rule that keeps them inside Muse's 256 KiB control budget. */
object LinkResult {
    fun ok(payload: JsonObject): JsonObject = buildJsonObject {
        put("ok", JsonPrimitive(true))
        put("payload", payload)
    }

    fun error(message: String, payload: JsonObject? = null): JsonObject = buildJsonObject {
        put("ok", JsonPrimitive(false))
        put("error", JsonPrimitive(message))
        payload?.let { put("payload", it) }
    }

    /**
     * The message to send for [result]: as it is when it fits; without the inline image (`image_omitted`) when the
     * image is what made it too big; else an error, so Muse is never left waiting for a result that cannot be sent.
     */
    fun fitted(invokeId: String, result: JsonObject): JsonObject {
        val whole = addressed(invokeId, result)
        if (fits(MuseControlFraming.encode(whole))) return whole
        val trimmed = withoutInlineImage(invokeId, result)
        if (trimmed != null && fits(MuseControlFraming.encode(trimmed))) return trimmed
        return addressed(invokeId, error("result exceeded the 256 KiB control budget"))
    }

    /**
     * Same budget rule as [fitted], returning the u32-LE framed UTF-8 bytes directly so callers sort and
     * serialise the winning JSON once.
     */
    fun fittedFrame(invokeId: String, result: JsonObject): ByteArray {
        val whole = MuseControlFraming.encode(addressed(invokeId, result))
        if (fits(whole)) return whole
        val trimmed = withoutInlineImage(invokeId, result)?.let(MuseControlFraming::encode)
        if (trimmed != null && fits(trimmed)) return trimmed
        return MuseControlFraming.encode(addressed(invokeId, error("result exceeded the 256 KiB control budget")))
    }

    private fun withoutInlineImage(invokeId: String, result: JsonObject): JsonObject? {
        val payload = result["payload"] as? JsonObject ?: return null
        if ("data_base64" !in payload) return null
        val slim = JsonObject(payload - "data_base64" + ("image_omitted" to JsonPrimitive("exceeded_256kb_budget")))
        return addressed(invokeId, JsonObject(result + ("payload" to slim)))
    }

    private fun addressed(invokeId: String, result: JsonObject) =
        JsonObject(result + mapOf("method" to JsonPrimitive("link.result"), "id" to JsonPrimitive(invokeId)))

    private fun fits(framed: ByteArray) = framed.size <= MuseControlFraming.MAX_CONTROL_MESSAGE_BYTES
}
