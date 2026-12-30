// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.a11y

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import gg.amshivang.swoop.link.MuseLinkService
import gg.amshivang.swoop.swoop
import gg.amshivang.swoop.talk.TalkActivity
import gg.amshivang.swoop.talk.TalkTrigger
import gg.amshivang.swoop.ui.Language

/**
 * Swoop's hands and eyes on Android. It watches for payment windows and times the settle wait; reading and
 * acting happen in [AccessibilityPhone] when a Muse command asks for it.
 */
class PilotAccessibilityService : AccessibilityService() {
    val cursor = MuseCursor(this)
    internal var companionFace: MuseCompanion? = null
        private set
    @Volatile var lastEventMs: Long = 0
        private set

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(Language.wrap(newBase))
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        if (PaymentStop.matchesAny(visibleWindowPackages())) {
            stopForPayment()
            return
        }
        PaymentStop.dismiss(this)
        current = this
        companionFace?.stop()
        companionFace = MuseCompanion(this).also { it.start() }
        lastEventMs = SystemClock.uptimeMillis()
        // Accessibility services are started by the system after a reboot and may start the link from the background.
        val prefs = swoop.prefs
        if (prefs.agreed.value && prefs.shouldRun && !MuseLinkService.running.value && !MuseLinkService.start(this, withMicrophone = false)) {
            // Android refused the background start: an accessibility service may open an activity, and the
            // invisible TalkActivity starts the link from the foreground.
            runCatching {
                startActivity(TalkTrigger.intent(this).putExtra(TalkActivity.EXTRA_START_ONLY, true))
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        lastEventMs = SystemClock.uptimeMillis()
        if (current !== this || event == null) return
        val type = event.eventType
        val hit = PaymentStop.matches(type, event.packageName) ||
            ((type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || type == AccessibilityEvent.TYPE_WINDOWS_CHANGED) &&
                PaymentStop.matchesAny(visibleWindowPackages()))
        if (!hit) return
        stopForPayment()
    }

    private fun stopForPayment() {
        MuseLinkService.instance?.stopWorkNow()
        // Preserve shouldRun so the owner can restart the link by re-enabling accessibility.
        disableSelf()
        clear()
        stopService(Intent(this, MuseLinkService::class.java))
        runCatching { PaymentStop.remind(this) }
    }

    private fun visibleWindowPackages(): Set<String> {
        val fromWindows = runCatching { windows }.getOrDefault(emptyList())
            .filter { it.type != AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY && it.type != AccessibilityWindowInfo.TYPE_INPUT_METHOD }
            .mapNotNull { it.root?.packageName?.toString() }
        return fromWindows.toSet() + setOfNotNull(rootInActiveWindow?.packageName?.toString())
    }

    override fun onInterrupt() = cursor.clear()

    override fun onUnbind(intent: Intent?): Boolean {
        clear()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        clear()
        super.onDestroy()
    }

    private fun clear() {
        companionFace?.stop()
        companionFace = null
        cursor.clear()
        if (current === this) current = null
    }

    companion object {
        /** The connected service, or null while the owner has it turned off. */
        @Volatile var current: PilotAccessibilityService? = null
            private set
    }
}
