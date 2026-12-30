// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import gg.amshivang.swoop.avatar.MuseAvatar
import gg.amshivang.swoop.avatar.MuseLook
import gg.amshivang.swoop.avatar.MuseMode
import gg.amshivang.swoop.avatar.MusePixel
import gg.amshivang.swoop.avatar.museAccent
import gg.amshivang.swoop.ui.theme.BadgeTone
import gg.amshivang.swoop.ui.theme.BannerTone
import gg.amshivang.swoop.ui.theme.MetaBadgeChip
import gg.amshivang.swoop.ui.theme.MetaBuyCtaButton
import gg.amshivang.swoop.ui.theme.MetaColors
import gg.amshivang.swoop.ui.theme.MetaDestructiveButton
import gg.amshivang.swoop.ui.theme.MetaPageColumn
import gg.amshivang.swoop.ui.theme.MetaPillTabRow
import gg.amshivang.swoop.ui.theme.MetaPrimaryButton
import gg.amshivang.swoop.ui.theme.MetaPromoBanner
import gg.amshivang.swoop.ui.theme.MetaRadioOptionCard
import gg.amshivang.swoop.ui.theme.MetaSearchPill
import gg.amshivang.swoop.ui.theme.MetaSecondaryButton
import gg.amshivang.swoop.ui.theme.MetaSectionHeader
import gg.amshivang.swoop.ui.theme.MetaShowcaseHeroCard
import gg.amshivang.swoop.ui.theme.MetaSoftCard
import gg.amshivang.swoop.ui.theme.MetaSpace
import gg.amshivang.swoop.ui.theme.MetaSpecRow
import gg.amshivang.swoop.ui.theme.MetaStatusRow
import gg.amshivang.swoop.ui.theme.MetaSurfaceCard
import gg.amshivang.swoop.ui.theme.MetaTopNavBar
import gg.amshivang.swoop.ui.theme.MetaType
import gg.amshivang.swoop.ui.theme.StepPillTrack
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Meta Design System components on one page, light and dark, with real MuseAvatar rendering. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = Shots.PHONE, sdk = [35])
class ThemeShots {
    @get:Rule val compose = createComposeRule()

    @Test fun partsLight() {
        assertTrue("Pure-Kotlin MusePixel engine must always be available", MusePixel.available)
        compose.shoot("theme_parts_light") { Parts() }
        assertThemeSemantics()
    }

    @Config(qualifiers = "+night")
    @Test fun partsDark() {
        assertTrue("Pure-Kotlin MusePixel engine must always be available", MusePixel.available)
        compose.shoot("theme_parts_dark") { Parts() }
        assertThemeSemantics()
    }

    private fun assertThemeSemantics() {
        compose.onNodeWithText("Swoop").assertIsDisplayed()
        compose.onNodeWithText("Talk").assertIsDisplayed()
        compose.onNodeWithText("Continue").assertIsDisplayed()
        compose.onNodeWithText("Details").assertIsDisplayed()
        compose.onNodeWithText("Stop").assertIsDisplayed()
        compose.onNodeWithText("Turn on Swoop in Accessibility").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Microphone").performScrollTo().assertIsDisplayed()
    }

    @Composable
    private fun Parts() {
        MetaPageColumn {
            MetaTopNavBar(wordmark = "Swoop", subtitle = "Meta Design System")
            MetaPromoBanner(
                text = "Ready to act on your phone",
                tone = BannerTone.DARK,
                actionLabel = "Open",
                onAction = {},
            )
            val look = MuseLook(MuseMode.IDLE)
            val accent = museAccent(look) ?: MetaColors.Success
            MetaShowcaseHeroCard(
                look = look,
                accent = accent,
                badgeText = "Connected",
                badgeTone = BadgeTone.SUCCESS,
            ) {
                MuseAvatar(
                    look = look,
                    modifier = Modifier.fillMaxWidth(0.56f).aspectRatio(1f),
                    still = true,
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(MetaSpace.xs)) {
                MetaBuyCtaButton("Talk", {}, Modifier.weight(1f))
                MetaPrimaryButton("Continue", {}, Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(MetaSpace.xs)) {
                MetaSecondaryButton("Details", {}, Modifier.weight(1f))
                MetaDestructiveButton("Stop", {}, Modifier.weight(1f))
            }
            MetaPillTabRow(tabs = listOf("Overview", "Diagnostics", "Privacy"), selected = 0, onSelect = {})
            StepPillTrack(totalSteps = 4, currentStep = 1, label = "Step 2 of 4")
            MetaSectionHeader(overline = "SYSTEM", title = "Language")
            MetaSurfaceCard {
                Row(horizontalArrangement = Arrangement.spacedBy(MetaSpace.xs)) {
                    MetaBadgeChip("Ready", BadgeTone.SUCCESS)
                    MetaBadgeChip("Paused", BadgeTone.WARNING)
                    MetaBadgeChip("Error", BadgeTone.CRITICAL)
                    MetaBadgeChip("Voice", BadgeTone.OCULUS)
                }
                Text("Turn on Swoop in Accessibility", style = MetaType.headingMd)
                MetaStatusRow("Microphone", ok = true, value = "Allowed")
                MetaStatusRow("Pairing", ok = false, value = "Not yet", detail = "last problem: timeout")
                MetaSpecRow("Avatar engine", "Pure Kotlin 64×64", badgeText = "Active", badgeTone = BadgeTone.SUCCESS)
            }
            MetaSoftCard {
                MetaRadioOptionCard(
                    selected = true,
                    onClick = {},
                    title = "Muse Pair QR",
                    subtitle = "Scan from Mac or Windows",
                )
                MetaSearchPill(value = "", onValueChange = {}, placeholder = "Search apps")
            }
        }
    }
}
