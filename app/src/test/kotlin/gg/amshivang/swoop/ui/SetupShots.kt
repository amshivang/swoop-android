// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
class SetupShots {
    @get:Rule val compose = createComposeRule()
    private val initial = SetupState(false, false, false, false, false, false)

    @Test fun welcome() {
        compose.shoot("setup_welcome") { SetupPage(Step.WELCOME, initial) {} }
        compose.onNodeWithText("Welcome to Swoop").assertIsDisplayed()
        compose.onNodeWithText("Voice-driven Android control for your own Muse.").assertIsDisplayed()
    }

    @Test fun consentBeforeSettings() {
        var action: SetupAction? = null
        compose.shoot("setup_disclosure") { SetupPage(Step.DISCLOSURE, initial) { action = it } }
        compose.onNodeWithText("What Swoop reads, and why").assertIsDisplayed()
        compose.onNodeWithText("Open settings").assertDoesNotExist()
        compose.onNodeWithText("Not now").performScrollTo().performClick()
        assertEquals(SetupAction.DECLINE, action)
    }

    @Test fun restoredStepStillNeedsConsent() {
        compose.shoot("setup_guard") { SetupPage(Step.ACCESSIBILITY, initial) {} }
        compose.onNodeWithText("Open settings").assertDoesNotExist()
        compose.onNodeWithText("Agree").assertExists()
    }

    @Test fun restricted() {
        compose.shoot("setup_accessibility") { SetupPage(Step.ACCESSIBILITY, initial.copy(agreed = true)) {} }
        compose.onNodeWithText("restricted settings", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test fun microphoneGranted() {
        compose.shoot("setup_mic") { SetupPage(Step.MICROPHONE, initial.copy(agreed = true, microphone = true)) {} }
        compose.onNodeWithText("Allow").assertDoesNotExist()
        compose.onNodeWithText("Done ✓").assertIsDisplayed()
        compose.onNodeWithText("Next").assertIsDisplayed()
    }

    @Config(qualifiers = "+night")
    @Test fun shortcut() {
        compose.shoot("setup_shortcut") { SetupPage(Step.BUTTON, initial.copy(agreed = true)) {} }
        compose.onNodeWithText("Open settings").assertDoesNotExist()
        compose.onNodeWithText("Add Quick Settings tile").assertExists()
        compose.onNodeWithText("Open default apps").assertExists()
    }

    @Test fun blockedNotificationsHaveSettingsFallback() {
        var action: SetupAction? = null
        compose.shoot("setup_notifications") {
            SetupPage(Step.NOTIFICATIONS, initial.copy(agreed = true)) { action = it }
        }
        compose.onNodeWithText("Open App info").performScrollTo().performClick()
        assertEquals(SetupAction.APP_INFO, action)
    }

    @Test fun windowsPairingWalkthrough() {
        compose.shoot("pair_options") { PairingScreen {} }
        compose.onNodeWithText("Windows").performClick()
        compose.onNodeWithText("muse-pair-windows", substring = true).assertExists()
        compose.onNodeWithText("Muse-Pair-Windows.zip", substring = true).assertExists()
        compose.onNodeWithText("Swoop", substring = true).assertExists()
        compose.capture("pair_win_step1")
        compose.onNodeWithText("Copy download link").performClick()
        compose.onNodeWithText("Link copied ✓").assertIsDisplayed()
        compose.onNodeWithText("Next").performScrollTo().performClick()
        compose.onNodeWithText("mgst_", substring = true).assertExists()
        compose.onNodeWithText("Get an SDK token", substring = true).assertExists()
        compose.capture("pair_win_step2")
        compose.onNodeWithText("Next").performScrollTo().performClick()
        compose.onNodeWithText("Scan QR code").assertIsDisplayed()
        compose.onNodeWithText("Use built-in camera scanner").assertIsDisplayed()
        compose.onNodeWithText("Pick QR image").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Paste QR JSON").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Verify & pair").performScrollTo().assertIsDisplayed()
        compose.capture("pair_win_step3")
    }

    @Test fun qrFallbackEmptyPasteValidation() {
        compose.shoot("pair_qr_fallback") { PairingScreen {} }
        compose.onNodeWithText("Windows").performClick()
        compose.onNodeWithText("Next").performScrollTo().performClick()
        compose.onNodeWithText("Next").performScrollTo().performClick()
        compose.onNodeWithText("Verify & pair").performScrollTo().performClick()
        compose.onNodeWithText("Paste a pairing JSON payload first.").assertExists()
    }

    @Test fun macPairingWalkthrough() {
        compose.shoot("pair_options_mac") { PairingScreen {} }
        compose.onNodeWithText("Mac").performClick()
        compose.onNodeWithText("museearth.ai/download/muse-pair", substring = true).assertExists()
        compose.onNodeWithText("Muse-Pair-macOS.dmg", substring = true).assertExists()
        compose.onNodeWithText("“Swoop”", substring = true).assertExists()
        compose.capture("pair_mac_step1")
        compose.onNodeWithText("Copy download link").performClick()
        compose.onNodeWithText("Link copied ✓").assertIsDisplayed()
        compose.onNodeWithText("Next").performScrollTo().performClick()
        compose.onNodeWithText("mgst_", substring = true).assertExists()
        compose.capture("pair_mac_step2")
        compose.onNodeWithText("Next").performScrollTo().performClick()
        compose.onNodeWithText("Scan QR code").assertIsDisplayed()
        compose.onNodeWithText("Use built-in camera scanner").assertIsDisplayed()
        compose.capture("pair_mac_step3")
    }

    @Test fun pairing() = compose.shoot("pairing") { PairingScreen {} }

    @Test fun noMacHelp() = checkHelp("No Mac? Advanced setup", "Revoke")

    private fun checkHelp(label: String, cleanup: String) {
        compose.shoot("pairing_" + cleanup) { PairingScreen {} }
        val help = compose.onNodeWithText(label)
        val details = compose.onNodeWithText("SSH", substring = true)
        details.assertDoesNotExist()
        help.performScrollTo().assertIsDisplayed().performClick()
        details.performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("ADB", substring = true).assertExists()
        compose.onNodeWithText(cleanup, substring = true).assertExists()
        help.performScrollTo().performClick()
        details.assertDoesNotExist()
    }

    @Test fun skippedEssentials() {
        compose.shoot("setup_skipped") { SetupPage(Step.START, initial.copy(agreed = true)) {} }
        compose.onNodeWithText("Start").assertDoesNotExist()
        compose.onNodeWithText("Go to Home").assertIsDisplayed()
    }
}
