// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import gg.amshivang.swoop.R

/**
 * Clean Meta top navigation bar. Shows the Swoop infinity monogram beside [wordmark] when on top-level screens,
 * or a circular 44 dp back button + heading title when [onBack] is provided.
 */
@Composable
fun MetaTopNavBar(
    wordmark: String = "Swoop",
    onBack: (() -> Unit)? = null,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val palette = LocalPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MetaSpace.md),
    ) {
        if (onBack != null) {
            MetaCircularIconButton(
                onClick = onBack,
                contentDescription = stringResource(R.string.back),
                filled = true,
            ) {
                MetaBackIcon(palette.inkDeep)
            }
        } else {
            Image(
                painter = painterResource(R.drawable.ic_swoop_mark),
                contentDescription = null,
                colorFilter = ColorFilter.tint(palette.primary),
                modifier = Modifier.size(26.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = wordmark,
                style = if (onBack != null) MetaType.headingSm else MetaType.subtitleLg,
                color = palette.inkDeep,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = if (onBack != null) Modifier.semantics { heading() } else Modifier,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MetaType.caption,
                    color = palette.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MetaSpace.xs),
            content = actions,
        )
    }
}

enum class BannerTone { DARK, INFO, WARNING, CRITICAL, SUCCESS }

/**
 * Meta notification/promo strip banner with optional primary action pill and 44 dp dismiss target.
 */
@Composable
fun MetaPromoBanner(
    text: String,
    tone: BannerTone = BannerTone.DARK,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    title: String? = null,
) {
    val palette = LocalPalette.current
    val (bg, fg, border) = when (tone) {
        BannerTone.DARK -> Triple(palette.heroFrame, Color.White, palette.heroBorder)
        BannerTone.INFO -> Triple(palette.surfaceSoft, palette.inkDeep, palette.hairlineSoft)
        BannerTone.WARNING -> Triple(
            palette.warningBg,
            if (palette.dark) Color(0xFFFFE200) else MetaColors.InkDeep,
            if (palette.dark) Color(0xFF6B5900) else Color.Transparent,
        )
        BannerTone.CRITICAL -> Triple(palette.critical, Color.White, Color.Transparent)
        BannerTone.SUCCESS -> Triple(MetaColors.SuccessAccessible, Color.White, Color.Transparent)
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(MetaShapes.card)
            .background(bg, MetaShapes.card)
            .then(if (border != Color.Transparent) Modifier.border(1.dp, border, MetaShapes.card) else Modifier)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .padding(horizontal = MetaSpace.base, vertical = MetaSpace.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MetaSpace.md),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (!title.isNullOrBlank()) {
                Text(title, style = MetaType.bodySmBold, color = fg)
            }
            Text(text, style = MetaType.bodySm, color = fg.copy(alpha = 0.92f), maxLines = 4, overflow = TextOverflow.Ellipsis)
        }
        if (actionLabel != null && onAction != null) {
            val pillBg = if (tone == BannerTone.INFO) palette.inkButton else Color.White
            val pillFg = if (tone == BannerTone.INFO) palette.onInkButton else MetaColors.InkDeep
            Box(
                modifier = Modifier
                    .defaultMinSize(minHeight = 44.dp)
                    .clip(MetaShapes.pill)
                    .background(pillBg, MetaShapes.pill)
                    .clickable(role = Role.Button, onClick = onAction)
                    .padding(horizontal = MetaSpace.base, vertical = MetaSpace.xs),
                contentAlignment = Alignment.Center,
            ) {
                Text(actionLabel, style = MetaType.captionBold, color = pillFg, maxLines = 1)
            }
        }
        if (onDismiss != null) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(MetaShapes.pill)
                    .clickable(
                        role = Role.Button,
                        onClickLabel = stringResource(R.string.home_banner_close),
                        onClick = onDismiss,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                MetaCloseIcon(fg)
            }
        }
    }
}

/**
 * Rounded 100 dp pill segmented tab bar on a `#F1F4F7` soft track.
 */
@Composable
fun MetaPillTabRow(
    tabs: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val scrollable = tabs.size > 3
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(MetaShapes.pill)
            .background(palette.surfaceSoft, MetaShapes.pill)
            .border(1.dp, palette.hairlineSoft, MetaShapes.pill)
            .then(if (scrollable) Modifier.horizontalScroll(rememberScrollState()) else Modifier)
            .padding(MetaSpace.xxs)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(MetaSpace.xxs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEachIndexed { index, label ->
            val active = index == selected
            val bg by animateColorAsState(
                targetValue = if (active) palette.inkButton else Color.Transparent,
                animationSpec = tween(
                    durationMillis = if (MetaMotion.enabled()) MetaMotion.FAST_MS else 0,
                    easing = MetaMotion.SmoothOut,
                ),
                label = "tab_bg",
            )
            val fg by animateColorAsState(
                targetValue = if (active) palette.onInkButton else palette.ink2,
                animationSpec = tween(
                    durationMillis = if (MetaMotion.enabled()) MetaMotion.FAST_MS else 0,
                    easing = MetaMotion.SmoothOut,
                ),
                label = "tab_fg",
            )
            Box(
                modifier = Modifier
                    .then(if (scrollable) Modifier else Modifier.weight(1f))
                    .defaultMinSize(minHeight = 44.dp)
                    .clip(MetaShapes.pill)
                    .background(bg, MetaShapes.pill)
                    .selectable(selected = active, role = Role.Tab, onClick = { onSelect(index) })
                    .padding(horizontal = if (scrollable) MetaSpace.base else MetaSpace.sm),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = MetaType.bodySmBold,
                    color = fg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Centered single-column page layout on the stark Meta canvas (`#FFFFFF` light / `#0A1317` dark).
 */
@Composable
fun MetaPageColumn(
    modifier: Modifier = Modifier,
    scrollable: Boolean = true,
    maxWidth: Dp = 560.dp,
    horizontalPadding: Dp = MetaSpace.base,
    verticalSpacing: Dp = MetaSpace.base,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalPalette.current
    val outerScroll = if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.canvas)
            .then(outerScroll),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = maxWidth)
                .fillMaxWidth()
                .then(if (scrollable) Modifier else Modifier.fillMaxSize())
                .padding(horizontal = horizontalPadding, vertical = MetaSpace.base)
                .padding(bottom = if (scrollable) MetaSpace.xxl else MetaSpace.base),
            verticalArrangement = Arrangement.spacedBy(verticalSpacing),
            content = content,
        )
    }
}

/**
 * Slim continuous progress hairline for onboarding and guided pairing flows ([currentStep] is 0-indexed).
 */
@Composable
fun StepPillTrack(
    totalSteps: Int,
    currentStep: Int,
    modifier: Modifier = Modifier,
    label: String? = null,
) {
    if (totalSteps <= 0) return
    val palette = LocalPalette.current
    val active = currentStep.coerceIn(0, totalSteps - 1)
    val targetFraction = (active + 1).toFloat() / totalSteps.toFloat()
    val progress by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = tween(
            durationMillis = if (MetaMotion.enabled()) MetaMotion.FAST_MS else 0,
            easing = MetaMotion.SmoothOut,
        ),
        label = "step_progress",
    )
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(MetaSpace.xs)) {
        if (!label.isNullOrBlank()) {
            Text(
                text = label,
                style = MetaType.captionBold,
                color = palette.inkMuted,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(MetaShapes.pill)
                .background(palette.hairlineSoft, MetaShapes.pill),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress)
                    .fillMaxHeight()
                    .clip(MetaShapes.pill)
                    .background(palette.inkDeep, MetaShapes.pill),
            )
        }
    }
}

/**
 * Editorial section header with optional muted overline and semantic heading marker.
 */
@Composable
fun MetaSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    overline: String? = null,
) {
    val palette = LocalPalette.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = MetaSpace.xs)
            .semantics { heading() },
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (!overline.isNullOrBlank()) {
            Text(overline, style = MetaType.captionBold, color = palette.inkMuted)
        }
        Text(title, style = MetaType.headingSm, color = palette.inkDeep)
    }
}
