// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.ui

import android.content.Intent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import gg.amshivang.swoop.AvatarSize
import gg.amshivang.swoop.Finish
import gg.amshivang.swoop.R
import gg.amshivang.swoop.avatar.MuseAvatar
import gg.amshivang.swoop.avatar.MuseLook
import gg.amshivang.swoop.avatar.MuseMode
import gg.amshivang.swoop.avatar.museAccent
import gg.amshivang.swoop.link.MuseLinkService
import gg.amshivang.swoop.swoop
import gg.amshivang.swoop.talk.TalkTrigger
import gg.amshivang.swoop.ui.home.HomeInputs
import gg.amshivang.swoop.ui.home.HomeModel
import gg.amshivang.swoop.ui.home.Primary
import gg.amshivang.swoop.ui.theme.BannerTone
import gg.amshivang.swoop.ui.theme.LocalPalette
import gg.amshivang.swoop.ui.theme.MetaBuyCtaButton
import gg.amshivang.swoop.ui.theme.MetaGhostButton
import gg.amshivang.swoop.ui.theme.MetaMotion
import gg.amshivang.swoop.ui.theme.MetaPageColumn
import gg.amshivang.swoop.ui.theme.MetaPrimaryButton
import gg.amshivang.swoop.ui.theme.MetaPromoBanner
import gg.amshivang.swoop.ui.theme.MetaSecondaryButton
import gg.amshivang.swoop.ui.theme.MetaShowcaseHeroCard
import gg.amshivang.swoop.ui.theme.MetaSoftCard
import gg.amshivang.swoop.ui.theme.MetaSpace
import gg.amshivang.swoop.ui.theme.MetaSurfaceCard
import gg.amshivang.swoop.ui.theme.MetaSwitchRow
import gg.amshivang.swoop.ui.theme.MetaTopNavBar
import gg.amshivang.swoop.ui.theme.MetaType
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

@Composable
fun HomeScreen(setup: SetupState, onDetails: () -> Unit, onSetup: () -> Unit, onPair: () -> Unit) {
    val context = LocalContext.current
    val app = context.swoop
    val link by app.status.link.collectAsState()
    val phase by app.status.talk.collectAsState()
    val banner by app.status.banner.collectAsState()
    val working by app.status.working.collectAsState()
    val policy by app.prefs.policy.collectAsState()
    val avatarSize by app.prefs.avatarSize.collectAsState()
    val running by MuseLinkService.running.collectAsState()
    val remaining = listOf(setup.microphone, setup.notifications, setup.battery).count { !it }
    val home = HomeModel.of(
        HomeInputs(
            essentials = setup.essentials,
            stepsLeft = remaining,
            link = link,
            talk = phase,
            paused = policy.paused,
            running = running,
            working = working,
            microphone = setup.microphone,
        ),
    )
    LaunchedEffect(banner) {
        val shown = banner ?: return@LaunchedEffect
        delay(3000)
        app.status.banner.compareAndSet(shown, null)
    }
    val resident by app.prefs.showAvatar.collectAsState()
    val heard by app.status.heard.collectAsState()
    val reply by app.status.reply.collectAsState()
    val transcript = listOf(heard, reply).filter { it.isNotBlank() }.joinToString("\n")
    HomePanel(
        home = home,
        banner = banner,
        dismiss = { app.status.banner.value = null },
        details = onDetails,
        press = {
            when (home.primary) {
                Primary.TALK, Primary.SEND -> TalkTrigger.press(context)
                Primary.STOP -> context.startService(
                    Intent(context, MuseLinkService::class.java).setAction(MuseLinkService.ACTION_STOP_WORK),
                )
                Primary.RESUME -> app.prefs.setPaused(false)
                Primary.START -> MuseLinkService.start(context, withMicrophone = setup.microphone)
                Primary.PAIR -> onPair()
                Primary.SETUP -> onSetup()
            }
        },
        resident = resident,
        setResident = app.prefs::setAvatar,
        avatarSize = avatarSize,
        transcript = transcript,
        quit = { MuseLinkService.quit(context) },
        running = running,
        paused = policy.paused,
        essentials = setup.essentials,
        onSetup = onSetup,
        onResume = { app.prefs.setPaused(false) },
        audioLevelFlow = app.status.audioLevel,
    )
}

@Composable
internal fun HomePanel(
    home: HomeModel,
    banner: Finish?,
    dismiss: () -> Unit,
    details: () -> Unit,
    press: () -> Unit,
    resident: Boolean = true,
    setResident: (Boolean) -> Unit = {},
    avatarSize: AvatarSize = AvatarSize.MEDIUM,
    transcript: String = "",
    quit: () -> Unit = {},
    running: Boolean = true,
    paused: Boolean = false,
    essentials: Boolean = true,
    onSetup: () -> Unit = {},
    onResume: () -> Unit = {},
    audioLevelFlow: StateFlow<Float>? = null,
) {
    val palette = LocalPalette.current
    val waiting = home.primary == Primary.TALK && !home.talking
    val label = stringResource(home.primary.label)
    val accent = museAccent(home.look) ?: if (home.problem) palette.ink2 else palette.primarySoft

    MetaPageColumn(scrollable = true, verticalSpacing = MetaSpace.base) {
        MetaTopNavBar(wordmark = stringResource(R.string.home_wordmark)) {
            MetaGhostButton(text = stringResource(R.string.home_details), onClick = details)
        }

        when {
            banner != null -> MetaPromoBanner(
                text = banner.body,
                title = banner.title,
                tone = BannerTone.DARK,
                onDismiss = dismiss,
            )
            paused && essentials -> MetaPromoBanner(
                text = stringResource(R.string.home_banner_paused),
                tone = BannerTone.INFO,
                actionLabel = stringResource(R.string.action_resume),
                onAction = onResume,
            )
            !essentials -> MetaPromoBanner(
                text = stringResource(R.string.home_banner_essentials),
                tone = BannerTone.INFO,
                actionLabel = stringResource(R.string.home_setup),
                onAction = onSetup,
            )
        }

        MetaShowcaseHeroCard(
            look = home.look,
            accent = accent,
            badgeText = null,
            brandLabel = null,
            onClick = press.takeIf { home.primary == Primary.TALK || home.primary == Primary.SEND },
            onClickLabel = label,
        ) {
            BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                val side = minOf(avatarSize.homeDp.dp, (maxWidth - 24.dp).coerceAtLeast(112.dp))
                LiveMuseAvatar(
                    baseLook = home.look,
                    audioLevelFlow = audioLevelFlow,
                    modifier = Modifier.padding(vertical = MetaSpace.xs).size(side),
                )
            }
        }

        AnimatedContent(
            targetState = home.phase,
            transitionSpec = {
                if (MetaMotion.enabled()) {
                    (fadeIn(tween(MetaMotion.QUICK_MS, easing = MetaMotion.SmoothOut)) +
                        slideInVertically(tween(MetaMotion.QUICK_MS, easing = MetaMotion.SmoothOut)) { it / 6 }) togetherWith
                        (fadeOut(tween(MetaMotion.QUICK_MS / 2)) +
                            slideOutVertically(tween(MetaMotion.QUICK_MS / 2)) { -it / 6 })
                } else {
                    fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                }
            },
            label = "home_phase",
        ) { phaseRes ->
            Text(
                text = stringResource(phaseRes),
                style = MetaType.headingMd,
                color = palette.inkDeep,
                modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        home.raw?.let {
            Text(
                text = stringResource(R.string.link_retrying_reason, it),
                style = MetaType.bodySm,
                color = palette.inkMuted,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(MetaSpace.md),
        ) {
            if (home.primary == Primary.STOP) {
                MetaPrimaryButton(
                    text = label,
                    onClick = press,
                    modifier = Modifier.weight(1f),
                )
            } else {
                MetaBuyCtaButton(
                    text = label,
                    onClick = press,
                    modifier = Modifier.weight(1f),
                )
            }
            val secondaryStop = waiting || home.talking
            MetaSecondaryButton(
                text = stringResource(if (secondaryStop) R.string.action_stop else R.string.home_details),
                onClick = if (secondaryStop) quit else details,
                modifier = Modifier.weight(1f),
            )
        }

        if (transcript.isNotEmpty()) {
            MetaSoftCard {
                Text(stringResource(R.string.home_transcript_title), style = MetaType.captionBold, color = palette.inkMuted)
                Text(transcript, style = MetaType.bodySm, color = palette.ink)
            }
        }

        MetaSurfaceCard(
            contentPadding = PaddingValues(horizontal = MetaSpace.base, vertical = MetaSpace.xs),
            verticalSpacing = 0.dp,
        ) {
            MetaSwitchRow(
                title = stringResource(R.string.home_card_avatar_title),
                subtitle = stringResource(if (resident) R.string.avatar_hide else R.string.avatar_show),
                checked = resident,
                onCheckedChange = setResident,
                modifier = Modifier.padding(vertical = MetaSpace.xs),
            )
            HorizontalDivider(color = palette.hairlineSoft)
            MetaSwitchRow(
                title = stringResource(R.string.home_card_link_title),
                subtitle = stringResource(home.phase),
                checked = running,
                onCheckedChange = { on ->
                    when {
                        !on -> quit()
                        !essentials -> onSetup()
                        else -> press()
                    }
                },
                modifier = Modifier.padding(vertical = MetaSpace.xs),
            )
        }
    }
}

@Composable
private fun LiveMuseAvatar(
    baseLook: MuseLook,
    audioLevelFlow: StateFlow<Float>?,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val look = if (audioLevelFlow != null && (baseLook.mode == MuseMode.LISTENING || baseLook.mode == MuseMode.SPEAKING)) {
        val audioLevel by audioLevelFlow.collectAsState()
        val level = when (baseLook.mode) {
            MuseMode.LISTENING -> audioLevel.coerceIn(0f, 1f)
            MuseMode.SPEAKING -> audioLevel.takeIf { it > 0f }?.coerceIn(0f, 1f)
            else -> null
        }
        baseLook.copy(level = level)
    } else {
        baseLook
    }
    MuseAvatar(
        look = look,
        modifier = modifier,
        backgroundColor = palette.heroFrame,
        showGrid = false,
    )
}
