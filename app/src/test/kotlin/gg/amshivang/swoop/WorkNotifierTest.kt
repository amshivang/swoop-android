// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop

import android.Manifest
import android.app.NotificationManager
import gg.amshivang.swoop.core.cue.TalkPhase
import gg.amshivang.swoop.core.cue.WorkCue
import gg.amshivang.swoop.cue.Notifications
import gg.amshivang.swoop.cue.WorkNotifier
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowSystemClock

@RunWith(RobolectricTestRunner::class)
class WorkNotifierTest {
    private val app = RuntimeEnvironment.getApplication()
    private val manager by lazy { app.getSystemService(NotificationManager::class.java) }

    @Before
    fun setUp() {
        Notifications.createChannels(app)
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        app.swoop.status.working.value = false
        app.swoop.status.banner.value = null
        app.swoop.status.appInFront.value = false
        app.swoop.status.talk.value = TalkPhase.IDLE
        ShadowSystemClock.advanceBy(Duration.ofSeconds(10))
    }

    @After
    fun tearDown() {
        app.swoop.status.working.value = false
        app.swoop.status.banner.value = null
        app.swoop.status.appInFront.value = false
        app.swoop.status.talk.value = TalkPhase.IDLE
    }

    @Test
    fun postsWorkingAndDoneNotificationWhenAppIsInBackground() {
        val notifier = WorkNotifier(app)
        val notifShadow = shadowOf(manager)

        // Reading screen alone is not a job.
        notifier.started("phone.screen")
        assertFalse(app.swoop.status.working.value)
        assertNull(notifShadow.getNotification(Notifications.ID_WORK))

        notifier.started("phone.tap")
        assertTrue(app.swoop.status.working.value)
        assertNotNull(notifShadow.getNotification(Notifications.ID_WORK))

        ShadowSystemClock.advanceBy(Duration.ofSeconds(1))
        notifier.finished("phone.tap", ok = true)
        notifier.tick()
        assertTrue(app.swoop.status.working.value)
        assertNull(notifShadow.getNotification(Notifications.ID_RESULT))

        ShadowSystemClock.advanceBy(Duration.ofMillis((WorkCue.QUIET_S * 1000).toLong() + 200L))
        notifier.tick()

        assertFalse(app.swoop.status.working.value)
        assertNull(notifShadow.getNotification(Notifications.ID_WORK))
        assertNull(app.swoop.status.banner.value)
        val result = notifShadow.getNotification(Notifications.ID_RESULT)
        assertNotNull(result)
        assertEquals(app.getString(R.string.result_done), result.extras.getString("android.title"))
    }

    @Test
    fun showsInAppBannerInsteadOfNotificationWhenAppIsInFront() {
        app.swoop.status.appInFront.value = true
        val notifier = WorkNotifier(app)
        val notifShadow = shadowOf(manager)

        notifier.started("phone.open")
        ShadowSystemClock.advanceBy(Duration.ofSeconds(1))
        notifier.finished("phone.open", ok = true)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(7))
        notifier.tick()

        assertNull(notifShadow.getNotification(Notifications.ID_RESULT))
        val banner = app.swoop.status.banner.value
        assertNotNull(banner)
        assertTrue(banner!!.ok)
        assertEquals(app.getString(R.string.result_done), banner.title)
        assertEquals(app.getString(R.string.result_done_body), banner.body)
    }

    @Test
    fun stoppedResetsWorkCueAndSuppressesLateReplyAndStaleFinish() {
        val notifier = WorkNotifier(app)
        val notifShadow = shadowOf(manager)

        notifier.started("phone.tap")
        assertTrue(app.swoop.status.working.value)
        assertNotNull(notifShadow.getNotification(Notifications.ID_WORK))

        notifier.finished("phone.tap", ok = true)
        notifier.stopped()

        assertFalse(app.swoop.status.working.value)
        assertNull(notifShadow.getNotification(Notifications.ID_WORK))

        // A late reply arriving after Stop must not revive the stopped job or post a result.
        ShadowSystemClock.advanceBy(Duration.ofSeconds(1))
        notifier.replied("Late answer after stop")
        ShadowSystemClock.advanceBy(Duration.ofSeconds(8))
        notifier.tick()

        assertNull(notifShadow.getNotification(Notifications.ID_RESULT))
        assertNull(app.swoop.status.banner.value)

        // A fresh job after stopped() begins cleanly again.
        notifier.started("phone.type")
        assertTrue(app.swoop.status.working.value)
        assertNotNull(notifShadow.getNotification(Notifications.ID_WORK))
    }

    @Test
    fun screenReadSuppressesEarlierReplyAndReplyBeforeEndIsIgnored() {
        val notifier = WorkNotifier(app)
        val notifShadow = shadowOf(manager)

        notifier.replied("Orphan reply before any job")
        notifier.started("phone.tap")
        notifier.replied("Reply while job still active before end")
        ShadowSystemClock.advanceBy(Duration.ofSeconds(1))
        notifier.finished("phone.tap", ok = true)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(1))
        notifier.replied("Intermediate reply")
        // phone.screen calls cue.invoked(), clearing pre-screen replies.
        notifier.started("phone.screen")
        ShadowSystemClock.advanceBy(Duration.ofSeconds(7))
        notifier.tick()

        val result = notifShadow.getNotification(Notifications.ID_RESULT)
        assertNotNull(result)
        assertEquals(app.getString(R.string.result_done), result.extras.getString("android.title"))
    }

    @Test
    fun suppressesResultCueWhileListening() {
        app.swoop.status.talk.value = TalkPhase.LISTENING
        val notifier = WorkNotifier(app)
        val notifShadow = shadowOf(manager)

        notifier.started("phone.tap")
        ShadowSystemClock.advanceBy(Duration.ofSeconds(1))
        notifier.finished("phone.tap", ok = true)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(7))
        notifier.tick()

        assertFalse(app.swoop.status.working.value)
        assertNull(notifShadow.getNotification(Notifications.ID_WORK))
        assertNull(notifShadow.getNotification(Notifications.ID_RESULT))
        assertNull(app.swoop.status.banner.value)
    }
}
