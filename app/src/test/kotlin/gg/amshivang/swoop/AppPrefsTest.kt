// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class AppPrefsTest {
    @Test fun setupCanResumeAndFinish() {
        val app = RuntimeEnvironment.getApplication()
        AppPrefs(app).setupStep = "PAIRING"
        assertEquals("PAIRING", AppPrefs(app).setupStep)
        AppPrefs(app).setupStep = null
        assertEquals(null, AppPrefs(app).setupStep)
    }

    @Test fun voiceChatSurvivesReopeningPreferences() {
        val app = RuntimeEnvironment.getApplication()
        val prefs = AppPrefs(app)
        val chat = checkNotNull(prefs.voiceChat())
        assertEquals(4, chat.version())
        assertEquals(2, chat.variant())
        assertEquals(chat, prefs.voiceChat())
        assertEquals(chat, AppPrefs(app).voiceChat())
    }

    @Test fun resetVoiceChatGeneratesAndPersistsFreshV4Uuid() {
        val app = RuntimeEnvironment.getApplication()
        val prefs = AppPrefs(app)
        val first = checkNotNull(prefs.voiceChat())
        val next = checkNotNull(prefs.resetVoiceChat())
        assertNotEquals(first, next)
        assertEquals(4, next.version())
        assertEquals(2, next.variant())
        assertEquals(next, prefs.voiceChat())
        assertEquals(next, AppPrefs(app).voiceChat())
    }

    @Test fun speakRepliesDefaultsTrueAndPersistsChanges() {
        val app = RuntimeEnvironment.getApplication()
        val prefs = AppPrefs(app)
        assertTrue(prefs.speakReplies.value)
        prefs.setSpeakReplies(false)
        assertFalse(prefs.speakReplies.value)
        assertFalse(AppPrefs(app).speakReplies.value)
        prefs.setSpeakReplies(true)
        assertTrue(AppPrefs(app).speakReplies.value)
    }
}
