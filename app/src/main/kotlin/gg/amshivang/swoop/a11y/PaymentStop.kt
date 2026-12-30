// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.a11y

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import gg.amshivang.swoop.R
import gg.amshivang.swoop.cue.Notifications

internal object PaymentStop {
    const val ID = 4
    val packages = setOf("jp.ne.paypay.android.app")

    fun matches(type: Int, name: CharSequence?) =
        (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || type == AccessibilityEvent.TYPE_WINDOWS_CHANGED) &&
            matchesPackage(name)

    fun matchesPackage(name: CharSequence?) = name != null && name.toString() in packages

    fun matchesAny(visiblePackages: Collection<String?>) = visiblePackages.any { it != null && it in packages }

    fun remind(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (!manager.areNotificationsEnabled()) return
        val settings = PendingIntent.getActivity(
            context,
            ID,
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val body = context.getString(R.string.payment_stop_body)
        manager.notify(ID, Notification.Builder(context, Notifications.CHANNEL_RESULT)
            .setSmallIcon(R.drawable.ic_talk)
            .setContentTitle(context.getString(R.string.payment_stop_title))
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setContentIntent(settings)
            .setOnlyAlertOnce(true)
            .build())
    }

    fun dismiss(context: Context) = context.getSystemService(NotificationManager::class.java).cancel(ID)
}
