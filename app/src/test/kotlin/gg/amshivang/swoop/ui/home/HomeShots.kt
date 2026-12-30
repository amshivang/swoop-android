// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.ui.home

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import gg.amshivang.swoop.AppStatus.Link
import gg.amshivang.swoop.core.cue.TalkPhase
import gg.amshivang.swoop.ui.HomePanel
import gg.amshivang.swoop.ui.Shots
import gg.amshivang.swoop.ui.shoot
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = Shots.PHONE, sdk = [35])
class HomeShots {
    @get:Rule val compose = createComposeRule()
    private val ready = HomeInputs(true, 0, Link.Ready, TalkPhase.IDLE, false, true, false)

    @Test fun ready() {
        var taps = 0
        var hidden = false
        var stopped = false
        compose.shoot("home") {
            HomePanel(
                HomeModel.of(ready.copy(stepsLeft = 1)),
                null,
                {},
                {},
                { taps++ },
                setResident = { hidden = !it },
                quit = { stopped = true },
            )
        }
        compose.onNodeWithText("Swoop").assertIsDisplayed()
        compose.onAllNodesWithText("Ready").assertCountEquals(0)
        compose.onNodeWithText("muse").assertDoesNotExist()
        compose.onNodeWithText("Diagnostics & Privacy").assertDoesNotExist()
        compose.onNodeWithText("Optional setup remaining", substring = true).assertDoesNotExist()
        compose.onAllNodesWithText("Ready to talk")[0].assertIsDisplayed()
        compose.onNodeWithText("Talk").performClick()
        assertEquals(1, taps)
        compose.onNodeWithText("Put the avatar away").performScrollTo().performClick()
        assertEquals(true, hidden)
        compose.onNodeWithText("Stop").performScrollTo().performClick()
        assertEquals(true, stopped)
    }

    @Test @Config(qualifiers = "+night")
    fun listening() {
        compose.shoot("listening") {
            HomePanel(HomeModel.of(ready.copy(talk = TalkPhase.LISTENING, audioLevel = 0.7f)), null, {}, {}, {})
        }
        compose.onNodeWithText("Send").assertIsDisplayed()
    }

    @Test @Config(qualifiers = "w320dp-h480dp-mdpi")
    fun compact() {
        compose.shoot("working_small") {
            HomePanel(HomeModel.of(ready.copy(working = true)), null, {}, {}, {})
        }
        compose.onNodeWithText("Stop").assertExists()
    }
}
