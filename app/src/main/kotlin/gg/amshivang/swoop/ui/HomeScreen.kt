// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.ui

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import gg.amshivang.swoop.Finish
import gg.amshivang.swoop.R
import gg.amshivang.swoop.avatar.MuseAvatar
import gg.amshivang.swoop.avatar.MuseMode
import gg.amshivang.swoop.avatar.museAccent
import gg.amshivang.swoop.link.MuseLinkService
import gg.amshivang.swoop.swoop
import gg.amshivang.swoop.talk.TalkTrigger
import gg.amshivang.swoop.ui.home.HomeInputs
import gg.amshivang.swoop.ui.home.HomeModel
import gg.amshivang.swoop.ui.home.Primary
import gg.amshivang.swoop.ui.theme.BadgeTone
import gg.amshivang.swoop.ui.theme.BannerTone
import gg.amshivang.swoop.ui.theme.LocalPalette
import gg.amshivang.swoop.ui.theme.MetaActionRow
import gg.amshivang.swoop.ui.theme.MetaBadgeChip
import gg.amshivang.swoop.ui.theme.MetaBuyCtaButton
import gg.amshivang.swoop.ui.theme.MetaDestructiveButton
import gg.amshivang.swoop.ui.theme.MetaGhostButton
import gg.amshivang.swoop.ui.theme.MetaPageColumn
import gg.amshivang.swoop.ui.theme.MetaPromoBanner
import gg.amshivang.swoop.ui.theme.MetaSecondaryButton
import gg.amshivang.swoop.ui.theme.MetaShowcaseHeroCard
import gg.amshivang.swoop.ui.theme.MetaSoftCard
import gg.amshivang.swoop.ui.theme.MetaSpace
import gg.amshivang.swoop.ui.theme.MetaSurfaceCard
import gg.amshivang.swoop.ui.theme.MetaTopNavBar
import gg.amshivang.swoop.ui.theme.MetaType
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(setup: SetupState, onDetails: () -> Unit, onSetup: () -> Unit, onPair: () -> Unit) {
    val context = LocalContext.current
    val app = context.swoop
    val link by app.status.link.collectAsState()
    val phase by app.status.talk.collectAsState()
    val banner by app.status.banner.collectAsState()
    val working by app.status.working.collectAsState()
    val audioLevel by app.status.audioLevel.collectAsState()
    val policy by app.prefs.policy.collectAsState()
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
            audioLevel = audioLevel,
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
        toggle = { app.prefs.setAvatar(!resident) },
        transcript = transcript,
        quit = { MuseLinkService.quit(context) },
        running = running,
        paused = policy.paused,
        essentials = setup.essentials,
        onSetup = onSetup,
        onResume = { app.prefs.setPaused(false) },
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
    toggle: () -> Unit = {},
    transcript: String = "",
    quit: () -> Unit = {},
    running: Boolean = true,
    paused: Boolean = false,
    essentials: Boolean = true,
    onSetup: () -> Unit = {},
    onResume: () -> Unit = {},
) {
    val palette = LocalPalette.current
    val waiting = home.primary == Primary.TALK && !home.talking
    val label = stringResource(home.primary.label)
    val accent = museAccent(home.look) ?: if (home.problem) palette.critical else palette.success
    val (badgeLabel, badgeTone) = heroBadge(home, running, paused, essentials)

    MetaPageColumn(scrollable = true, verticalSpacing = MetaSpace.base) {
        MetaTopNavBar(wordmark = stringResource(R.string.home_wordmark)) {
            MetaGhostButton(text = stringResource(R.string.home_details), onClick = details)
        }

        when {
            banner != null -> MetaPromoBanner(
                text = banner.body,
                title = banner.title,
                tone = if (banner.ok) BannerTone.SUCCESS else BannerTone.CRITICAL,
                onDismiss = dismiss,
            )
            paused && essentials -> MetaPromoBanner(
                text = stringResource(R.string.home_banner_paused),
                tone = BannerTone.WARNING,
                actionLabel = stringResource(R.string.action_resume),
                onAction = onResume,
            )
            !essentials -> MetaPromoBanner(
                text = stringResource(R.string.home_banner_essentials),
                tone = BannerTone.INFO,
                actionLabel = stringResource(R.string.home_setup),
                onAction = onSetup,
            )
            home.stepsLeft != null -> MetaPromoBanner(
                text = stringResource(R.string.home_banner_setup, home.stepsLeft),
                tone = BannerTone.INFO,
                actionLabel = stringResource(R.string.home_setup),
                onAction = onSetup,
            )
        }

        MetaShowcaseHeroCard(
            look = home.look,
            accent = accent,
            badgeText = stringResource(badgeLabel),
            badgeTone = badgeTone,
            onClick = press.takeIf { home.primary == Primary.TALK || home.primary == Primary.SEND },
            onClickLabel = label,
        ) {
            BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                val side = minOf(196.dp, (maxWidth - 24.dp).coerceAtLeast(112.dp))
                MuseAvatar(home.look, Modifier.padding(vertical = MetaSpace.xs).size(side))
            }
        }

        Text(
            text = stringResource(home.phase),
            style = MetaType.headingMd,
            color = palette.inkDeep,
            modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        )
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
                MetaDestructiveButton(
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

        MetaSurfaceCard(onClick = toggle) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(stringResource(R.string.home_card_avatar_title), style = MetaType.bodyMdBold, color = palette.inkDeep)
                MetaBadgeChip(
                    text = stringResource(if (resident) R.string.diag_cap_ready else R.string.state_off),
                    tone = if (resident) BadgeTone.SUCCESS else BadgeTone.NEUTRAL,
                )
            }
            Text(
                text = stringResource(if (resident) R.string.avatar_hide else R.string.avatar_show),
                style = MetaType.bodySm,
                color = palette.ink2,
            )
        }

        MetaSurfaceCard {
            MetaActionRow(
                title = stringResource(R.string.home_card_diag_title),
                subtitle = stringResource(R.string.home_card_diag_body),
                onClick = details,
                outward = false,
            )
        }

        MetaSurfaceCard(
            onClick = {
                when {
                    running -> quit()
                    !essentials -> onSetup()
                    else -> press()
                }
            },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(stringResource(R.string.home_card_link_title), style = MetaType.bodyMdBold, color = palette.inkDeep)
                MetaBadgeChip(
                    text = stringResource(if (running) R.string.home_card_link_running else R.string.home_card_link_stopped),
                    tone = if (running) BadgeTone.SUCCESS else BadgeTone.NEUTRAL,
                )
            }
            Text(stringResource(home.phase), style = MetaType.bodySm, color = palette.ink2)
        }
    }
}

private fun heroBadge(home: HomeModel, running: Boolean, paused: Boolean, essentials: Boolean): Pair<Int, BadgeTone> = when {
    home.look.working -> R.string.home_badge_working to BadgeTone.ATTENTION
    home.talking -> R.string.home_badge_talking to BadgeTone.OCULUS
    home.problem -> R.string.home_badge_pairing to BadgeTone.CRITICAL
    paused && essentials -> R.string.home_badge_paused to BadgeTone.WARNING
    !essentials -> R.string.home_badge_setup to BadgeTone.NEUTRAL
    !running -> R.string.home_badge_offline to BadgeTone.NEUTRAL
    home.look.mode == MuseMode.IDLE -> R.string.home_badge_ready to BadgeTone.SUCCESS
    else -> R.string.home_badge_connecting to BadgeTone.ATTENTION
}
