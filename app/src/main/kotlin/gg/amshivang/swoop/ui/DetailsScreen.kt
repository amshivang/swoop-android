// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import gg.amshivang.swoop.AppStatus
import gg.amshivang.swoop.AvatarSize
import gg.amshivang.swoop.BuildConfig
import gg.amshivang.swoop.R
import gg.amshivang.swoop.a11y.AppLauncher
import gg.amshivang.swoop.a11y.DisplayInfo
import gg.amshivang.swoop.a11y.PilotAccessibilityService
import gg.amshivang.swoop.core.command.CommandTrace
import gg.amshivang.swoop.core.command.LauncherApp
import gg.amshivang.swoop.cue.Notifications
import gg.amshivang.swoop.link.MuseLinkService
import gg.amshivang.swoop.swoop
import gg.amshivang.swoop.ui.theme.LocalPalette
import gg.amshivang.swoop.ui.theme.MetaActionRow
import gg.amshivang.swoop.ui.theme.MetaCheckIcon
import gg.amshivang.swoop.ui.theme.MetaCheckboxRow
import gg.amshivang.swoop.ui.theme.MetaMinusIcon
import gg.amshivang.swoop.ui.theme.MetaMotion
import gg.amshivang.swoop.ui.theme.MetaPillTabRow
import gg.amshivang.swoop.ui.theme.MetaPrimaryButton
import gg.amshivang.swoop.ui.theme.MetaSearchPill
import gg.amshivang.swoop.ui.theme.MetaSecondaryButton
import gg.amshivang.swoop.ui.theme.MetaSectionHeader
import gg.amshivang.swoop.ui.theme.MetaShapes
import gg.amshivang.swoop.ui.theme.MetaSoftCard
import gg.amshivang.swoop.ui.theme.MetaSpace
import gg.amshivang.swoop.ui.theme.MetaSpecRow
import gg.amshivang.swoop.ui.theme.MetaSurfaceCard
import gg.amshivang.swoop.ui.theme.MetaSwitchRow
import gg.amshivang.swoop.ui.theme.MetaTextInput
import gg.amshivang.swoop.ui.theme.MetaTopNavBar
import gg.amshivang.swoop.ui.theme.MetaType
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val GITHUB_PROFILE_URL = "https://github.com/amshivang"
private const val GITHUB_REPO_URL = "https://github.com/amshivang/swoop-android"
private val DISPLAY_SCALE_PRESETS = listOf(0.85f, 0.95f, 1.0f, 1.05f, 1.15f, 1.25f)

@Composable
fun DetailsScreen(setup: SetupState, onBack: () -> Unit, onPair: () -> Unit, onSetup: () -> Unit) {
    val context = LocalContext.current
    val app = context.swoop
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()

    val link by app.status.link.collectAsState()
    val heard by app.status.heard.collectAsState()
    val reply by app.status.reply.collectAsState()
    val hasTurn = heard.isNotBlank() || reply.isNotBlank()

    val policy by app.prefs.policy.collectAsState()
    val speakReplies by app.prefs.speakReplies.collectAsState()
    val avatarSize by app.prefs.avatarSize.collectAsState()
    val displayScale by app.prefs.displayScale.collectAsState()

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var confirmForget by remember { mutableStateOf(false) }
    var confirmDisableA11y by remember { mutableStateOf(false) }
    var newChatConfirmed by remember { mutableStateOf(false) }
    var updateState by remember { mutableStateOf<UpdateState>(UpdateState.Idle) }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    var selfTestTaps by rememberSaveable { mutableIntStateOf(0) }
    var selfTestInput by rememberSaveable { mutableStateOf("") }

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

    val displaySummary = remember(context, displayScale) {
        runCatching {
            val info = DisplayInfo(context)
            val dp = info.sizeDp()
            val density = info.density()
            Triple(dp.x.roundToInt(), dp.y.roundToInt(), density)
        }.getOrNull()
    }

    if (confirmForget) {
        AlertDialog(
            onDismissRequest = { confirmForget = false },
            text = { Text(stringResource(R.string.details_confirm_forget), style = MetaType.bodyMd) },
            confirmButton = {
                MetaPrimaryButton(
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

    if (confirmDisableA11y) {
        AlertDialog(
            onDismissRequest = { confirmDisableA11y = false },
            text = { Text(stringResource(R.string.setup_confirm_disable_a11y), style = MetaType.bodyMd) },
            confirmButton = {
                MetaPrimaryButton(
                    text = stringResource(R.string.setup_turn_off),
                    onClick = {
                        confirmDisableA11y = false
                        MuseLinkService.quit(context)
                        val active = PilotAccessibilityService.current
                        if (active != null) {
                            active.disableSelf()
                        } else {
                            SettingsLinks.open(context, SettingsLinks.accessibility())
                        }
                    },
                )
            },
            dismissButton = {
                MetaSecondaryButton(
                    text = stringResource(R.string.details_keep),
                    onClick = { confirmDisableA11y = false },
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
                modifier = Modifier.fillMaxWidth().padding(top = MetaSpace.base, bottom = MetaSpace.md),
                verticalArrangement = Arrangement.spacedBy(MetaSpace.md),
            ) {
                MetaTopNavBar(wordmark = stringResource(R.string.details_title), onBack = onBack)
                MetaPillTabRow(
                    tabs = listOf(
                        stringResource(R.string.details_tab_setup),
                        stringResource(R.string.details_tab_overview),
                        stringResource(R.string.details_tab_privacy),
                        stringResource(R.string.details_tab_diagnostics),
                        stringResource(R.string.details_tab_about),
                    ),
                    selected = selectedTab,
                    onSelect = { selectedTab = it },
                )
            }

            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = {
                    val forward = targetState >= initialState
                    if (MetaMotion.enabled()) {
                        (fadeIn(tween(MetaMotion.FAST_MS, easing = MetaMotion.SmoothOut)) +
                            slideInHorizontally(tween(MetaMotion.FAST_MS, easing = MetaMotion.SmoothOut)) {
                                if (forward) it / 20 else -it / 20
                            }) togetherWith
                            (fadeOut(tween(MetaMotion.QUICK_MS)) +
                                slideOutHorizontally(tween(MetaMotion.QUICK_MS)) {
                                    if (forward) -it / 20 else it / 20
                                })
                    } else {
                        fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                    }
                },
                modifier = Modifier.weight(1f).fillMaxWidth(),
                label = "settings_tab",
            ) { tab ->
                when (tab) {
                    0 -> SetupTab(
                        setup = setup,
                        onToggleAccessibility = { turnOn ->
                            if (turnOn) {
                                SettingsLinks.open(context, SettingsLinks.accessibility())
                            } else {
                                confirmDisableA11y = true
                            }
                        },
                        onToggleMic = { turnOn ->
                            if (turnOn) {
                                permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            } else {
                                SettingsLinks.open(context, SettingsLinks.appInfo(context))
                            }
                        },
                        onToggleNotifications = { turnOn ->
                            if (turnOn && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                SettingsLinks.open(context, SettingsLinks.appInfo(context))
                            }
                        },
                        onOpenBattery = { SettingsLinks.open(context, SettingsLinks.battery()) },
                        onPair = if (setup.agreed) onPair else onSetup,
                        onForgetPairing = { confirmForget = true },
                        onRunGuide = onSetup,
                        modifier = Modifier.fillMaxSize(),
                    )
                    1 -> OverviewTab(
                        link = link,
                        paused = policy.paused,
                        speakReplies = speakReplies,
                        avatarSize = avatarSize,
                        hasTurn = hasTurn,
                        heard = heard,
                        reply = reply,
                        newChatConfirmed = newChatConfirmed,
                        onSetPaused = app.prefs::setPaused,
                        onSetSpeakReplies = app.prefs::setSpeakReplies,
                        onSetAvatarSize = app.prefs::setAvatarSize,
                        onNewChat = {
                            app.prefs.resetVoiceChat()
                            newChatConfirmed = true
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                    2 -> PrivacyTab(
                        appQuery = appQuery,
                        onQueryChange = { appQuery = it },
                        installedApps = installedApps,
                        filteredApps = filteredApps,
                        blockedPackages = policy.blockedPackages,
                        onToggleBlocked = { pkg, on ->
                            val current = policy.blockedPackages
                            app.prefs.setBlocked(if (on) current + pkg else current - pkg)
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                    3 -> DiagnosticsTab(
                        setup = setup,
                        displaySummary = displaySummary,
                        displayScale = displayScale,
                        onSetDisplayScale = app.prefs::setDisplayScale,
                        selfTestTaps = selfTestTaps,
                        onSelfTestTap = { selfTestTaps++ },
                        selfTestInput = selfTestInput,
                        onSelfTestInputChange = { selfTestInput = it },
                        onSelfTestReset = {
                            selfTestTaps = 0
                            selfTestInput = ""
                        },
                        traceFlow = app.status.trace,
                        modifier = Modifier.fillMaxSize(),
                    )
                    else -> AboutTab(
                        updateState = updateState,
                        onOpenUrl = { url ->
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                        },
                        onCheckUpdates = {
                            if (updateState !is UpdateState.Checking) {
                                updateState = UpdateState.Checking
                                scope.launch {
                                    updateState = UpdateChecker.check(BuildConfig.VERSION_NAME)
                                }
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

@Composable
private fun SetupTab(
    setup: SetupState,
    onToggleAccessibility: (Boolean) -> Unit,
    onToggleMic: (Boolean) -> Unit,
    onToggleNotifications: (Boolean) -> Unit,
    onOpenBattery: () -> Unit,
    onPair: () -> Unit,
    onForgetPairing: () -> Unit,
    onRunGuide: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val optionalLeft = listOf(setup.microphone, setup.notifications, setup.battery).count { !it }
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(top = MetaSpace.xs, bottom = MetaSpace.xxl),
        verticalArrangement = Arrangement.spacedBy(MetaSpace.base),
    ) {
        if (optionalLeft > 0) {
            item {
                MetaSoftCard(contentPadding = PaddingValues(MetaSpace.base), verticalSpacing = MetaSpace.xxs) {
                    Text(
                        text = stringResource(R.string.home_banner_setup, optionalLeft),
                        style = MetaType.bodySmBold,
                        color = palette.inkDeep,
                    )
                    Text(
                        text = stringResource(R.string.setup_optional_hint),
                        style = MetaType.caption,
                        color = palette.ink2,
                    )
                }
            }
        }

        item {
            MetaSurfaceCard(verticalSpacing = 0.dp) {
                MetaSectionHeader(title = stringResource(R.string.setup_services_title))
                Box(Modifier.padding(top = MetaSpace.xs))
                MetaCheckboxRow(
                    title = stringResource(R.string.setup_accessibility),
                    subtitle = stringResource(
                        if (setup.accessibility) R.string.setup_service_remove_hint else R.string.setup_service_enable_hint,
                    ),
                    checked = setup.accessibility,
                    onCheckedChange = onToggleAccessibility,
                    modifier = Modifier.padding(vertical = MetaSpace.xs),
                )
                HorizontalDivider(color = palette.hairlineSoft)
                MetaCheckboxRow(
                    title = stringResource(R.string.setup_mic),
                    subtitle = stringResource(
                        if (setup.microphone) R.string.setup_appinfo_revoke_hint else R.string.setup_mic_grant_hint,
                    ),
                    checked = setup.microphone,
                    onCheckedChange = onToggleMic,
                    modifier = Modifier.padding(vertical = MetaSpace.xs),
                )
                HorizontalDivider(color = palette.hairlineSoft)
                MetaCheckboxRow(
                    title = stringResource(R.string.setup_notifications),
                    subtitle = stringResource(
                        if (setup.notifications) R.string.setup_appinfo_revoke_hint else R.string.setup_notif_grant_hint,
                    ),
                    checked = setup.notifications,
                    onCheckedChange = onToggleNotifications,
                    modifier = Modifier.padding(vertical = MetaSpace.xs),
                )
                HorizontalDivider(color = palette.hairlineSoft)
                MetaCheckboxRow(
                    title = stringResource(R.string.setup_battery),
                    subtitle = stringResource(R.string.setup_battery_manage_hint),
                    checked = setup.battery,
                    onCheckedChange = { onOpenBattery() },
                    modifier = Modifier.padding(vertical = MetaSpace.xs),
                )
                HorizontalDivider(color = palette.hairlineSoft)
                MetaActionRow(
                    title = stringResource(R.string.setup_open_guide),
                    onClick = onRunGuide,
                    outward = false,
                )
            }
        }

        item {
            MetaSurfaceCard {
                MetaSectionHeader(title = stringResource(R.string.setup_pairing))
                if (setup.paired) {
                    MetaSecondaryButton(
                        text = stringResource(R.string.details_forget),
                        onClick = onForgetPairing,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    MetaActionRow(
                        title = stringResource(R.string.pair_title),
                        onClick = onPair,
                        outward = false,
                    )
                }
            }
        }
    }
}

@Composable
private fun OverviewTab(
    link: AppStatus.Link,
    paused: Boolean,
    speakReplies: Boolean,
    avatarSize: AvatarSize,
    hasTurn: Boolean,
    heard: String,
    reply: String,
    newChatConfirmed: Boolean,
    onSetPaused: (Boolean) -> Unit,
    onSetSpeakReplies: (Boolean) -> Unit,
    onSetAvatarSize: (AvatarSize) -> Unit,
    onNewChat: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val statusText = when {
        paused -> R.string.home_badge_paused
        link is AppStatus.Link.Ready -> R.string.home_badge_ready
        link is AppStatus.Link.PairAgain -> R.string.home_badge_pairing
        link is AppStatus.Link.Retrying || link is AppStatus.Link.Connecting -> R.string.home_badge_connecting
        else -> R.string.home_badge_offline
    }
    val statusActive = link is AppStatus.Link.Ready && !paused

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(top = MetaSpace.xs, bottom = MetaSpace.xxl),
        verticalArrangement = Arrangement.spacedBy(MetaSpace.base),
    ) {
        item {
            MetaSurfaceCard(verticalSpacing = 0.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = MetaSpace.xs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(stringResource(R.string.details_link), style = MetaType.headingSm, color = palette.inkDeep)
                    Text(
                        text = stringResource(statusText),
                        style = MetaType.bodySmBold,
                        color = if (statusActive) palette.inkDeep else palette.inkMuted,
                    )
                }
                Text(
                    text = stringResource(if (paused) R.string.link_paused else Notifications.linkText(link)),
                    style = MetaType.bodySm,
                    color = palette.ink2,
                    modifier = Modifier.padding(bottom = MetaSpace.md),
                )
                (link as? AppStatus.Link.Retrying)?.let {
                    Text(
                        text = stringResource(R.string.link_retrying_reason, it.reason),
                        style = MetaType.caption,
                        color = palette.inkMuted,
                        modifier = Modifier.padding(bottom = MetaSpace.md),
                    )
                }
                HorizontalDivider(color = palette.hairlineSoft)
                MetaSwitchRow(
                    title = stringResource(R.string.home_pause),
                    checked = paused,
                    onCheckedChange = onSetPaused,
                    modifier = Modifier.padding(vertical = MetaSpace.xs),
                )
                HorizontalDivider(color = palette.hairlineSoft)
                MetaSwitchRow(
                    title = stringResource(R.string.details_speak_replies),
                    subtitle = stringResource(R.string.details_speak_replies_body),
                    checked = speakReplies,
                    onCheckedChange = onSetSpeakReplies,
                    modifier = Modifier.padding(vertical = MetaSpace.xs),
                )
                HorizontalDivider(color = palette.hairlineSoft)
                Column(
                    modifier = Modifier.padding(top = MetaSpace.md),
                    verticalArrangement = Arrangement.spacedBy(MetaSpace.xs),
                ) {
                    MetaSecondaryButton(
                        text = stringResource(R.string.details_new_chat),
                        onClick = onNewChat,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (newChatConfirmed) {
                        InlineStatusLine(
                            text = stringResource(R.string.details_new_chat_done),
                            confirmed = true,
                        )
                    }
                }
            }
        }

        item {
            MetaSurfaceCard {
                MetaSectionHeader(title = stringResource(R.string.details_avatar_size))
                Text(
                    text = stringResource(R.string.details_avatar_size_body),
                    style = MetaType.bodySm,
                    color = palette.ink2,
                )
                MetaPillTabRow(
                    tabs = AvatarSize.entries.map { size ->
                        stringResource(
                            when (size) {
                                AvatarSize.SMALL -> R.string.avatar_size_small
                                AvatarSize.MEDIUM -> R.string.avatar_size_medium
                                AvatarSize.LARGE -> R.string.avatar_size_large
                            },
                        )
                    },
                    selected = avatarSize.ordinal,
                    onSelect = { onSetAvatarSize(AvatarSize.entries[it]) },
                )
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
    }
}

@Composable
private fun PrivacyTab(
    appQuery: String,
    onQueryChange: (String) -> Unit,
    installedApps: List<LauncherApp>?,
    filteredApps: List<LauncherApp>,
    blockedPackages: Set<String>,
    onToggleBlocked: (String, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(top = MetaSpace.xs, bottom = MetaSpace.xxl),
        verticalArrangement = Arrangement.spacedBy(MetaSpace.md),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(MetaSpace.xs)) {
                MetaSectionHeader(title = stringResource(R.string.details_blocked))
                Text(stringResource(R.string.details_blocked_body), style = MetaType.bodySm, color = palette.ink2)
            }
        }
        item {
            MetaSearchPill(
                value = appQuery,
                onValueChange = onQueryChange,
                placeholder = stringResource(R.string.details_search_apps),
            )
        }
        if (installedApps == null) {
            item {
                Text(
                    text = stringResource(R.string.details_loading_apps),
                    style = MetaType.bodySm,
                    color = palette.inkMuted,
                    modifier = Modifier.padding(vertical = MetaSpace.base),
                )
            }
        } else if (filteredApps.isEmpty()) {
            item {
                Text(
                    text = stringResource(R.string.details_search_empty),
                    style = MetaType.bodySm,
                    color = palette.inkMuted,
                    modifier = Modifier.padding(vertical = MetaSpace.base),
                )
            }
        } else {
            itemsIndexed(filteredApps, key = { _, it -> it.packageName + "/" + it.label }) { index, launcher ->
                val blocked = launcher.packageName in blockedPackages
                Column(modifier = Modifier.fillMaxWidth()) {
                    MetaCheckboxRow(
                        title = launcher.label,
                        subtitle = launcher.packageName,
                        checked = blocked,
                        onCheckedChange = { on -> onToggleBlocked(launcher.packageName, on) },
                    )
                    if (index < filteredApps.lastIndex) {
                        HorizontalDivider(color = palette.hairlineSoft)
                    }
                }
            }
        }
        item {
            Text(
                text = stringResource(R.string.details_footer),
                style = MetaType.caption,
                color = palette.inkMuted,
                modifier = Modifier.padding(top = MetaSpace.base),
            )
        }
    }
}

@Composable
private fun DiagnosticsTab(
    setup: SetupState,
    displaySummary: Triple<Int, Int, Float>?,
    displayScale: Float,
    onSetDisplayScale: (Float) -> Unit,
    selfTestTaps: Int,
    onSelfTestTap: () -> Unit,
    selfTestInput: String,
    onSelfTestInputChange: (String) -> Unit,
    onSelfTestReset: () -> Unit,
    traceFlow: CommandTrace,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val trace by traceFlow.entries.collectAsState()
    val keyedTrace = remember(trace) {
        val seen = HashMap<String, Int>()
        trace.asReversed().map { entry ->
            val base = "${entry.atMs}:${entry.command}:${entry.ok}:${entry.code}:${entry.durationMs}"
            val seq = seen.getOrDefault(base, 0)
            seen[base] = seq + 1
            "$base:$seq" to entry
        }.asReversed()
    }
    val shotsReady = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && setup.accessibility
    val shotsLabel = when {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.R -> stringResource(R.string.diag_cap_api_need, 11)
        shotsReady -> stringResource(R.string.diag_cap_on)
        else -> stringResource(R.string.diag_cap_off)
    }
    val imeReady = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && setup.accessibility
    val imeLabel = when {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU -> stringResource(R.string.diag_cap_api_need, 13)
        imeReady -> stringResource(R.string.diag_cap_on)
        else -> stringResource(R.string.diag_cap_off)
    }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(top = MetaSpace.xs, bottom = MetaSpace.xxl),
        verticalArrangement = Arrangement.spacedBy(MetaSpace.base),
    ) {
        item {
            MetaSurfaceCard(verticalSpacing = 0.dp) {
                MetaSectionHeader(title = stringResource(R.string.diag_capabilities_title))
                Box(Modifier.padding(top = MetaSpace.xs))
                CapabilityRow(
                    label = stringResource(R.string.diag_cap_a11y),
                    ready = setup.accessibility,
                    status = stringResource(if (setup.accessibility) R.string.diag_cap_on else R.string.diag_cap_off),
                )
                HorizontalDivider(color = palette.hairlineSoft)
                CapabilityRow(
                    label = stringResource(R.string.diag_cap_screenshots),
                    ready = shotsReady,
                    status = shotsLabel,
                )
                HorizontalDivider(color = palette.hairlineSoft)
                CapabilityRow(
                    label = stringResource(R.string.diag_cap_ime),
                    ready = imeReady,
                    status = imeLabel,
                )
            }
        }

        item {
            MetaSurfaceCard {
                MetaSectionHeader(title = stringResource(R.string.diag_cap_display))
                Text(
                    text = stringResource(R.string.diag_display_help),
                    style = MetaType.bodySm,
                    color = palette.ink2,
                )
                displaySummary?.let { (wDp, hDp, density) ->
                    MetaSpecRow(
                        label = stringResource(R.string.diag_display_effective),
                        value = stringResource(R.string.diag_cap_display_value, wDp, hDp, density),
                    )
                }
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(MetaSpace.xs),
                    verticalArrangement = Arrangement.spacedBy(MetaSpace.xs),
                ) {
                    DISPLAY_SCALE_PRESETS.forEach { preset ->
                        val isAuto = abs(preset - 1.0f) < 0.001f
                        val label = if (isAuto) {
                            stringResource(R.string.diag_display_auto)
                        } else {
                            "%.2fx".format(preset)
                        }
                        ScaleOption(
                            label = label,
                            selected = abs(displayScale - preset) < 0.001f,
                            onClick = { onSetDisplayScale(preset) },
                        )
                    }
                }
                if (abs(displayScale - 1.0f) >= 0.001f) {
                    MetaSecondaryButton(
                        text = stringResource(R.string.diag_display_reset),
                        onClick = { onSetDisplayScale(1.0f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        item {
            MetaSurfaceCard {
                MetaSectionHeader(title = stringResource(R.string.diag_selftest_title))
                Text(stringResource(R.string.diag_selftest_body), style = MetaType.bodySm, color = palette.ink2)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(MetaSpace.xs)) {
                    MetaPrimaryButton(
                        text = stringResource(R.string.diag_selftest_button, selfTestTaps),
                        onClick = onSelfTestTap,
                        modifier = Modifier.weight(1f),
                    )
                    MetaSecondaryButton(
                        text = stringResource(R.string.diag_selftest_reset),
                        onClick = onSelfTestReset,
                    )
                }
                MetaTextInput(
                    value = selfTestInput,
                    onValueChange = onSelfTestInputChange,
                    label = stringResource(R.string.diag_selftest_input_label),
                    placeholder = stringResource(R.string.diag_selftest_input_hint),
                )
            }
        }

        item {
            MetaSurfaceCard(verticalSpacing = 0.dp) {
                MetaSectionHeader(title = stringResource(R.string.details_commands))
                if (keyedTrace.isEmpty()) {
                    Text(
                        text = stringResource(R.string.details_no_commands),
                        style = MetaType.bodySm,
                        color = palette.inkMuted,
                        modifier = Modifier.padding(top = MetaSpace.xs),
                    )
                } else {
                    keyedTrace.forEachIndexed { index, (_, entry) ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = MetaSpace.md),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(entry.command, style = MetaType.bodySmBold, color = palette.inkDeep)
                                Text(
                                    text = stringResource(R.string.details_command_line, entry.command, entry.code, entry.durationMs),
                                    style = MetaType.mono,
                                    color = palette.inkMuted,
                                )
                            }
                            Text(
                                text = if (entry.ok) "OK" else entry.code,
                                style = MetaType.mono,
                                color = if (entry.ok) palette.inkDeep else palette.inkMuted,
                            )
                        }
                        if (index < keyedTrace.lastIndex) {
                            HorizontalDivider(color = palette.hairlineSoft)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AboutTab(
    updateState: UpdateState,
    onOpenUrl: (String) -> Unit,
    onCheckUpdates: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(top = MetaSpace.xs, bottom = MetaSpace.xxl),
        verticalArrangement = Arrangement.spacedBy(MetaSpace.base),
    ) {
        item {
            MetaSurfaceCard(verticalSpacing = 0.dp) {
                MetaSectionHeader(title = stringResource(R.string.about_title))
                Text(
                    text = stringResource(R.string.about_description),
                    style = MetaType.bodyMd,
                    color = palette.ink2,
                    modifier = Modifier.padding(top = MetaSpace.xs, bottom = MetaSpace.md),
                )
                HorizontalDivider(color = palette.hairlineSoft)
                Box(Modifier.padding(vertical = MetaSpace.xs)) {
                    MetaSpecRow(label = stringResource(R.string.about_creator_label), value = stringResource(R.string.about_creator_value))
                }
                HorizontalDivider(color = palette.hairlineSoft)
                Box(Modifier.padding(vertical = MetaSpace.xs)) {
                    MetaSpecRow(
                        label = stringResource(R.string.about_version_label),
                        value = stringResource(R.string.about_version_value, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE),
                    )
                }
                HorizontalDivider(color = palette.hairlineSoft)
                Box(Modifier.padding(vertical = MetaSpace.xs)) {
                    MetaSpecRow(label = stringResource(R.string.about_license_label), value = "Apache-2.0")
                }
                HorizontalDivider(color = palette.hairlineSoft)
                MetaActionRow(
                    title = stringResource(R.string.about_github_profile),
                    subtitle = GITHUB_PROFILE_URL,
                    onClick = { onOpenUrl(GITHUB_PROFILE_URL) },
                )
                HorizontalDivider(color = palette.hairlineSoft)
                MetaActionRow(
                    title = stringResource(R.string.about_github_repo),
                    subtitle = GITHUB_REPO_URL,
                    onClick = { onOpenUrl(GITHUB_REPO_URL) },
                )
            }
        }

        item {
            MetaSurfaceCard {
                MetaSectionHeader(title = stringResource(R.string.updates_title))
                Text(stringResource(R.string.updates_body), style = MetaType.bodySm, color = palette.ink2)
                when (updateState) {
                    UpdateState.Idle -> Unit
                    UpdateState.Checking -> InlineStatusLine(
                        text = stringResource(R.string.updates_checking),
                        confirmed = false,
                    )
                    is UpdateState.UpToDate -> InlineStatusLine(
                        text = stringResource(R.string.updates_up_to_date, updateState.currentVersion),
                        confirmed = true,
                    )
                    is UpdateState.Available -> {
                        InlineStatusLine(
                            text = stringResource(R.string.updates_available, updateState.version),
                            confirmed = true,
                        )
                        MetaPrimaryButton(
                            text = stringResource(R.string.updates_download),
                            onClick = { onOpenUrl(updateState.downloadUrl) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    is UpdateState.Failed -> Text(
                        text = stringResource(R.string.updates_failed, updateState.message),
                        style = MetaType.bodySm,
                        color = palette.inkMuted,
                    )
                }
                MetaSecondaryButton(
                    text = stringResource(R.string.updates_check_button),
                    onClick = onCheckUpdates,
                    enabled = updateState !is UpdateState.Checking,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun CapabilityRow(label: String, ready: Boolean, status: String) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MetaType.bodyMd, color = palette.ink)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MetaSpace.xs),
        ) {
            if (ready) {
                MetaCheckIcon(color = palette.inkDeep, size = 15.dp)
            } else {
                MetaMinusIcon(color = palette.inkMuted, size = 15.dp)
            }
            Text(
                text = status,
                style = MetaType.bodySmBold,
                color = if (ready) palette.inkDeep else palette.inkMuted,
            )
        }
    }
}

@Composable
private fun InlineStatusLine(text: String, confirmed: Boolean) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MetaSpace.xs),
    ) {
        if (confirmed) {
            MetaCheckIcon(color = palette.inkDeep, size = 15.dp)
        }
        Text(
            text = text,
            style = MetaType.bodySmBold,
            color = if (confirmed) palette.inkDeep else palette.inkMuted,
        )
    }
}

@Composable
private fun ScaleOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val bg by animateColorAsState(
        targetValue = if (selected) palette.inkButton else palette.surfaceSoft,
        animationSpec = tween(
            durationMillis = if (MetaMotion.enabled()) MetaMotion.QUICK_MS else 0,
            easing = MetaMotion.SmoothOut,
        ),
        label = "scale_bg",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) palette.onInkButton else palette.ink,
        animationSpec = tween(
            durationMillis = if (MetaMotion.enabled()) MetaMotion.QUICK_MS else 0,
            easing = MetaMotion.SmoothOut,
        ),
        label = "scale_fg",
    )
    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 44.dp)
            .clip(MetaShapes.input)
            .background(bg, MetaShapes.input)
            .border(1.dp, if (selected) palette.inkButton else palette.hairlineSoft, MetaShapes.input)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = MetaSpace.md, vertical = MetaSpace.xs),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MetaType.mono,
            color = fg,
            maxLines = 1,
        )
    }
}
