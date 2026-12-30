// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop

import android.content.Context
import java.util.UUID
import gg.amshivang.swoop.core.command.OwnerPolicy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AvatarSize(
    val homeDp: Int,
    val overlayIdleDp: Int,
    val overlayActiveDp: Int,
    val overlayPeekDp: Int,
) {
    SMALL(homeDp = 148, overlayIdleDp = 64, overlayActiveDp = 96, overlayPeekDp = 40),
    MEDIUM(homeDp = 196, overlayIdleDp = 84, overlayActiveDp = 124, overlayPeekDp = 48),
    LARGE(homeDp = 240, overlayIdleDp = 108, overlayActiveDp = 148, overlayPeekDp = 56),
}

/** The owner's choices. Nothing secret lives here (pairing tokens are in [gg.amshivang.swoop.link.PairingStore]). */
class AppPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var setupStep: String?
        get() = prefs.getString("setup_step", null)
        set(value) = prefs.edit().putString("setup_step", value).apply()

    // Persist before sending the first note so a process restart cannot split the conversation.
    @Synchronized
    fun voiceChat(): UUID? {
        val saved = prefs.getString(VOICE_SIDE_CHAT, null)
        if (saved != null) return runCatching { UUID.fromString(saved) }.getOrNull()
            ?.takeIf { it.version() == 4 && it.variant() == 2 && it.toString() == saved }
        val id = UUID.randomUUID()
        return id.takeIf { prefs.edit().putString(VOICE_SIDE_CHAT, id.toString()).commit() }
    }

    /** Generates and persists a fresh v4 conversation UUID for the next voice turn. */
    @Synchronized
    fun resetVoiceChat(): UUID? {
        val id = UUID.randomUUID()
        return id.takeIf { prefs.edit().putString(VOICE_SIDE_CHAT, id.toString()).commit() }
    }

    private val resident = MutableStateFlow(prefs.getBoolean("resident", true))
    val showAvatar = resident.asStateFlow()

    fun setAvatar(value: Boolean) {
        prefs.edit().putBoolean("resident", value).apply()
        resident.value = value
    }

    private val _speakReplies = MutableStateFlow(prefs.getBoolean(SPEAK_REPLIES, true))
    val speakReplies: StateFlow<Boolean> = _speakReplies.asStateFlow()

    fun setSpeakReplies(speak: Boolean) {
        prefs.edit().putBoolean(SPEAK_REPLIES, speak).apply()
        _speakReplies.value = speak
    }

    private val _policy = MutableStateFlow(
        OwnerPolicy(prefs.getBoolean(PAUSED, false), prefs.getStringSet(BLOCKED, emptySet()).orEmpty().toSet()),
    )
    val policy: StateFlow<OwnerPolicy> = _policy.asStateFlow()

    private val _agreed = MutableStateFlow(prefs.getBoolean(AGREED, false))
    /** The prominent disclosure was accepted; no accessibility step comes before it. */
    val agreed: StateFlow<Boolean> = _agreed.asStateFlow()

    /** The owner pressed Start and has not quit: the link comes back after a reboot. */
    var shouldRun: Boolean
        get() = prefs.getBoolean(SHOULD_RUN, false)
        set(value) = prefs.edit().putBoolean(SHOULD_RUN, value).apply()

    fun setPaused(paused: Boolean) {
        prefs.edit().putBoolean(PAUSED, paused).apply()
        _policy.value = _policy.value.copy(paused = paused)
    }

    fun setBlocked(packages: Set<String>) {
        prefs.edit().putStringSet(BLOCKED, packages).apply()
        _policy.value = _policy.value.copy(blockedPackages = packages)
    }

    fun setAgreed(agreed: Boolean) {
        prefs.edit().putBoolean(AGREED, agreed).apply()
        _agreed.value = agreed
    }

    private val _avatarSize = MutableStateFlow(
        AvatarSize.entries.firstOrNull { it.name == prefs.getString(AVATAR_SIZE, null) } ?: AvatarSize.MEDIUM,
    )
    val avatarSize: StateFlow<AvatarSize> = _avatarSize.asStateFlow()

    fun setAvatarSize(size: AvatarSize) {
        prefs.edit().putString(AVATAR_SIZE, size.name).apply()
        _avatarSize.value = size
    }

    private val _displayScale = MutableStateFlow(prefs.getFloat(DISPLAY_SCALE, 1.0f).coerceIn(0.5f, 2.0f))
    val displayScale: StateFlow<Float> = _displayScale.asStateFlow()

    fun setDisplayScale(scale: Float) {
        val clamped = scale.coerceIn(0.5f, 2.0f)
        prefs.edit().putFloat(DISPLAY_SCALE, clamped).apply()
        _displayScale.value = clamped
    }

    private companion object {
        const val PAUSED = "paused"
        const val BLOCKED = "blocked_packages"
        const val AGREED = "disclosure_agreed"
        const val SHOULD_RUN = "should_run"
        const val SPEAK_REPLIES = "speak_replies"
        const val VOICE_SIDE_CHAT = "voice_side_chat"
        const val AVATAR_SIZE = "avatar_size"
        const val DISPLAY_SCALE = "display_scale"
    }
}
