// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color

@Composable
fun SwoopTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val palette = if (dark) Palette.Dark else Palette.Light
    val baseScheme = if (dark) darkColorScheme() else lightColorScheme()
    val colors = baseScheme.copy(
        primary = palette.primary,
        onPrimary = palette.onPrimary,
        primaryContainer = palette.surfaceSoft,
        onPrimaryContainer = palette.inkDeep,
        secondary = palette.inkButton,
        onSecondary = palette.onInkButton,
        secondaryContainer = palette.surfaceSoft,
        onSecondaryContainer = palette.ink,
        tertiary = palette.oculusPurple,
        onTertiary = Color.White,
        background = palette.canvas,
        onBackground = palette.ink,
        surface = palette.surface,
        onSurface = palette.ink,
        surfaceVariant = palette.surfaceSoft,
        onSurfaceVariant = palette.ink2,
        surfaceContainerLowest = palette.canvas,
        surfaceContainerLow = palette.surfaceSoft,
        surfaceContainer = palette.surface,
        surfaceContainerHigh = palette.surfaceSoft,
        surfaceContainerHighest = palette.surfaceRaised,
        outline = palette.hairline,
        outlineVariant = palette.hairlineSoft,
        error = palette.critical,
        onError = Color.White,
    )
    val typography = Typography(
        displayLarge = MetaType.heroDisplay,
        displayMedium = MetaType.displayLg,
        headlineLarge = MetaType.headingLg,
        headlineMedium = MetaType.headingMd,
        headlineSmall = MetaType.headingSm,
        titleLarge = MetaType.subtitleLg,
        titleMedium = MetaType.subtitleMd,
        titleSmall = MetaType.bodyMdBold,
        bodyLarge = MetaType.bodyMd,
        bodyMedium = MetaType.bodySm,
        bodySmall = MetaType.caption,
        labelLarge = MetaType.buttonMd,
        labelMedium = MetaType.captionBold,
        labelSmall = MetaType.caption,
    )
    CompositionLocalProvider(LocalPalette provides palette) {
        MaterialTheme(colorScheme = colors, typography = typography) {
            CompositionLocalProvider(
                LocalContentColor provides palette.ink,
                LocalTextStyle provides MetaType.bodyMd,
                content = content,
            )
        }
    }
}
