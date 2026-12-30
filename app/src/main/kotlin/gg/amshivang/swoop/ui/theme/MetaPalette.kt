// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Meta Design System primitive color tokens matching Meta hardware commerce & brand design language. */
object MetaColors {
    val Primary = Color(0xFF0064E0)
    val PrimaryDeep = Color(0xFF0457CB)
    val PrimarySoft = Color(0xFF0091FF)
    val OnPrimary = Color.White

    val InkButton = Color(0xFF000000)
    val OnInkButton = Color.White

    val FbBlue = Color(0xFF1876F2)
    val RadioSelected = Color(0xFF0143B5)
    val MetaLink = Color(0xFF385898)
    val OculusPurple = Color(0xFFA121CE)

    val Success = Color(0xFF31A24C)
    val SuccessAccessible = Color(0xFF1A6D2F)
    val Attention = Color(0xFFF2A918)
    val Warning = Color(0xFFF7B928)
    val WarningBg = Color(0xFFFFE200)
    val Critical = Color(0xFFE41E3F)
    val CriticalStrong = Color(0xFFF0284A)

    val Canvas = Color(0xFFFFFFFF)
    val SurfaceSoft = Color(0xFFF1F4F7)
    val InkDeep = Color(0xFF0A1317)
    val Ink = Color(0xFF1C1E21)
    val Charcoal = Color(0xFF444950)
    val Slate = Color(0xFF4B4C4F)
    val Steel = Color(0xFF5D6C7B)
    val Stone = Color(0xFF8595A4)
    val Hairline = Color(0xFFCED0D4)
    val HairlineSoft = Color(0xFFDEE3E9)
    val DisabledText = Color(0xFFBCC0C4)
}

/** Semantic surface, ink, hairline, and action palette for Light and Dark themes. */
@Immutable
data class Palette(
    val canvas: Color,
    val surface: Color,
    val surfaceSoft: Color,
    val surfaceRaised: Color,
    val heroFrame: Color,
    val heroBorder: Color,
    val ink: Color,
    val inkDeep: Color,
    val ink2: Color,
    val inkMuted: Color,
    val hairline: Color,
    val hairlineSoft: Color,
    val primary: Color,
    val primaryDeep: Color,
    val primarySoft: Color,
    val onPrimary: Color,
    val inkButton: Color,
    val onInkButton: Color,
    val radioSelected: Color,
    val metaLink: Color,
    val oculusPurple: Color,
    val success: Color,
    val attention: Color,
    val warning: Color,
    val warningBg: Color,
    val critical: Color,
    val criticalStrong: Color,
    val disabledText: Color,
    val disabledBg: Color,
    val dark: Boolean,
) {
    companion object {
        val Light = Palette(
            canvas = MetaColors.Canvas,
            surface = MetaColors.Canvas,
            surfaceSoft = MetaColors.SurfaceSoft,
            surfaceRaised = MetaColors.Canvas,
            heroFrame = MetaColors.InkDeep,
            heroBorder = Color.Transparent,
            ink = MetaColors.Ink,
            inkDeep = MetaColors.InkDeep,
            ink2 = MetaColors.Charcoal,
            inkMuted = MetaColors.Steel,
            hairline = MetaColors.Hairline,
            hairlineSoft = MetaColors.HairlineSoft,
            primary = MetaColors.Primary,
            primaryDeep = MetaColors.PrimaryDeep,
            primarySoft = MetaColors.PrimarySoft,
            onPrimary = MetaColors.OnPrimary,
            inkButton = MetaColors.InkButton,
            onInkButton = MetaColors.OnInkButton,
            radioSelected = MetaColors.RadioSelected,
            metaLink = MetaColors.MetaLink,
            oculusPurple = MetaColors.OculusPurple,
            success = MetaColors.SuccessAccessible,
            attention = MetaColors.Attention,
            warning = MetaColors.Warning,
            warningBg = MetaColors.WarningBg,
            critical = MetaColors.Critical,
            criticalStrong = MetaColors.CriticalStrong,
            disabledText = MetaColors.DisabledText,
            disabledBg = MetaColors.SurfaceSoft,
            dark = false,
        )

        val Dark = Palette(
            canvas = MetaColors.InkDeep,
            surface = MetaColors.Ink,
            surfaceSoft = MetaColors.Ink,
            surfaceRaised = Color(0xFF242930),
            heroFrame = Color(0xFF141A1F),
            heroBorder = Color(0xFF262B31),
            ink = Color(0xFFF1F4F7),
            inkDeep = Color.White,
            ink2 = Color(0xFFC2C8D0),
            inkMuted = MetaColors.Stone,
            hairline = Color(0xFF262B31),
            hairlineSoft = Color(0xFF262B31),
            primary = MetaColors.Primary,
            primaryDeep = MetaColors.PrimaryDeep,
            primarySoft = MetaColors.PrimarySoft,
            onPrimary = MetaColors.OnPrimary,
            inkButton = Color.White,
            onInkButton = MetaColors.InkDeep,
            radioSelected = Color(0xFF4C9AFF),
            metaLink = Color(0xFF7CA7FF),
            oculusPurple = MetaColors.OculusPurple,
            success = Color(0xFF7BE894),
            attention = MetaColors.Attention,
            warning = MetaColors.Warning,
            warningBg = Color(0xFF3A3000),
            critical = MetaColors.Critical,
            criticalStrong = MetaColors.CriticalStrong,
            disabledText = MetaColors.Steel,
            disabledBg = Color(0xFF171B20),
            dark = true,
        )
    }
}

val LocalPalette = staticCompositionLocalOf { Palette.Light }
