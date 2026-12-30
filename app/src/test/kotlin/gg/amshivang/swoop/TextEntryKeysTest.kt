// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop

import android.accessibilityservice.AccessibilityService
import android.content.ClipboardManager
import android.os.Bundle
import android.os.Looper
import android.view.accessibility.AccessibilityNodeInfo
import gg.amshivang.swoop.a11y.GlobalKeys
import gg.amshivang.swoop.a11y.PilotAccessibilityService
import gg.amshivang.swoop.a11y.TextEntry
import gg.amshivang.swoop.core.command.EditOp
import gg.amshivang.swoop.core.command.GlobalAction
import gg.amshivang.swoop.core.command.ImeKey
import gg.amshivang.swoop.core.command.KeyAction
import gg.amshivang.swoop.core.command.TextField
import gg.amshivang.swoop.core.command.TextInsert
import gg.amshivang.swoop.core.cue.TalkPhase
import gg.amshivang.swoop.core.cue.WorkCue
import gg.amshivang.swoop.cue.Notifications
import gg.amshivang.swoop.cue.WorkNotifier
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowSystemClock

@RunWith(RobolectricTestRunner::class)
class TextEntryKeysTest {
    private val app = RuntimeEnvironment.getApplication()
    private lateinit var service: PilotAccessibilityService
    private lateinit var serviceController: org.robolectric.android.controller.ServiceController<PilotAccessibilityService>

    @Before
    fun setUp() {
        serviceController = Robolectric.buildService(PilotAccessibilityService::class.java).create()
        service = serviceController.get()
        Notifications.createChannels(app)
        app.swoop.status.working.value = false
        app.swoop.status.banner.value = null
        app.swoop.status.talk.value = TalkPhase.IDLE
    }

    @After
    fun tearDown() {
        serviceController.destroy()
        app.swoop.status.working.value = false
        app.swoop.status.banner.value = null
    }

    @Test
    fun textInsertNormalizesReversedSelectionsForApplyAndBackspace() {
        val reversed = TextField("abcdef", selectionStart = 5, selectionEnd = 2)
        assertEquals(TextInsert.Edit("abXf", 3), TextInsert.apply(reversed, "X", clear = false))
        assertEquals(TextInsert.Edit("abf", 2), TextInsert.backspace(reversed))
        assertEquals(TextInsert.Edit("new", 3), TextInsert.apply(reversed, "new", clear = true))
    }

    @Test
    fun globalKeysBackspaceAndSpaceUseSetTextAdapterWhenImeUnavailable() {
        val actions = mutableListOf<Pair<Int, Bundle?>>()
        val node = recordingNode(actions)
        val entry = TextEntry(service)
        val reversedField = TextField("abcdef", selectionStart = 5, selectionEnd = 2, password = false, ref = node)

        val backspaceVia = GlobalKeys.press(service, entry, KeyAction.Backspace, reversedField)
        assertEquals("set_text", backspaceVia)
        assertEquals(AccessibilityNodeInfo.ACTION_SET_TEXT, actions[0].first)
        assertEquals("abf", actions[0].second?.getCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE))
        assertEquals(AccessibilityNodeInfo.ACTION_SET_SELECTION, actions[1].first)
        assertEquals(2, actions[1].second?.getInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT))

        actions.clear()
        val spaceVia = GlobalKeys.press(service, entry, KeyAction.Ime(ImeKey.SPACE), reversedField)
        assertEquals("set_text", spaceVia)
        assertEquals("ab f", actions[0].second?.getCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE))

        // Filled password field must not rewrite masked contents via set_text.
        val maskedPassword = TextField("••••", selectionStart = 4, selectionEnd = 4, password = true, ref = node)
        assertNull(GlobalKeys.press(service, entry, KeyAction.Backspace, maskedPassword))
    }

    @Test
    fun globalKeysEditAndNavigationDispatchExpectedNodeAndGlobalActions() {
        val actions = mutableListOf<Pair<Int, Bundle?>>()
        val node = recordingNode(actions)
        val entry = TextEntry(service)
        val field = TextField("hello", 5, 5, password = false, ref = node)

        assertEquals("node_action", GlobalKeys.press(service, entry, KeyAction.Edit(EditOp.SELECT_ALL), field))
        assertEquals(AccessibilityNodeInfo.ACTION_SET_SELECTION, actions.last().first)
        assertEquals(0, actions.last().second?.getInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT))
        assertEquals(5, actions.last().second?.getInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT))

        assertEquals("caret_move", GlobalKeys.press(service, entry, KeyAction.Ime(ImeKey.LEFT), field))
        assertEquals(AccessibilityNodeInfo.ACTION_PREVIOUS_AT_MOVEMENT_GRANULARITY, actions.last().first)

        assertEquals("global_action", GlobalKeys.press(service, entry, KeyAction.Global(GlobalAction.BACK), field))
        assertTrue(AccessibilityService.GLOBAL_ACTION_BACK in shadowOf(service).globalActionsPerformed)
    }

    @Test
    fun textEntryPasteMarksSensitiveAndClearsClipboardForPasswords() {
        assertPasteClearsClipboard(isPassword = true, value = "hunter2")
    }

    @Test
    fun textEntryPasteClearsClipboardForNonPasswords() {
        assertPasteClearsClipboard(isPassword = false, value = "hello world")
    }

    private fun assertPasteClearsClipboard(isPassword: Boolean, value: String) {
        val actions = mutableListOf<Pair<Int, Bundle?>>()
        val node = recordingNode(actions, isPassword = isPassword)
        val entry = TextEntry(service)
        val clipboard = service.getSystemService(ClipboardManager::class.java)
        val field = TextField("", 0, 0, password = isPassword, ref = node)

        // TextEntry.paste switches to Dispatchers.Main; idle the main Looper while waiting on Dispatchers.Default.
        val scope = CoroutineScope(Dispatchers.Default)
        val deferred = scope.async {
            entry.paste(field, value, replaceAll = false)
        }
        val deadline = System.nanoTime() + 5_000_000_000L
        while (!deferred.isCompleted && System.nanoTime() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
        assertTrue(deferred.isCompleted)
        val pasted = runBlocking { deferred.await() }
        assertTrue(pasted)
        assertTrue(actions.any { it.first == AccessibilityNodeInfo.ACTION_PASTE })
        assertFalse(clipboard.hasPrimaryClip())
    }

    @Test
    fun workCueTracksTypingAndKeyJobsWhileScreenReadSuppressesStaleReplies() {
        app.swoop.status.appInFront.value = true
        val notifier = WorkNotifier(app)
        assertTrue(WorkCue.isJob("phone.type"))
        assertTrue(WorkCue.isJob("phone.key"))
        assertFalse(WorkCue.isJob("phone.screen"))

        notifier.started("phone.type")
        assertTrue(app.swoop.status.working.value)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(1))
        notifier.finished("phone.type", ok = true)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(1))
        notifier.replied("Typed text")
        ShadowSystemClock.advanceBy(Duration.ofSeconds(3))
        notifier.tick()

        val banner = app.swoop.status.banner.value
        assertNotNull(banner)
        assertEquals(app.getString(R.string.result_reply_title), banner!!.title)
        assertEquals("Typed text", banner.body)
        assertFalse(app.swoop.status.working.value)
    }

    private fun recordingNode(
        actions: MutableList<Pair<Int, Bundle?>>,
        isPassword: Boolean = false,
    ): AccessibilityNodeInfo = AccessibilityNodeInfo.obtain().apply {
        this.isPassword = isPassword
        isEditable = true
        shadowOf(this).setOnPerformActionListener { action, args ->
            actions += action to args
            true
        }
    }
}
