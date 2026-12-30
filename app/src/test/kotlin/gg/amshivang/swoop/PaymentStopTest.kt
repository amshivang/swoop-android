// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop

import android.app.NotificationManager
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import gg.amshivang.swoop.a11y.PaymentStop
import gg.amshivang.swoop.cue.Notifications
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class PaymentStopTest {
    private val payPay = "jp.ne.paypay.android.app"
    private val windowState = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
    private val windowsChanged = AccessibilityEvent.TYPE_WINDOWS_CHANGED

    @Test fun onlyPayPayWindowTriggersStop() {
        assertTrue(PaymentStop.matches(windowState, StringBuilder(payPay)))
        assertTrue(PaymentStop.matches(windowsChanged, payPay))
        assertFalse(PaymentStop.matches(windowState, null))
        assertFalse(PaymentStop.matches(windowsChanged, "$payPay.other"))
        assertFalse(PaymentStop.matches(windowState, "com.android.settings"))
        assertFalse(PaymentStop.matches(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED, payPay))
    }

    @Test fun matchesAnyDetectsPayPayAcrossVisibleWindows() {
        assertTrue(PaymentStop.matchesAny(listOf("com.android.settings", payPay)))
        assertFalse(PaymentStop.matchesAny(listOf("com.android.settings", "$payPay.other", null)))
        assertFalse(PaymentStop.matchesAny(emptySet()))
    }

    @Test fun reminderOpensAccessibilitySettingsAndClearsOnReconnect() {
        val app = RuntimeEnvironment.getApplication()
        Notifications.createChannels(app)
        val manager = shadowOf(app.getSystemService(NotificationManager::class.java))
        PaymentStop.remind(app)
        val reminder = manager.getNotification(PaymentStop.ID)
        assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS, shadowOf(reminder.contentIntent).savedIntent.action)
        PaymentStop.dismiss(app)
        assertNull(manager.getNotification(PaymentStop.ID))
    }
}
