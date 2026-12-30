// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.ui

import android.Manifest
import android.app.StatusBarManager
import android.content.ComponentName
import android.graphics.drawable.Icon
import android.os.Build
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import gg.amshivang.swoop.R
import gg.amshivang.swoop.link.MuseLinkService
import gg.amshivang.swoop.swoop
import gg.amshivang.swoop.talk.TalkTileService
import gg.amshivang.swoop.ui.theme.LocalPalette
import gg.amshivang.swoop.ui.theme.MetaActionRow
import gg.amshivang.swoop.ui.theme.MetaCheckIcon
import gg.amshivang.swoop.ui.theme.MetaFaqAccordion
import gg.amshivang.swoop.ui.theme.MetaMotion
import gg.amshivang.swoop.ui.theme.MetaPageColumn
import gg.amshivang.swoop.ui.theme.MetaPrimaryButton
import gg.amshivang.swoop.ui.theme.MetaSecondaryButton
import gg.amshivang.swoop.ui.theme.MetaSoftCard
import gg.amshivang.swoop.ui.theme.MetaSpace
import gg.amshivang.swoop.ui.theme.MetaSurfaceCard
import gg.amshivang.swoop.ui.theme.MetaTopNavBar
import gg.amshivang.swoop.ui.theme.MetaType
import gg.amshivang.swoop.ui.theme.StepPillTrack

internal enum class Step(val title: Int, val body: Int) {
    WELCOME(R.string.step_welcome_title, R.string.step_welcome_body),
    DISCLOSURE(R.string.step_disclosure_title, R.string.step_disclosure_body),
    ACCESSIBILITY(R.string.step_a11y_title, R.string.step_a11y_body),
    MICROPHONE(R.string.step_mic_title, R.string.step_mic_body),
    NOTIFICATIONS(R.string.step_notif_title, R.string.step_notif_body),
    BATTERY(R.string.step_battery_title, R.string.step_battery_body),
    PAIRING(R.string.step_pair_title, R.string.step_pair_body),
    BUTTON(R.string.step_button_title, R.string.step_button_body),
    START(R.string.step_start_title, R.string.step_start_body),
}

internal enum class SetupAction {
    BACK, NEXT, AGREE, DECLINE, ACCESSIBILITY, APP_INFO, MIC, NOTIFY, BATTERY, PAIR, TILE, ASSISTANT, START, HOME,
}

@Composable
fun Onboarding(resumes: Int, onPair: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val tileLabel = stringResource(R.string.tile_label)
    val prefs = context.swoop.prefs
    var index by rememberSaveable {
        mutableIntStateOf(Step.entries.firstOrNull { it.name == prefs.setupStep }?.ordinal ?: 0)
    }
    fun move(to: Int) {
        index = to.coerceIn(0, Step.entries.lastIndex)
        prefs.setupStep = Step.entries[index].name
    }
    var refresh by remember { mutableIntStateOf(0) }
    val paired by context.swoop.pairing.paired.collectAsState()
    val state = remember(resumes, refresh, paired) { SetupState.read(context).copy(paired = paired) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }
    BackHandler(index > 0) { move(if (state.agreed) index - 1 else 0) }
    SetupPage(Step.entries[index], state) { action ->
        when (action) {
            SetupAction.BACK -> move(if (state.agreed) index - 1 else 0)
            SetupAction.NEXT -> move(index + 1)
            SetupAction.AGREE -> {
                context.swoop.prefs.setAgreed(true)
                refresh++
                move(Step.ACCESSIBILITY.ordinal)
            }
            SetupAction.DECLINE -> {
                val app = context.swoop
                app.prefs.setAgreed(false)
                if (MuseLinkService.running.value) MuseLinkService.quit(context) else app.prefs.shouldRun = false
                onDone()
            }
            SetupAction.ACCESSIBILITY -> SettingsLinks.open(context, SettingsLinks.accessibility())
            SetupAction.APP_INFO -> SettingsLinks.open(context, SettingsLinks.appInfo(context))
            SetupAction.MIC -> permission.launch(Manifest.permission.RECORD_AUDIO)
            SetupAction.NOTIFY -> if (Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            SetupAction.BATTERY -> SettingsLinks.open(context, SettingsLinks.battery())
            SetupAction.PAIR -> onPair()
            SetupAction.TILE -> if (Build.VERSION.SDK_INT >= 33) {
                context.getSystemService(StatusBarManager::class.java)?.requestAddTileService(
                    ComponentName(context, TalkTileService::class.java),
                    tileLabel,
                    Icon.createWithResource(context, R.drawable.ic_talk),
                    context.mainExecutor,
                ) { }
            }
            SetupAction.ASSISTANT -> SettingsLinks.open(context, SettingsLinks.defaultApps())
            SetupAction.START -> {
                if (state.essentials) MuseLinkService.start(context, withMicrophone = state.microphone)
                onDone()
            }
            SetupAction.HOME -> onDone()
        }
    }
}

@Composable
internal fun SetupPage(requested: Step, state: SetupState, act: (SetupAction) -> Unit) {
    // A restored activity may point past the disclosure even after consent was withdrawn.
    val step = if (!state.agreed && requested > Step.DISCLOSURE) Step.DISCLOSURE else requested
    val granted = when (step) {
        Step.ACCESSIBILITY -> state.accessibility
        Step.MICROPHONE -> state.microphone
        Step.NOTIFICATIONS -> state.notifications
        Step.BATTERY -> state.battery
        Step.PAIRING -> state.paired
        else -> null
    }
    val incomplete = step == Step.START && !state.essentials
    val palette = LocalPalette.current

    AnimatedContent(
        targetState = step,
        transitionSpec = {
            val forward = targetState.ordinal >= initialState.ordinal
            if (MetaMotion.enabled()) {
                (fadeIn(tween(MetaMotion.FAST_MS, easing = MetaMotion.SmoothOut)) +
                    slideInHorizontally(tween(MetaMotion.FAST_MS, easing = MetaMotion.SmoothOut)) { if (forward) it / 16 else -it / 16 }) togetherWith
                    (fadeOut(tween(MetaMotion.QUICK_MS)) +
                        slideOutHorizontally(tween(MetaMotion.QUICK_MS)) { if (forward) -it / 16 else it / 16 })
            } else {
                fadeIn(tween(0)) togetherWith fadeOut(tween(0))
            }
        },
        label = "setup_step",
    ) { currentStep ->
        val stepGranted = when (currentStep) {
            Step.ACCESSIBILITY -> state.accessibility
            Step.MICROPHONE -> state.microphone
            Step.NOTIFICATIONS -> state.notifications
            Step.BATTERY -> state.battery
            Step.PAIRING -> state.paired
            else -> null
        }
        val stepIncomplete = currentStep == Step.START && !state.essentials
        MetaPageColumn(scrollable = true, verticalSpacing = MetaSpace.base) {
            MetaTopNavBar(
                wordmark = stringResource(R.string.home_wordmark),
                onBack = if (currentStep == Step.WELCOME) null else ({ act(SetupAction.BACK) }),
            ) {
                Text(
                    text = stringResource(R.string.step_count, currentStep.ordinal + 1, Step.entries.size),
                    style = MetaType.mono,
                    color = palette.inkMuted,
                )
            }

            StepPillTrack(totalSteps = Step.entries.size, currentStep = currentStep.ordinal)

            Text(
                text = stringResource(if (stepIncomplete) R.string.setup_later_title else currentStep.title),
                style = MetaType.headingLg,
                color = palette.inkDeep,
                modifier = Modifier.semantics { heading() },
            )

            when {
                currentStep == Step.WELCOME -> {
                    Text(
                        text = stringResource(R.string.step_welcome_subtitle),
                        style = MetaType.headingMd,
                        color = palette.ink2,
                    )
                    MetaSoftCard {
                        Text(stringResource(currentStep.body), style = MetaType.bodyMd, color = palette.ink)
                    }
                }
                currentStep == Step.DISCLOSURE -> {
                    MetaSoftCard(verticalSpacing = MetaSpace.md) {
                        DisclosureHighlight(
                            label = stringResource(R.string.step_disclosure_read_label),
                            body = stringResource(R.string.step_disclosure_read_body),
                        )
                        HorizontalDivider(color = palette.hairlineSoft)
                        DisclosureHighlight(
                            label = stringResource(R.string.step_disclosure_where_label),
                            body = stringResource(R.string.step_disclosure_where_body),
                        )
                        HorizontalDivider(color = palette.hairlineSoft)
                        DisclosureHighlight(
                            label = stringResource(R.string.step_disclosure_stop_label),
                            body = stringResource(R.string.step_disclosure_stop_body),
                        )
                    }
                }
                currentStep == Step.BUTTON -> {
                    MetaSoftCard {
                        Text(stringResource(R.string.step_button_avatar_title), style = MetaType.bodyMdBold, color = palette.inkDeep)
                        Text(stringResource(currentStep.body), style = MetaType.bodyMd, color = palette.ink2)
                    }
                    if (Build.VERSION.SDK_INT >= 33) {
                        MetaSurfaceCard {
                            Text(stringResource(R.string.step_button_tile_title), style = MetaType.bodyMdBold, color = palette.inkDeep)
                            MetaActionRow(
                                title = stringResource(R.string.add_tile),
                                onClick = { act(SetupAction.TILE) },
                                outward = false,
                            )
                        }
                    }
                    MetaSurfaceCard {
                        Text(stringResource(R.string.step_button_assistant_title), style = MetaType.bodyMdBold, color = palette.inkDeep)
                        Text(stringResource(R.string.assistant_body), style = MetaType.bodySm, color = palette.ink2)
                        MetaActionRow(
                            title = stringResource(R.string.assistant_settings),
                            onClick = { act(SetupAction.ASSISTANT) },
                        )
                    }
                }
                stepGranted == true -> {
                    MetaSoftCard {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(MetaSpace.xs),
                        ) {
                            MetaCheckIcon(color = palette.primary, size = 18.dp)
                            Text(
                                text = stringResource(R.string.done_mark),
                                style = MetaType.bodyMdBold,
                                color = palette.inkDeep,
                            )
                        }
                        Text(stringResource(currentStep.body), style = MetaType.bodySm, color = palette.ink2)
                    }
                }
                else -> {
                    MetaSurfaceCard {
                        Text(
                            text = stringResource(if (stepIncomplete) R.string.setup_later_body else currentStep.body),
                            style = MetaType.bodyMd,
                            color = palette.ink,
                        )
                        StepControls(currentStep, act)
                    }
                    if (currentStep == Step.ACCESSIBILITY && Build.VERSION.SDK_INT >= 33) {
                        var restrictedExpanded by rememberSaveable { mutableStateOf(true) }
                        MetaFaqAccordion(
                            title = stringResource(R.string.setup_restricted_title),
                            expanded = restrictedExpanded,
                            onToggle = { restrictedExpanded = !restrictedExpanded },
                        ) {
                            Text(stringResource(R.string.step_a11y_restricted), style = MetaType.bodySm, color = palette.ink2)
                            MetaActionRow(
                                title = stringResource(R.string.open_app_info),
                                onClick = { act(SetupAction.APP_INFO) },
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(MetaSpace.xs))
            HorizontalDivider(color = palette.hairlineSoft)
            when (currentStep) {
                Step.DISCLOSURE -> Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(MetaSpace.md),
                ) {
                    MetaSecondaryButton(
                        text = stringResource(R.string.not_now),
                        onClick = { act(SetupAction.DECLINE) },
                        modifier = Modifier.weight(1f),
                    )
                    MetaPrimaryButton(
                        text = stringResource(R.string.agree),
                        onClick = { act(SetupAction.AGREE) },
                        modifier = Modifier.weight(1f),
                    )
                }
                Step.START -> if (stepIncomplete) {
                    MetaSecondaryButton(
                        text = stringResource(R.string.setup_home),
                        onClick = { act(SetupAction.HOME) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    MetaPrimaryButton(
                        text = stringResource(R.string.start),
                        onClick = { act(SetupAction.START) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                else -> if (stepGranted == false) {
                    MetaSecondaryButton(
                        text = stringResource(R.string.skip),
                        onClick = { act(SetupAction.NEXT) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    MetaPrimaryButton(
                        text = stringResource(R.string.next),
                        onClick = { act(SetupAction.NEXT) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun DisclosureHighlight(label: String, body: String) {
    val palette = LocalPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(MetaSpace.xxs)) {
        Text(label, style = MetaType.bodySmBold, color = palette.inkDeep)
        Text(body, style = MetaType.bodySm, color = palette.ink2)
    }
}

@Composable
private fun StepControls(step: Step, act: (SetupAction) -> Unit) {
    val palette = LocalPalette.current
    when (step) {
        Step.ACCESSIBILITY -> MetaPrimaryButton(
            text = stringResource(R.string.open_settings),
            onClick = { act(SetupAction.ACCESSIBILITY) },
            modifier = Modifier.fillMaxWidth(),
        )
        Step.MICROPHONE, Step.NOTIFICATIONS -> {
            val mic = step == Step.MICROPHONE
            if (mic || Build.VERSION.SDK_INT >= 33) {
                MetaPrimaryButton(
                    text = stringResource(R.string.allow),
                    onClick = { act(if (mic) SetupAction.MIC else SetupAction.NOTIFY) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Text(stringResource(R.string.setup_denied), style = MetaType.caption, color = palette.ink2)
            MetaActionRow(
                title = stringResource(R.string.open_app_info),
                onClick = { act(SetupAction.APP_INFO) },
            )
        }
        Step.BATTERY -> MetaPrimaryButton(
            text = stringResource(R.string.open_settings),
            onClick = { act(SetupAction.BATTERY) },
            modifier = Modifier.fillMaxWidth(),
        )
        Step.PAIRING -> MetaPrimaryButton(
            text = stringResource(R.string.setup_pair_action),
            onClick = { act(SetupAction.PAIR) },
            modifier = Modifier.fillMaxWidth(),
        )
        else -> Unit
    }
}
