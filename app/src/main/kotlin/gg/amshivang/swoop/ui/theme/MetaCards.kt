// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.ui.theme

import android.animation.ValueAnimator
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import gg.amshivang.swoop.avatar.MuseLook
import gg.amshivang.swoop.avatar.MuseMode
import kotlinx.coroutines.delay

/**
 * Dark hardware-showcase hero card (`32.dp` `#0A1317` frame) presenting [MuseAvatar] or custom hero content,
 * a status [MetaBadgeChip], live mode indicator, and subtle audio/work equalizer meter.
 */
@Composable
fun MetaShowcaseHeroCard(
    look: MuseLook,
    accent: Color,
    badgeText: String,
    badgeTone: BadgeTone,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    modifier: Modifier = Modifier,
    brandLabel: String = "muse",
    content: @Composable ColumnScope.() -> Unit = {},
) {
    val palette = LocalPalette.current
    val border = if (palette.dark) palette.heroBorder else Color.White.copy(alpha = 0.08f)
    val tap = if (onClick != null) {
        Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClickLabel = onClickLabel,
            role = Role.Button,
            onClick = onClick,
        )
    } else {
        Modifier
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(MetaShapes.hero)
            .background(palette.heroFrame, MetaShapes.hero)
            .border(1.dp, border, MetaShapes.hero)
            .then(tap)
            .padding(horizontal = MetaSpace.lg, vertical = MetaSpace.base),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MetaSpace.md),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            MetaBadgeChip(text = badgeText, tone = badgeTone, onDark = true)
            Row(
                modifier = Modifier.clearAndSetSemantics { },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MetaSpace.xs),
            ) {
                val lit = look.mode != MuseMode.OFF
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(MetaShapes.pill)
                        .background(if (lit) accent else Color.White.copy(alpha = 0.25f), MetaShapes.pill),
                )
                Text(
                    text = brandLabel,
                    style = MetaType.captionBold,
                    color = Color.White.copy(alpha = 0.72f),
                    maxLines = 1,
                )
            }
        }
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = content,
        )
        HeroTelemetryStrip(look = look, accent = accent)
    }
}

@Composable
private fun HeroTelemetryStrip(look: MuseLook, accent: Color) {
    val word = if (look.working && look.mode == MuseMode.THINKING) "working" else look.mode.name.lowercase()
    val moving = ValueAnimator.areAnimatorsEnabled()
    val busy = look.mode in HERO_BUSY_MODES
    var cursor by remember { mutableIntStateOf(0) }
    if (busy && moving) {
        LaunchedEffect(look.mode, look.working) {
            while (true) {
                delay(200L)
                cursor = (cursor + 1) % HERO_SEGMENTS
            }
        }
    }
    val level = (look.level ?: 0f).coerceIn(0f, 1f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clearAndSetSemantics { },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = word,
            style = MetaType.mono,
            color = Color.White.copy(alpha = 0.78f),
            maxLines = 1,
        )
        Canvas(Modifier.size(width = 74.dp, height = 12.dp)) {
            val barWidth = 5.dp.toPx()
            val gap = 4.dp.toPx()
            for (i in 0 until HERO_SEGMENTS) {
                val x = i * (barWidth + gap)
                val active = when {
                    look.mode == MuseMode.OFF -> false
                    look.mode == MuseMode.ERROR -> true
                    look.mode == MuseMode.LISTENING || look.mode == MuseMode.SPEAKING ->
                        if (level > 0.05f) i < ((level * HERO_SEGMENTS).toInt().coerceAtLeast(1)) else (moving && (i == cursor || i == (cursor + 1) % HERO_SEGMENTS))
                    busy && moving -> i == cursor || i == (cursor + HERO_SEGMENTS - 1) % HERO_SEGMENTS
                    else -> i == 0
                }
                val h = if (active) size.height * 0.85f else size.height * 0.45f
                val y = (size.height - h) / 2f
                val alpha = when {
                    !active -> 0.22f
                    busy && moving && i != cursor && level <= 0.05f -> 0.48f
                    else -> 1f
                }
                drawRoundRect(
                    color = if (active) accent.copy(alpha = alpha) else Color.White.copy(alpha = 0.22f),
                    topLeft = Offset(x, y),
                    size = Size(barWidth, h),
                    cornerRadius = CornerRadius(2.dp.toPx()),
                )
            }
        }
    }
}

private val HERO_BUSY_MODES = setOf(MuseMode.BOOT, MuseMode.LISTENING, MuseMode.THINKING, MuseMode.SPEAKING)
private const val HERO_SEGMENTS = 8

/** Elevated flat Meta card (`16.dp` radius + `1.dp` `#DEE3E9` hairline-soft border). */
@Composable
fun MetaSurfaceCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(MetaSpace.base),
    verticalSpacing: Dp = MetaSpace.md,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalPalette.current
    val tap = if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(MetaShapes.card)
            .background(palette.surface, MetaShapes.card)
            .border(1.dp, palette.hairlineSoft, MetaShapes.card)
            .then(tap)
            .padding(contentPadding),
        verticalArrangement = Arrangement.spacedBy(verticalSpacing),
        content = content,
    )
}

/** Soft tonal card (`24.dp` radius + `#F1F4F7` surface-soft in Light). */
@Composable
fun MetaSoftCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(MetaSpace.lg),
    verticalSpacing: Dp = MetaSpace.md,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalPalette.current
    val tap = if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(MetaShapes.softCard)
            .background(palette.surfaceSoft, MetaShapes.softCard)
            .then(if (palette.dark) Modifier.border(1.dp, palette.hairlineSoft, MetaShapes.softCard) else Modifier)
            .then(tap)
            .padding(contentPadding),
        verticalArrangement = Arrangement.spacedBy(verticalSpacing),
        content = content,
    )
}

/** High-contrast dark editorial strip card (`32.dp` radius, `#0A1317` frame). */
@Composable
fun MetaPromoStripCard(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    badgeText: String? = null,
    badgeTone: BadgeTone = BadgeTone.OCULUS,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val palette = LocalPalette.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(MetaShapes.hero)
            .background(palette.heroFrame, MetaShapes.hero)
            .then(if (palette.heroBorder != Color.Transparent) Modifier.border(1.dp, palette.heroBorder, MetaShapes.hero) else Modifier)
            .padding(MetaSpace.xl),
        verticalArrangement = Arrangement.spacedBy(MetaSpace.md),
    ) {
        if (!badgeText.isNullOrBlank()) {
            MetaBadgeChip(text = badgeText, tone = badgeTone, onDark = true)
        }
        Text(title, style = MetaType.headingSm, color = Color.White)
        if (!subtitle.isNullOrBlank()) {
            Text(subtitle, style = MetaType.bodySm, color = Color.White.copy(alpha = 0.78f))
        }
        if (content != null) content()
        if (!actionLabel.isNullOrBlank() && onAction != null) {
            Spacer(Modifier.height(MetaSpace.xxs))
            MetaBuyCtaButton(text = actionLabel, onClick = onAction, modifier = Modifier.fillMaxWidth())
        }
    }
}

/**
 * Selectable Meta PDP-style option card with `2.dp` `#0143B5` outline when selected and `1.dp` hairline-soft when unselected.
 */
@Composable
fun MetaRadioOptionCard(
    selected: Boolean,
    onClick: () -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    badgeText: String? = null,
    badgeTone: BadgeTone = BadgeTone.NEUTRAL,
    enabled: Boolean = true,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    val palette = LocalPalette.current
    val borderColor = if (selected) palette.radioSelected else palette.hairlineSoft
    val borderWidth = if (selected) 2.dp else 1.dp
    val background = when {
        !enabled -> palette.disabledBg
        selected -> palette.primary.copy(alpha = if (palette.dark) 0.14f else 0.04f)
        else -> palette.surface
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clip(MetaShapes.card)
            .background(background, MetaShapes.card)
            .border(borderWidth, borderColor, MetaShapes.card)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = MetaSpace.base, vertical = MetaSpace.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MetaSpace.md),
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(MetaShapes.pill)
                .border(
                    width = if (selected) 6.dp else 1.5.dp,
                    color = when {
                        !enabled -> palette.disabledText
                        selected -> palette.radioSelected
                        else -> palette.inkMuted
                    },
                    shape = MetaShapes.pill,
                )
                .clearAndSetSemantics { },
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MetaSpace.xs),
            ) {
                Text(
                    text = title,
                    style = MetaType.bodyMdBold,
                    color = if (enabled) palette.inkDeep else palette.disabledText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!badgeText.isNullOrBlank()) {
                    MetaBadgeChip(text = badgeText, tone = badgeTone)
                }
            }
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MetaType.bodySm,
                    color = if (enabled) palette.ink2 else palette.disabledText,
                )
            }
        }
        if (trailingContent != null) trailingContent()
    }
}

/** Expandable Meta FAQ / troubleshooting accordion card (`16.dp` radius + hairline border). */
@Composable
fun MetaFaqAccordion(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalPalette.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(MetaShapes.card)
            .background(palette.surface, MetaShapes.card)
            .border(1.dp, palette.hairlineSoft, MetaShapes.card),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 52.dp)
                .clickable(role = Role.Button, onClick = onToggle)
                .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
                .padding(horizontal = MetaSpace.base, vertical = MetaSpace.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MetaSpace.md),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MetaType.bodyMdBold, color = palette.inkDeep)
                if (!subtitle.isNullOrBlank()) {
                    Text(subtitle, style = MetaType.bodySm, color = palette.ink2)
                }
            }
            MetaChevronIcon(color = palette.inkMuted, down = !expanded)
        }
        if (expanded) {
            HorizontalDivider(color = palette.hairlineSoft)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(MetaSpace.base),
                verticalArrangement = Arrangement.spacedBy(MetaSpace.sm),
                content = content,
            )
        }
    }
}

/** Technical specification / diagnostics key-value row with optional caption or status badge. */
@Composable
fun MetaSpecRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    caption: String? = null,
    valueColor: Color? = null,
    badgeText: String? = null,
    badgeTone: BadgeTone = BadgeTone.NEUTRAL,
) {
    val palette = LocalPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 36.dp)
            .padding(vertical = MetaSpace.xxs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MetaSpace.md),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MetaType.bodySm, color = palette.ink)
            if (!caption.isNullOrBlank()) {
                Text(caption, style = MetaType.mono, color = palette.inkMuted)
            }
        }
        Spacer(Modifier.width(MetaSpace.xs))
        if (!badgeText.isNullOrBlank()) {
            MetaBadgeChip(text = badgeText, tone = badgeTone)
        } else {
            Text(
                text = value,
                style = MetaType.bodySmBold,
                color = valueColor ?: palette.inkDeep,
            )
        }
    }
}
