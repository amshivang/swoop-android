// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.talk

import android.Manifest
import android.app.Activity
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.WindowManager
import androidx.annotation.RequiresApi
import gg.amshivang.swoop.link.MuseLinkService
import gg.amshivang.swoop.swoop
import gg.amshivang.swoop.ui.MainActivity

/**
 * An invisible activity that exists for one moment: Android lets a foreground service take the microphone only
 * while its app is on screen, so the talk press passes through here after a reboot, from the notification and
 * from the Assist gesture (DESIGN.md 8.2; the gesture arrives through the exported AssistEntry alias). It closes
 * as soon as the service holds the microphone.
 */
class TalkActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window?.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handler.removeCallbacksAndMessages(null)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val viaAssist = intent?.component?.className == ASSIST_ENTRY || intent?.action == Intent.ACTION_ASSIST
        if (viaAssist && !assistAllowed()) {
            finish()
            return
        }
        val ready = swoop.prefs.agreed.value && swoop.pairing.paired.value &&
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (!ready) {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            finish()
            return
        }
        val startOnly = !viaAssist && intent?.getBooleanExtra(EXTRA_START_ONLY, false) == true
        if (!MuseLinkService.start(this, withMicrophone = true, talk = !startOnly)) {
            finish()
            return
        }
        val deadline = SystemClock.uptimeMillis() + HOLD_MS
        handler.post(object : Runnable {
            override fun run() {
                if (MuseLinkService.micReady.value ||
                    MuseLinkService.micFallback.value ||
                    SystemClock.uptimeMillis() >= deadline
                ) {
                    finish()
                } else {
                    handler.postDelayed(this, POLL_MS)
                }
            }
        })
    }

    /**
     * The exported Assist entry talks only when Swoop is the owner's assistant and the owner has not quit the
     * link: anything else could start it with an explicit intent.
     */
    internal fun assistAllowed(): Boolean = isAssistAllowed(this, intent, swoop.prefs.shouldRun)

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    companion object {
        /** Starts the link (with the microphone) without a talk turn: used after a reboot. */
        const val EXTRA_START_ONLY = "start_only"
        /** The manifest's activity-alias for the Assist gesture. */
        private const val ASSIST_ENTRY = "gg.amshivang.swoop.talk.AssistEntry"
        /** Longest time the invisible activity stays, should the service be slow to start. */
        private const val HOLD_MS = 1_500L
        private const val POLL_MS = 50L

        internal fun isAssistAllowed(
            context: Context,
            intent: Intent?,
            shouldRun: Boolean,
            sdkInt: Int = Build.VERSION.SDK_INT,
        ): Boolean {
            if (intent?.action != Intent.ACTION_ASSIST || !shouldRun) return false
            if (sdkInt >= Build.VERSION_CODES.Q && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                return hasAssistantRole(context)
            }
            val resolver = context.contentResolver
            val active = Settings.Secure.getString(resolver, "assistant")?.takeIf { it.isNotBlank() }
                ?: Settings.Secure.getString(resolver, "voice_interaction_service")?.takeIf { it.isNotBlank() }
                ?: return false
            val pkg = context.packageName
            return ComponentName.unflattenFromString(active)?.packageName == pkg || active == pkg
        }

        @RequiresApi(Build.VERSION_CODES.Q)
        private fun hasAssistantRole(context: Context): Boolean =
            context.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_ASSISTANT) == true
    }
}
