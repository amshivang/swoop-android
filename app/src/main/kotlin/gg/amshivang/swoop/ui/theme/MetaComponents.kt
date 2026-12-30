// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Black pill marketing/primary CTA (`#000000` in Light, high-contrast `#FFFFFF` in Dark). */
@Composable
fun MetaPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    val palette = LocalPalette.current
    MetaPillButtonCore(
        text = text,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        background = palette.inkButton,
        pressedBackground = palette.ink2,
        contentColor = palette.onInkButton,
        borderWidth = 0.dp,
        borderColor = Color.Transparent,
        leadingIcon = leadingIcon,
    )
}

/** Meta cobalt blue in-product action CTA (`#0064E0`). */
@Composable
fun MetaBuyCtaButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    val palette = LocalPalette.current
    MetaPillButtonCore(
        text = text,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        background = palette.primary,
        pressedBackground = palette.primaryDeep,
        contentColor = palette.onPrimary,
        borderWidth = 0.dp,
        borderColor = Color.Transparent,
        leadingIcon = leadingIcon,
    )
}

/** Critical action pill button (`#E41E3F`). */
@Composable
fun MetaDestructiveButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    val palette = LocalPalette.current
    MetaPillButtonCore(
        text = text,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        background = palette.critical,
        pressedBackground = palette.criticalStrong,
        contentColor = Color.White,
        borderWidth = 0.dp,
        borderColor = Color.Transparent,
        leadingIcon = leadingIcon,
    )
}

/** High-contrast `2.dp` outlined secondary pill button (`#0A1317` outline in Light). */
@Composable
fun MetaSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    val palette = LocalPalette.current
    MetaPillButtonCore(
        text = text,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        background = Color.Transparent,
        pressedBackground = palette.surfaceSoft,
        contentColor = palette.inkDeep,
        borderWidth = 2.dp,
        borderColor = if (enabled) palette.inkDeep else palette.hairline,
        leadingIcon = leadingIcon,
    )
}

/** Minimal borderless pill text button for tertiary actions and inline links. */
@Composable
fun MetaGhostButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    color: Color? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    val palette = LocalPalette.current
    MetaPillButtonCore(
        text = text,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        background = Color.Transparent,
        pressedBackground = palette.surfaceSoft,
        contentColor = color ?: palette.primary,
        borderWidth = 0.dp,
        borderColor = Color.Transparent,
        minHeight = 44.dp,
        leadingIcon = leadingIcon,
    )
}

@Composable
private fun MetaPillButtonCore(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    background: Color,
    pressedBackground: Color,
    contentColor: Color,
    borderWidth: Dp,
    borderColor: Color,
    minHeight: Dp = 48.dp,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    val palette = LocalPalette.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val fill = when {
        !enabled && borderWidth == 0.dp && background != Color.Transparent -> palette.disabledBg
        !enabled -> Color.Transparent
        pressed -> pressedBackground
        else -> background
    }
    val fg = if (enabled) contentColor else palette.disabledText
    Row(
        modifier = modifier
            .defaultMinSize(minWidth = 44.dp, minHeight = minHeight)
            .clip(MetaShapes.pill)
            .background(fill, MetaShapes.pill)
            .then(if (borderWidth > 0.dp) Modifier.border(borderWidth, borderColor, MetaShapes.pill) else Modifier)
            .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = MetaSpace.lg, vertical = MetaSpace.md),
        horizontalArrangement = Arrangement.spacedBy(MetaSpace.xs, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingIcon != null) leadingIcon()
        Text(
            text = text,
            style = MetaType.buttonMd,
            color = fg,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Circular 44 dp touch-target icon button. */
@Composable
fun MetaCircularIconButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    filled: Boolean = false,
    icon: @Composable () -> Unit,
) {
    val palette = LocalPalette.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val bg = when {
        !enabled -> palette.disabledBg
        pressed -> palette.hairlineSoft
        filled -> palette.surfaceSoft
        else -> palette.canvas
    }
    Box(
        modifier = modifier
            .size(44.dp)
            .clip(MetaShapes.pill)
            .background(bg, MetaShapes.pill)
            .border(1.dp, palette.hairlineSoft, MetaShapes.pill)
            .clickable(
                interactionSource = source,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClickLabel = contentDescription,
                onClick = onClick,
            )
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        icon()
    }
}

enum class BadgeTone { SUCCESS, ATTENTION, WARNING, CRITICAL, OCULUS, NEUTRAL }

/** Pill badge chip (`100.dp` radius) for status and capability indicators. */
@Composable
fun MetaBadgeChip(
    text: String,
    tone: BadgeTone,
    modifier: Modifier = Modifier,
    onDark: Boolean = false,
) {
    val palette = LocalPalette.current
    val darkSurface = onDark || palette.dark
    val (bg, dot, fg) = when (tone) {
        BadgeTone.SUCCESS -> Triple(
            MetaColors.Success.copy(alpha = if (darkSurface) 0.22f else 0.14f),
            MetaColors.Success,
            if (darkSurface) Color(0xFF7BE894) else Color(0xFF1A6D2F),
        )
        BadgeTone.ATTENTION -> Triple(
            MetaColors.Attention.copy(alpha = if (darkSurface) 0.22f else 0.16f),
            MetaColors.Attention,
            if (darkSurface) Color(0xFFFFCF66) else Color(0xFF7A5200),
        )
        BadgeTone.WARNING -> Triple(
            if (darkSurface) Color(0xFF3A3000) else MetaColors.WarningBg,
            MetaColors.Warning,
            if (darkSurface) Color(0xFFFFE200) else MetaColors.InkDeep,
        )
        BadgeTone.CRITICAL -> Triple(
            MetaColors.Critical.copy(alpha = if (darkSurface) 0.24f else 0.13f),
            MetaColors.Critical,
            if (darkSurface) Color(0xFFFF8598) else Color(0xFFB3122C),
        )
        BadgeTone.OCULUS -> Triple(
            MetaColors.OculusPurple.copy(alpha = if (darkSurface) 0.24f else 0.13f),
            MetaColors.OculusPurple,
            if (darkSurface) Color(0xFFE59EFF) else Color(0xFF7A12A1),
        )
        BadgeTone.NEUTRAL -> Triple(
            if (darkSurface) Color.White.copy(alpha = 0.12f) else palette.surfaceSoft,
            if (darkSurface) Color.White.copy(alpha = 0.72f) else palette.inkMuted,
            if (darkSurface) Color.White else palette.ink2,
        )
    }
    Row(
        modifier = modifier
            .clip(MetaShapes.pill)
            .background(bg, MetaShapes.pill)
            .padding(horizontal = MetaSpace.sm, vertical = MetaSpace.xxs + 1.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(MetaShapes.pill)
                .background(dot, MetaShapes.pill)
                .clearAndSetSemantics { },
        )
        Text(text = text, style = MetaType.captionBold, color = fg, maxLines = 1)
    }
}

/**
 * Meta geometric text field with `8.dp` rounding, `44.dp` minimum touch height, and explicit error/helper states.
 */
@Composable
fun MetaTextInput(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else 6,
    enabled: Boolean = true,
    isError: Boolean = false,
    helperText: String? = null,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    val palette = LocalPalette.current
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val borderColor = when {
        isError -> palette.critical
        focused -> palette.primary
        else -> palette.hairline
    }
    val borderWidth = if (isError || focused) 2.dp else 1.dp
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(MetaSpace.xxs + 2.dp)) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { if (isError) error(helperText ?: label) },
            enabled = enabled,
            singleLine = singleLine,
            minLines = if (singleLine) 1 else minLines,
            maxLines = if (singleLine) 1 else maxLines,
            textStyle = MetaType.bodyMd.copy(color = if (enabled) palette.ink else palette.disabledText),
            cursorBrush = SolidColor(palette.primary),
            visualTransformation = visualTransformation,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            interactionSource = source,
            decorationBox = { innerTextField ->
                Column(verticalArrangement = Arrangement.spacedBy(MetaSpace.xxs + 2.dp)) {
                    Text(
                        text = label,
                        style = MetaType.bodySmBold,
                        color = if (isError) palette.critical else palette.ink,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 44.dp)
                            .clip(MetaShapes.input)
                            .background(if (enabled) palette.canvas else palette.disabledBg, MetaShapes.input)
                            .border(borderWidth, borderColor, MetaShapes.input)
                            .padding(horizontal = MetaSpace.md, vertical = MetaSpace.sm),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(MetaSpace.xs),
                    ) {
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (value.isEmpty() && !placeholder.isNullOrBlank()) {
                                Text(placeholder, style = MetaType.bodyMd, color = palette.inkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            innerTextField()
                        }
                        if (trailingContent != null) trailingContent()
                    }
                }
            },
        )
        if (!helperText.isNullOrBlank()) {
            Text(
                text = helperText,
                style = MetaType.caption,
                color = if (isError) palette.critical else palette.ink2,
            )
        }
    }
}

/** Pill-shaped `#F1F4F7` search field (`100.dp` radius, `44.dp` minimum height). */
@Composable
fun MetaSearchPill(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    clearContentDescription: String = "Clear",
) {
    val palette = LocalPalette.current
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        textStyle = MetaType.bodyMd.copy(color = palette.ink),
        cursorBrush = SolidColor(palette.primary),
        interactionSource = source,
        decorationBox = { innerTextField ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 44.dp)
                    .clip(MetaShapes.pill)
                    .background(palette.surfaceSoft, MetaShapes.pill)
                    .border(
                        width = if (focused) 1.5.dp else 1.dp,
                        color = if (focused) palette.primary else palette.hairlineSoft,
                        shape = MetaShapes.pill,
                    )
                    .padding(start = MetaSpace.base, end = MetaSpace.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MetaSpace.xs),
            ) {
                MetaSearchIcon(palette.inkMuted)
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        Text(placeholder, style = MetaType.bodyMd, color = palette.inkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    innerTextField()
                }
                if (value.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(MetaShapes.pill)
                            .clickable(
                                role = Role.Button,
                                onClickLabel = clearContentDescription,
                                onClick = { onValueChange("") },
                            )
                            .semantics { contentDescription = clearContentDescription },
                        contentAlignment = Alignment.Center,
                    ) {
                        MetaCloseIcon(palette.inkMuted)
                    }
                }
            }
        },
    )
}

/** Interactive navigation or external-launch list row (`48.dp` min height). */
@Composable
fun MetaActionRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    outward: Boolean = true,
    enabled: Boolean = true,
) {
    val palette = LocalPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(MetaShapes.input)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(vertical = MetaSpace.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MetaSpace.md),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MetaType.bodyMdBold,
                color = if (enabled) palette.inkDeep else palette.disabledText,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MetaType.bodySm, color = palette.ink2)
            }
        }
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(MetaShapes.pill)
                .background(palette.surfaceSoft, MetaShapes.pill)
                .clearAndSetSemantics { },
            contentAlignment = Alignment.Center,
        ) {
            val iconColor = if (enabled) palette.inkDeep else palette.disabledText
            if (outward) MetaExternalArrowIcon(iconColor) else MetaRightChevronIcon(iconColor)
        }
    }
}

/** Compact status line with indicator dot, label, right-aligned state value, and optional technical detail. */
@Composable
fun MetaStatusRow(
    label: String,
    ok: Boolean,
    value: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    stateDescriptionText: String = value,
) {
    val palette = LocalPalette.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { stateDescription = stateDescriptionText },
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 32.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MetaSpace.sm),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(MetaShapes.pill)
                    .background(if (ok) palette.success else palette.hairline, MetaShapes.pill)
                    .clearAndSetSemantics { },
            )
            Text(label, style = MetaType.bodyMd, color = palette.ink, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(MetaSpace.xs))
            Text(
                text = value,
                style = MetaType.bodySmBold,
                color = if (ok) palette.success else palette.ink2,
            )
        }
        if (!detail.isNullOrBlank()) {
            Text(
                text = detail,
                style = MetaType.mono,
                color = palette.inkMuted,
                modifier = Modifier.padding(start = 18.dp),
            )
        }
    }
}

/** Meta-styled toggle switch row (`48.dp` minimum height, merged semantics). */
@Composable
fun MetaSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true,
) {
    val palette = LocalPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(MetaShapes.input)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(vertical = MetaSpace.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MetaSpace.md),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MetaType.bodyMd, color = if (enabled) palette.ink else palette.disabledText)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MetaType.bodySm, color = palette.ink2)
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = palette.primary,
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = palette.hairline,
                uncheckedBorderColor = Color.Transparent,
            ),
        )
    }
}

/** Meta-styled checkbox row (`48.dp` minimum height) for privacy/app selection lists. */
@Composable
fun MetaCheckboxRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true,
) {
    val palette = LocalPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(MetaShapes.input)
            .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onCheckedChange)
            .padding(vertical = MetaSpace.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MetaSpace.md),
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled,
            colors = CheckboxDefaults.colors(
                checkedColor = palette.primary,
                checkmarkColor = Color.White,
                uncheckedColor = palette.inkMuted,
            ),
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MetaType.bodyMd, color = if (enabled) palette.ink else palette.disabledText)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MetaType.caption, color = palette.inkMuted)
            }
        }
    }
}
