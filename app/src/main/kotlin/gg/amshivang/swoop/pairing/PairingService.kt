// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.pairing

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import gg.amshivang.swoop.R
import gg.amshivang.swoop.cue.Notifications
import gg.amshivang.swoop.ui.Language
import gg.amshivang.swoop.ui.MainActivity
import kotlinx.coroutines.withTimeout

/** Android blocks network access for cached apps while the owner switches to Muse. */
class PairingService : Service() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(Language.wrap(newBase))
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(this, Notifications.CHANNEL_LINK)
            .setSmallIcon(R.drawable.ic_talk)
            .setContentTitle(getString(R.string.pair_title))
            .setContentText(getString(R.string.mac_title))
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(Notifications.ID_PAIRING, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE)
        } else {
            startForeground(Notifications.ID_PAIRING, notification)
        }
        active = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_NOT_STICKY

    override fun onTimeout(startId: Int) { stopSelf() }

    override fun onTimeout(startId: Int, fgsType: Int) { stopSelf() }

    override fun onDestroy() {
        active = false
        super.onDestroy()
    }

    companion object {
        @Volatile var active = false
            private set

        suspend fun duringSetup(context: Context, block: suspend () -> Unit) {
            val app = context.applicationContext
            val intent = Intent(app, PairingService::class.java)
            // Start from the visible pairing screen only. Never pass credentials through an Intent.
            checkNotNull(app.startService(intent))
            try {
                // Leave margin before Android's three-minute shortService deadline.
                withTimeout(150_000) { block() }
            } finally {
                app.stopService(intent)
            }
        }
    }
}
