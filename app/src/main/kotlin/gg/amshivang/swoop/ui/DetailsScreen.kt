// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import gg.amshivang.swoop.AppStatus
import gg.amshivang.swoop.BuildConfig
import gg.amshivang.swoop.R
import gg.amshivang.swoop.a11y.AppLauncher
import gg.amshivang.swoop.a11y.DisplayInfo
import gg.amshivang.swoop.avatar.MusePixel
import gg.amshivang.swoop.core.command.LauncherApp
import gg.amshivang.swoop.cue.Notifications
import gg.amshivang.swoop.link.MuseLinkService
import gg.amshivang.swoop.swoop
import gg.amshivang.swoop.ui.theme.BadgeTone
import gg.amshivang.swoop.ui.theme.LocalPalette
import gg.amshivang.swoop.ui.theme.MetaActionRow
import gg.amshivang.swoop.ui.theme.MetaBadgeChip
import gg.amshivang.swoop.ui.theme.MetaBuyCtaButton
import gg.amshivang.swoop.ui.theme.MetaCheckboxRow
import gg.amshivang.swoop.ui.theme.MetaDestructiveButton
import gg.amshivang.swoop.ui.theme.MetaPillTabRow
import gg.amshivang.swoop.ui.theme.MetaSearchPill
import gg.amshivang.swoop.ui.theme.MetaSecondaryButton
import gg.amshivang.swoop.ui.theme.MetaSectionHeader
import gg.amshivang.swoop.ui.theme.MetaSoftCard
import gg.amshivang.swoop.ui.theme.MetaSpace
import gg.amshivang.swoop.ui.theme.MetaSpecRow
import gg.amshivang.swoop.ui.theme.MetaStatusRow
import gg.amshivang.swoop.ui.theme.MetaSurfaceCard
import gg.amshivang.swoop.ui.theme.MetaSwitchRow
import gg.amshivang.swoop.ui.theme.MetaTextInput
import gg.amshivang.swoop.ui.theme.MetaTopNavBar
import gg.amshivang.swoop.ui.theme.MetaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
fun DetailsScreen(setup: SetupState, onBack: () -> Unit, onPair: () -> Unit, onSetup: () -> Unit) {
    val context = LocalContext.current
    val app = context.swoop
    val palette = LocalPalette.current

    val link by app.status.link.collectAsState()
    val trace by app.status.trace.entries.collectAsState()
    val heard by app.status.heard.collectAsState()
    val reply by app.status.reply.collectAsState()
    val hasTurn = heard.isNotBlank() || reply.isNotBlank()

    val policy by app.prefs.policy.collectAsState()
    val speakReplies by app.prefs.speakReplies.collectAsState()
    val showAvatar by app.prefs.showAvatar.collectAsState()
    val running by MuseLinkService.running.collectAsState()

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var confirmForget by remember { mutableStateOf(false) }
    var newChatConfirmed by remember { mutableStateOf(false) }

    // Diagnostics interactive self-test state (Direction #2).
    var selfTestTaps by rememberSaveable { mutableIntStateOf(0) }
    var selfTestInput by rememberSaveable { mutableStateOf("") }

    // Async-loaded installed apps list on Dispatchers.IO (#25).
    var installedApps by remember { mutableStateOf<List<LauncherApp>?>(null) }
    var appQuery by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(context) {
        installedApps = withContext(Dispatchers.IO) {
            AppLauncher(context).apps()
                .filter { it.packageName != context.packageName }
                .sortedBy { it.label.lowercase() }
        }
    }

    val filteredApps = remember(installedApps, appQuery) {
        val list = installedApps ?: return@remember emptyList()
        val q = appQuery.trim().lowercase()
        if (q.isEmpty()) list else list.filter {
            it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
        }
    }

    val displaySummary = remember(context) {
        runCatching {
            val info = DisplayInfo(context)
            val dp = info.sizeDp()
            val density = info.density()
            dp.x.roundToInt() to (dp.y.roundToInt() to density)
        }.getOrNull()
    }

    if (confirmForget) {
        AlertDialog(
            onDismissRequest = { confirmForget = false },
            text = { Text(stringResource(R.string.details_confirm_forget), style = MetaType.bodyMd) },
            confirmButton = {
                MetaDestructiveButton(
                    text = stringResource(R.string.details_forget),
                    onClick = {
                        confirmForget = false
                        app.pairing.clear()
                        app.restartLink()
                    },
                )
            },
            dismissButton = {
                MetaSecondaryButton(
                    text = stringResource(R.string.details_keep),
                    onClick = { confirmForget = false },
                )
            },
        )
    }

    Box(
        modifier = Modifier.fillMaxSize().background(palette.canvas),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxSize()
                .padding(horizontal = MetaSpace.base),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = MetaSpace.base, bottom = MetaSpace.sm),
                verticalArrangement = Arrangement.spacedBy(MetaSpace.md),
            ) {
                MetaTopNavBar(wordmark = stringResource(R.string.details_title), onBack = onBack)
                MetaPillTabRow(
                    tabs = listOf(
                        stringResource(R.string.details_tab_overview),
                        stringResource(R.string.details_tab_diagnostics),
                        stringResource(R.string.details_tab_privacy),
                    ),
                    selected = selectedTab,
                    onSelect = { selectedTab = it },
                )
            }

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(top = MetaSpace.xs, bottom = MetaSpace.xxl),
                verticalArrangement = Arrangement.spacedBy(MetaSpace.base),
            ) {
                when (selectedTab) {
                    0 -> {
                        item {
                            val (linkBadgeText, linkBadgeTone) = when {
                                policy.paused -> R.string.home_badge_paused to BadgeTone.WARNING
                                link is AppStatus.Link.Ready -> R.string.home_badge_ready to BadgeTone.SUCCESS
                                link is AppStatus.Link.PairAgain -> R.string.home_badge_pairing to BadgeTone.CRITICAL
                                link is AppStatus.Link.Retrying -> R.string.home_badge_connecting to BadgeTone.ATTENTION
                                link is AppStatus.Link.Connecting -> R.string.home_badge_connecting to BadgeTone.ATTENTION
                                else -> R.string.home_badge_offline to BadgeTone.NEUTRAL
                            }
                            MetaSurfaceCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(stringResource(R.string.details_link), style = MetaType.headingSm, color = palette.inkDeep)
                                    MetaBadgeChip(text = stringResource(linkBadgeText), tone = linkBadgeTone)
                                }
                                Text(
                                    text = stringResource(if (policy.paused) R.string.link_paused else Notifications.linkText(link)),
                                    style = MetaType.bodyMdBold,
                                    color = palette.ink,
                                )
                                (link as? AppStatus.Link.Retrying)?.let {
                                    Text(stringResource(R.string.link_retrying_reason, it.reason), style = MetaType.bodySm, color = palette.inkMuted)
                                }
                                MetaSwitchRow(
                                    title = stringResource(R.string.home_running),
                                    checked = running,
                                    onCheckedChange = { on ->
                                        when {
                                            !on -> MuseLinkService.quit(context)
                                            !setup.essentials -> onSetup()
                                            else -> MuseLinkService.start(context, withMicrophone = setup.microphone)
                                        }
                                    },
                                )
                                MetaSwitchRow(
                                    title = stringResource(R.string.home_pause),
                                    checked = policy.paused,
                                    onCheckedChange = app.prefs::setPaused,
                                )
                                MetaSwitchRow(
                                    title = stringResource(R.string.details_speak_replies),
                                    subtitle = stringResource(R.string.details_speak_replies_body),
                                    checked = speakReplies,
                                    onCheckedChange = app.prefs::setSpeakReplies,
                                )
                                MetaSwitchRow(
                                    title = stringResource(R.string.details_floating_avatar),
                                    checked = showAvatar,
                                    onCheckedChange = app.prefs::setAvatar,
                                )
                                MetaSecondaryButton(
                                    text = stringResource(R.string.details_new_chat),
                                    onClick = {
                                        app.prefs.resetVoiceChat()
                                        newChatConfirmed = true
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                if (newChatConfirmed) {
                                    MetaBadgeChip(
                                        text = stringResource(R.string.details_new_chat_done),
                                        tone = BadgeTone.SUCCESS,
                                    )
                                }
                            }
                        }

                        item {
                            MetaSurfaceCard {
                                MetaSectionHeader(title = stringResource(R.string.details_setup))
                                SetupLamp(R.string.setup_accessibility, setup.accessibility)
                                SetupLamp(R.string.setup_mic, setup.microphone)
                                SetupLamp(R.string.setup_notifications, setup.notifications)
                                SetupLamp(R.string.setup_battery, setup.battery)
                                SetupLamp(R.string.setup_pairing, setup.paired)
                                MetaActionRow(stringResource(R.string.home_setup), onSetup, outward = false)
                                MetaActionRow(stringResource(R.string.pair_title), if (setup.agreed) onPair else onSetup, outward = false)
                                if (setup.paired) {
                                    MetaDestructiveButton(
                                        text = stringResource(R.string.details_forget),
                                        onClick = { confirmForget = true },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }

                        if (hasTurn) {
                            item {
                                MetaSoftCard {
                                    MetaSectionHeader(title = stringResource(R.string.details_last_turn))
                                    if (heard.isNotBlank()) Text(stringResource(R.string.home_you, heard), style = MetaType.bodyMd)
                                    if (reply.isNotBlank()) Text(stringResource(R.string.home_muse, reply), style = MetaType.bodyMd)
                                }
                            }
                        }

                        item {
                            Text(
                                text = stringResource(R.string.details_version, BuildConfig.VERSION_NAME),
                                style = MetaType.caption,
                                color = palette.inkMuted,
                                modifier = Modifier.padding(top = MetaSpace.xs),
                            )
                        }
                    }

                    1 -> {
                        item {
                            MetaSurfaceCard {
                                MetaSectionHeader(title = stringResource(R.string.diag_capabilities_title))
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(MetaSpace.sm)) {
                                    CapabilityTile(
                                        label = stringResource(R.string.diag_cap_a11y),
                                        ready = setup.accessibility,
                                        status = stringResource(if (setup.accessibility) R.string.diag_cap_ready else R.string.diag_cap_unavailable),
                                        modifier = Modifier.weight(1f),
                                    )
                                    val shotsReady = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && setup.accessibility
                                    val shotsLabel = when {
                                        Build.VERSION.SDK_INT < Build.VERSION_CODES.R -> stringResource(R.string.diag_cap_api_need, 11)
                                        shotsReady -> stringResource(R.string.diag_cap_ready)
                                        else -> stringResource(R.string.diag_cap_unavailable)
                                    }
                                    CapabilityTile(
                                        label = stringResource(R.string.diag_cap_screenshots),
                                        ready = shotsReady,
                                        status = shotsLabel,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(MetaSpace.sm)) {
                                    val imeReady = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && setup.accessibility
                                    val imeLabel = when {
                                        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU -> stringResource(R.string.diag_cap_api_need, 13)
                                        imeReady -> stringResource(R.string.diag_cap_ready)
                                        else -> stringResource(R.string.diag_cap_unavailable)
                                    }
                                    CapabilityTile(
                                        label = stringResource(R.string.diag_cap_ime),
                                        ready = imeReady,
                                        status = imeLabel,
                                        modifier = Modifier.weight(1f),
                                    )
                                    CapabilityTile(
                                        label = stringResource(R.string.diag_cap_avatar),
                                        ready = MusePixel.available,
                                        status = stringResource(R.string.diag_cap_pure_kotlin),
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                displaySummary?.let { (wDp, rest) ->
                                    val (hDp, density) = rest
                                    MetaSpecRow(
                                        label = stringResource(R.string.diag_cap_display),
                                        value = stringResource(R.string.diag_cap_display_value, wDp, hDp, density),
                                    )
                                }
                            }
                        }

                        item {
                            MetaSurfaceCard {
                                MetaSectionHeader(title = stringResource(R.string.diag_selftest_title))
                                Text(stringResource(R.string.diag_selftest_body), style = MetaType.bodySm, color = palette.ink2)
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(MetaSpace.sm)) {
                                    MetaBuyCtaButton(
                                        text = stringResource(R.string.diag_selftest_button, selfTestTaps),
                                        onClick = { selfTestTaps++ },
                                        modifier = Modifier.weight(1f),
                                    )
                                    MetaSecondaryButton(
                                        text = stringResource(R.string.diag_selftest_reset),
                                        onClick = {
                                            selfTestTaps = 0
                                            selfTestInput = ""
                                        },
                                    )
                                }
                                MetaTextInput(
                                    value = selfTestInput,
                                    onValueChange = { selfTestInput = it },
                                    label = stringResource(R.string.diag_selftest_input_label),
                                    placeholder = stringResource(R.string.diag_selftest_input_hint),
                                )
                            }
                        }

                        item {
                            MetaSectionHeader(title = stringResource(R.string.details_commands))
                            if (trace.isEmpty()) {
                                MetaSoftCard {
                                    Text(stringResource(R.string.details_no_commands), style = MetaType.bodySm, color = palette.inkMuted)
                                }
                            }
                        }
                        items(trace) { entry ->
                            MetaSurfaceCard {
                                MetaSpecRow(
                                    label = entry.command,
                                    value = "${entry.durationMs} ms",
                                    caption = stringResource(R.string.details_command_line, entry.command, entry.code, entry.durationMs),
                                    badgeText = if (entry.ok) "OK" else entry.code,
                                    badgeTone = if (entry.ok) BadgeTone.SUCCESS else BadgeTone.CRITICAL,
                                )
                            }
                        }
                    }

                    else -> {
                        item {
                            MetaSectionHeader(title = stringResource(R.string.details_blocked))
                            Text(stringResource(R.string.details_blocked_body), style = MetaType.bodySm, color = palette.ink2)
                        }
                        item {
                            MetaSearchPill(
                                value = appQuery,
                                onValueChange = { appQuery = it },
                                placeholder = stringResource(R.string.details_search_apps),
                            )
                        }
                        if (installedApps == null) {
                            item {
                                MetaSoftCard {
                                    Text(stringResource(R.string.details_loading_apps), style = MetaType.bodySm, color = palette.inkMuted)
                                }
                            }
                        } else if (filteredApps.isEmpty()) {
                            item {
                                MetaSoftCard {
                                    Text(stringResource(R.string.details_search_empty), style = MetaType.bodySm, color = palette.inkMuted)
                                }
                            }
                        } else {
                            items(filteredApps, key = { it.packageName + "/" + it.label }) { launcher ->
                                val blocked = launcher.packageName in policy.blockedPackages
                                MetaCheckboxRow(
                                    title = launcher.label,
                                    subtitle = launcher.packageName,
                                    checked = blocked,
                                    onCheckedChange = { on ->
                                        val packages = policy.blockedPackages
                                        app.prefs.setBlocked(if (on) packages + launcher.packageName else packages - launcher.packageName)
                                    },
                                )
                            }
                        }
                        item {
                            Text(
                                text = stringResource(R.string.details_footer),
                                style = MetaType.caption,
                                color = palette.inkMuted,
                                modifier = Modifier.padding(top = MetaSpace.md),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CapabilityTile(label: String, ready: Boolean, status: String, modifier: Modifier = Modifier) {
    MetaSoftCard(
        modifier = modifier,
        contentPadding = PaddingValues(MetaSpace.md),
        verticalSpacing = MetaSpace.xs,
    ) {
        Text(label, style = MetaType.bodySmBold, color = LocalPalette.current.inkDeep)
        MetaBadgeChip(
            text = status,
            tone = if (ready) BadgeTone.SUCCESS else BadgeTone.WARNING,
        )
    }
}

@Composable
private fun SetupLamp(label: Int, ok: Boolean) {
    val value = stringResource(if (ok) R.string.done_mark else R.string.state_off)
    MetaStatusRow(label = stringResource(label), ok = ok, value = value, stateDescriptionText = value)
}
