// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.ui

import android.app.LocaleManager
import android.content.Context
import android.os.LocaleList
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = Shots.PHONE, sdk = [35])
class DetailsShots {
    @get:Rule val compose = createComposeRule()

    private val setup = SetupState(true, true, true, false, true, true)

    @Test fun details() {
        compose.shoot("details") { DetailsScreen(setup, {}, {}, {}) }
        compose.onNodeWithText("Overview").assertIsDisplayed()
        compose.onNodeWithText("Diagnostics").assertIsDisplayed()
        compose.onNodeWithText("Privacy").assertIsDisplayed()
        compose.onNodeWithText("Speak replies aloud").assertExists()
        compose.onNodeWithText("Start a new voice chat").assertExists()
    }

    @Test fun detailsDiagnosticsAndPrivacyTabs() {
        compose.shoot("details_overview") { DetailsScreen(setup, {}, {}, {}) }
        compose.onNodeWithText("Diagnostics").performClick()
        compose.capture("details_diagnostics")
        compose.onNodeWithText("Device capabilities").assertIsDisplayed()
        compose.onNodeWithText("Pure Kotlin (64×64)").assertIsDisplayed()
        compose.onNodeWithText("Test tap (0)").performClick()
        compose.onNodeWithText("Test tap (1)").assertIsDisplayed()

        compose.onNodeWithText("Privacy").performClick()
        compose.capture("details_privacy")
        compose.onNodeWithText("Blocked apps").assertIsDisplayed()
        compose.onNodeWithText("Search apps").assertIsDisplayed()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Swoop Android · Shivang Shukla (amshivang)"))
        compose.onNodeWithText("Swoop Android · Shivang Shukla (amshivang)").assertIsDisplayed()
    }

    @Test fun incompleteSetupGuardsStartAndPairing() {
        var visits = 0
        compose.setContent {
            gg.amshivang.swoop.ui.theme.SwoopTheme {
                DetailsScreen(setup.copy(agreed = false), {}, { error("Unaccepted disclosure") }, { visits++ })
            }
        }
        compose.onNodeWithText("Link running").performClick()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Pair with Muse"))
        compose.onNodeWithText("Pair with Muse").performClick()
        compose.runOnIdle { assertEquals(2, visits) }
    }

    @Test fun wrapForcesEnglishAndMigratesLegacyChoice() {
        val app = RuntimeEnvironment.getApplication()
        val prefs = app.getSharedPreferences("language", Context.MODE_PRIVATE)
        prefs.edit().putString("choice", "fr").commit()
        val manager = app.getSystemService(LocaleManager::class.java)
        manager.applicationLocales = LocaleList.forLanguageTags("fr")
        val wrapped = Language.wrap(app)
        assertEquals("en", manager.applicationLocales.toLanguageTags())
        assertEquals("en", prefs.getString("choice", null))
        assertEquals("en", wrapped.resources.configuration.locales[0].language)
    }

    @Test fun wrapSetsEnglishWhenApplicationLocalesEmpty() {
        val app = RuntimeEnvironment.getApplication()
        val manager = app.getSystemService(LocaleManager::class.java)
        manager.applicationLocales = LocaleList.getEmptyLocaleList()
        val wrapped = Language.wrap(app)
        assertEquals("en", manager.applicationLocales.toLanguageTags())
        assertEquals("en", wrapped.resources.configuration.locales[0].language)
    }

    @Config(sdk = [32])
    @Test fun oldAndroidMigratesStoredChoiceToEnglish() {
        val app = RuntimeEnvironment.getApplication()
        val prefs = app.getSharedPreferences("language", Context.MODE_PRIVATE)
        prefs.edit().putString("choice", "fr").commit()
        val wrapped = Language.wrap(app)
        assertEquals("en", prefs.getString("choice", null))
        assertEquals("en", wrapped.resources.configuration.locales[0].language)
    }
}
