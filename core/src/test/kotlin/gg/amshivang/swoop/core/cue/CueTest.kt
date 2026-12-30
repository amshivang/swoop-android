// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.core.cue

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CueTest {
    @Test
    fun aJobEndsAfterQuietOrAfterMuseReplies() {
        val cue = WorkCue()
        assertEquals(WorkCue.Event.Began, cue.begin(0.0))
        assertNull(cue.begin(0.5))
        cue.end(1.0, ok = true)
        assertNull(cue.check(5.0, 0, TalkPhase.IDLE))
        assertEquals(WorkCue.Event.Finished(true, null), cue.check(7.0, 0, TalkPhase.IDLE))

        cue.begin(10.0)
        cue.end(11.0, ok = false)
        cue.replied(12.0, "I opened Settings.")
        assertNull(cue.check(13.0, 0, TalkPhase.IDLE))
        assertEquals(WorkCue.Event.Finished(false, "I opened Settings."), cue.check(14.6, 0, TalkPhase.IDLE))
    }

    @Test
    fun aJobWaitsLongerWhileMuseIsStillAnswering() {
        val cue = WorkCue()
        cue.begin(0.0)
        cue.end(1.0, ok = true)
        assertNull(cue.check(10.0, 0, TalkPhase.THINKING))
        assertTrue(cue.check(31.5, 0, TalkPhase.THINKING) is WorkCue.Event.Finished)
        assertFalse(WorkCue.maySound(TalkPhase.LISTENING))
        assertFalse(WorkCue.isJob("phone.screen"))
        assertTrue(WorkCue.isJob("phone.tap"))
    }

    @Test
    fun finishNoticePrefersMuseWordsOnOneLine() {
        assertEquals(FinishNotice.Content.Mark(true), FinishNotice.content(true, null))
        assertEquals(FinishNotice.Content.Reply("Title Sent the message"), FinishNotice.content(true, "## Title\n- **Sent** the `message`"))
        val long = FinishNotice.message("あ".repeat(200))!!
        assertEquals(FinishNotice.MESSAGE_LENGTH, long.length)
        assertTrue(long.endsWith("…"))
        assertNull(FinishNotice.message("  \n "))
    }

    @Test
    fun pressesFollowTheRoundButton() {
        assertEquals(TalkPress.Action.START_LISTENING, TalkPress.action(TalkPhase.IDLE))
        assertEquals(TalkPress.Action.SEND_NOW, TalkPress.action(TalkPhase.LISTENING))
        assertEquals(TalkPress.Action.NEW_TURN, TalkPress.action(TalkPhase.THINKING))
        assertEquals(TalkPress.Action.NEW_TURN, TalkPress.action(TalkPhase.ANSWERING))
    }

    @Test
    fun resetClearsWorkingLastEndAndReplies() {
        val cue = WorkCue()
        cue.begin(1.0)
        cue.end(2.0, ok = true)
        cue.replied(2.5, "Working")
        assertTrue(cue.isWorking)
        cue.reset()
        assertFalse(cue.isWorking)
        assertNull(cue.check(20.0, 0, TalkPhase.IDLE))
        cue.begin(21.0)
        cue.end(22.0, ok = false)
        assertEquals(WorkCue.Event.Finished(false, null), cue.check(29.0, 0, TalkPhase.IDLE))
    }
}
