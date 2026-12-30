// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import gg.amshivang.swoop.R
import gg.amshivang.swoop.swoop
import gg.amshivang.swoop.ui.theme.BannerTone
import gg.amshivang.swoop.ui.theme.LocalPalette
import gg.amshivang.swoop.ui.theme.MetaActionRow
import gg.amshivang.swoop.ui.theme.MetaBuyCtaButton
import gg.amshivang.swoop.ui.theme.MetaCheckIcon
import gg.amshivang.swoop.ui.theme.MetaMotion
import gg.amshivang.swoop.ui.theme.MetaPageColumn
import gg.amshivang.swoop.ui.theme.MetaPrimaryButton
import gg.amshivang.swoop.ui.theme.MetaPromoBanner
import gg.amshivang.swoop.ui.theme.MetaRadioOptionCard
import gg.amshivang.swoop.ui.theme.MetaSecondaryButton
import gg.amshivang.swoop.ui.theme.MetaSectionHeader
import gg.amshivang.swoop.ui.theme.MetaSoftCard
import gg.amshivang.swoop.ui.theme.MetaSpace
import gg.amshivang.swoop.ui.theme.MetaSurfaceCard
import gg.amshivang.swoop.ui.theme.MetaTextInput
import gg.amshivang.swoop.ui.theme.MetaTopNavBar
import gg.amshivang.swoop.ui.theme.MetaType
import gg.amshivang.swoop.ui.theme.StepPillTrack

private const val SDK_PAGE = "https://gadgets.muse.ai/settings/sdk-tokens"
private const val SWOOP_PAIR_WIN_URL =
    "https://github.com/amshivang/swoop-android/releases/latest/download/Swoop-Muse-Pair.exe"
private const val SWOOP_PAIR_MAC_URL =
    "https://github.com/amshivang/swoop-android/releases/latest/download/Swoop-Pair-macOS.dmg"
private const val SWOOP_PAIR_WIN_PKG = "Swoop-Muse-Pair.exe"
private const val SWOOP_PAIR_MAC_PKG = "Swoop-Pair-macOS.dmg"

@Composable
fun PairingScreen(onBack: () -> Unit) {
    val palette = LocalPalette.current
    val coordinator = rememberQrScanCoordinator()
    val scanState by coordinator.state.collectAsState()
    var platform by rememberSaveable { mutableStateOf("") }
    var selectedOption by rememberSaveable { mutableStateOf("Windows") }
    var step by rememberSaveable { mutableIntStateOf(0) }

    fun back() {
        if (scanState.busy) return
        when {
            step > 0 -> {
                if (step == 2) coordinator.resetFeedback()
                step--
            }
            platform.isNotEmpty() -> {
                coordinator.resetFeedback()
                platform = ""
            }
            else -> onBack()
        }
    }

    BackHandler { back() }

    MetaPageColumn(scrollable = true, verticalSpacing = MetaSpace.base) {
        if (platform.isEmpty()) {
            MetaTopNavBar(wordmark = stringResource(R.string.pair_title), onBack = ::back)
            MetaSectionHeader(title = stringResource(R.string.qr_choose))
            Column(
                modifier = Modifier.fillMaxWidth().selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(MetaSpace.sm),
            ) {
                MetaRadioOptionCard(
                    selected = selectedOption == "Windows",
                    onClick = {
                        selectedOption = "Windows"
                        platform = "Windows"
                    },
                    title = "Windows",
                    subtitle = stringResource(R.string.qr_method_win_desc),
                )
                MetaRadioOptionCard(
                    selected = selectedOption == "Mac",
                    onClick = {
                        selectedOption = "Mac"
                        platform = "Mac"
                    },
                    title = "Mac",
                    subtitle = stringResource(R.string.qr_method_mac_desc),
                )
            }
            return@MetaPageColumn
        }

        MetaTopNavBar(
            wordmark = stringResource(R.string.pair_title),
            onBack = ::back,
            subtitle = platform,
        ) {
            Text(
                text = stringResource(R.string.qr_step_count, step + 1),
                style = MetaType.mono,
                color = palette.inkMuted,
            )
        }

        StepPillTrack(totalSteps = 3, currentStep = step)

        AnimatedContent(
            targetState = step,
            transitionSpec = {
                val forward = targetState >= initialState
                if (MetaMotion.enabled()) {
                    (fadeIn(tween(MetaMotion.FAST_MS, easing = MetaMotion.SmoothOut)) +
                        slideInHorizontally(tween(MetaMotion.FAST_MS, easing = MetaMotion.SmoothOut)) { if (forward) it / 16 else -it / 16 }) togetherWith
                        (fadeOut(tween(MetaMotion.QUICK_MS)) +
                            slideOutHorizontally(tween(MetaMotion.QUICK_MS)) { if (forward) -it / 16 else it / 16 })
                } else {
                    fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                }
            },
            label = "pair_step",
        ) { currentStep ->
            val stepTitle = when (currentStep) {
                0 -> R.string.qr_step_download
                1 -> R.string.qr_step_link
                else -> R.string.qr_step_scan
            }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(MetaSpace.base),
            ) {
                MetaSectionHeader(title = stringResource(stepTitle))
                when (currentStep) {
                    0 -> {
                        val context = LocalContext.current
                        val isWindows = platform == "Windows"
                        val url = if (isWindows) SWOOP_PAIR_WIN_URL else SWOOP_PAIR_MAC_URL
                        val downloadText = if (isWindows) {
                            stringResource(R.string.qr_download_win, SWOOP_PAIR_WIN_PKG)
                        } else {
                            stringResource(R.string.qr_download_mac, SWOOP_PAIR_MAC_PKG)
                        }
                        var copied by remember(platform) { mutableStateOf(false) }
                        MetaSurfaceCard {
                            Text(downloadText, style = MetaType.bodyMd, color = palette.ink)
                            Text(url, style = MetaType.mono, color = palette.inkMuted)
                            MetaSecondaryButton(
                                text = stringResource(if (copied) R.string.qr_copied else R.string.qr_copy_link),
                                onClick = {
                                    runCatching {
                                        context.getSystemService(ClipboardManager::class.java)
                                            ?.setPrimaryClip(ClipData.newPlainText("Swoop Muse Pair", url))
                                        copied = true
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    1 -> {
                        val context = LocalContext.current
                        var fallback by remember { mutableStateOf(false) }
                        MetaSurfaceCard {
                            Text(stringResource(R.string.qr_link), style = MetaType.bodyMd, color = palette.ink)
                            MetaActionRow(
                                title = stringResource(R.string.pair_sdk_open),
                                onClick = {
                                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(SDK_PAGE))) }
                                        .onFailure { fallback = true }
                                },
                            )
                            if (fallback) Text(SDK_PAGE, style = MetaType.mono, color = palette.inkMuted)
                        }
                    }
                    2 -> ScanPairing(coordinator = coordinator, uiState = scanState, onBack = onBack)
                }
            }
        }

        if (step < 2) {
            MetaBuyCtaButton(
                text = stringResource(R.string.next),
                onClick = { step++ },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun ScanPairing(
    coordinator: QrScanCoordinator,
    uiState: QrScanUiState,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val palette = LocalPalette.current
    val paired by context.swoop.pairing.paired.collectAsState()
    var pastedJson by rememberSaveable { mutableStateOf("") }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) coordinator.submitImageUri(context, uri)
    }

    if (uiState.verifiedVmName != null) {
        MetaSoftCard {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MetaSpace.xs),
            ) {
                MetaCheckIcon(color = palette.primary, size = 18.dp)
                Text(
                    text = uiState.statusMessage ?: stringResource(R.string.pair_ok, uiState.verifiedVmName),
                    style = MetaType.bodyMdBold,
                    color = palette.inkDeep,
                )
            }
        }
        MetaBuyCtaButton(
            text = stringResource(R.string.next),
            onClick = {
                coordinator.resetFeedback()
                onBack()
            },
            modifier = Modifier.fillMaxWidth(),
        )
        return
    }

    if (paired && !uiState.busy && !uiState.isError) {
        MetaSoftCard {
            Text(stringResource(R.string.mac_existing), style = MetaType.bodyMd, color = palette.ink)
        }
        MetaBuyCtaButton(
            text = stringResource(R.string.next),
            onClick = onBack,
            modifier = Modifier.fillMaxWidth(),
        )
        return
    }

    MetaSurfaceCard {
        Text(stringResource(R.string.qr_scan_body), style = MetaType.bodyMd, color = palette.ink)
        Text(stringResource(R.string.qr_private), style = MetaType.caption, color = palette.ink2)
    }

    if (uiState.gmsFallbackNotice) {
        MetaPromoBanner(
            text = stringResource(R.string.qr_gms_fallback_notice),
            tone = BannerTone.INFO,
        )
    }

    uiState.statusMessage?.let { msg ->
        MetaPromoBanner(
            text = msg,
            tone = if (uiState.isError) BannerTone.DARK else BannerTone.INFO,
        )
    }

    MetaBuyCtaButton(
        text = stringResource(R.string.qr_scan),
        onClick = { coordinator.startGmsScan(activity, context) },
        enabled = !uiState.busy,
        modifier = Modifier.fillMaxWidth(),
    )

    MetaSecondaryButton(
        text = stringResource(if (uiState.useCameraX) R.string.qr_camerax_close else R.string.qr_camerax_scan),
        onClick = { if (uiState.useCameraX) coordinator.closeCameraX() else coordinator.openCameraX() },
        enabled = !uiState.busy,
        modifier = Modifier.fillMaxWidth(),
    )

    if (uiState.useCameraX) {
        QrCameraScanner(
            enabled = !uiState.busy,
            onScanned = { coordinator.submitRawQr(context, it) },
            onClose = { coordinator.closeCameraX() },
        )
    }

    MetaSurfaceCard {
        Text(stringResource(R.string.qr_alt_methods_title), style = MetaType.bodyMdBold, color = palette.inkDeep)
        MetaSecondaryButton(
            text = stringResource(R.string.qr_pick_image),
            onClick = { imagePicker.launch(arrayOf("image/*")) },
            enabled = !uiState.busy,
            modifier = Modifier.fillMaxWidth(),
        )
        MetaTextInput(
            value = pastedJson,
            onValueChange = { pastedJson = it },
            label = stringResource(R.string.qr_paste_label),
            placeholder = stringResource(R.string.qr_paste_hint),
            singleLine = false,
            minLines = 2,
            maxLines = 4,
            enabled = !uiState.busy,
            isError = uiState.isError,
        )
        MetaPrimaryButton(
            text = stringResource(R.string.qr_paste_submit),
            onClick = { coordinator.submitRawQr(context, pastedJson) },
            enabled = !uiState.busy,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
