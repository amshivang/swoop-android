// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop

import android.app.role.RoleManager
import android.content.Intent
import android.os.Build
import android.provider.Settings
import gg.amshivang.swoop.a11y.PaymentStop
import gg.amshivang.swoop.link.MuseLinkService
import gg.amshivang.swoop.talk.TalkActivity
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class TalkSafetyTest {
    private val app = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        app.swoop.prefs.shouldRun = true
        app.swoop.prefs.setAgreed(false)
        app.swoop.prefs.setPaused(false)
        app.swoop.prefs.setBlocked(emptySet())
        Settings.Secure.putString(app.contentResolver, "assistant", null)
        Settings.Secure.putString(app.contentResolver, "voice_interaction_service", null)
    }

    @After
    fun tearDown() {
        app.swoop.prefs.shouldRun = false
        app.swoop.prefs.setAgreed(false)
        app.swoop.prefs.setPaused(false)
        app.swoop.prefs.setBlocked(emptySet())
    }

    @Config(sdk = [Build.VERSION_CODES.P])
    @Test
    fun api28AssistRequiresMatchingSecureSettingAndShouldRun() {
        val assist = Intent(Intent.ACTION_ASSIST)
        assertFalse(TalkActivity.isAssistAllowed(app, null, shouldRun = true, sdkInt = Build.VERSION_CODES.P))
        assertFalse(TalkActivity.isAssistAllowed(app, Intent(Intent.ACTION_MAIN), shouldRun = true, sdkInt = Build.VERSION_CODES.P))
        assertFalse(TalkActivity.isAssistAllowed(app, assist, shouldRun = false, sdkInt = Build.VERSION_CODES.P))
        assertFalse(TalkActivity.isAssistAllowed(app, assist, shouldRun = true, sdkInt = Build.VERSION_CODES.P))

        Settings.Secure.putString(app.contentResolver, "assistant", "com.other.assistant/.AssistActivity")
        assertFalse(TalkActivity.isAssistAllowed(app, assist, shouldRun = true, sdkInt = Build.VERSION_CODES.P))

        // Non-blank assistant pointing elsewhere must not fall back to voice_interaction_service.
        Settings.Secure.putString(app.contentResolver, "voice_interaction_service", "${app.packageName}/.VoiceService")
        assertFalse(TalkActivity.isAssistAllowed(app, assist, shouldRun = true, sdkInt = Build.VERSION_CODES.P))

        Settings.Secure.putString(app.contentResolver, "assistant", "")
        assertTrue(TalkActivity.isAssistAllowed(app, assist, shouldRun = true, sdkInt = Build.VERSION_CODES.P))

        Settings.Secure.putString(app.contentResolver, "voice_interaction_service", null)
        Settings.Secure.putString(app.contentResolver, "assistant", "${app.packageName}/gg.amshivang.swoop.talk.AssistEntry")
        assertTrue(TalkActivity.isAssistAllowed(app, assist, shouldRun = true, sdkInt = Build.VERSION_CODES.P))

        Settings.Secure.putString(app.contentResolver, "assistant", app.packageName)
        assertTrue(TalkActivity.isAssistAllowed(app, assist, shouldRun = true, sdkInt = Build.VERSION_CODES.P))
    }

    @Config(sdk = [35])
    @Test
    fun api29PlusRequiresAssistantRoleAndFinishesWithoutStartingServiceWhenDenied() {
        val roleManager = app.getSystemService(RoleManager::class.java)
        val shadowRole = shadowOf(roleManager)
        val assist = Intent(Intent.ACTION_ASSIST).setClassName(app.packageName, "gg.amshivang.swoop.talk.AssistEntry")

        assertFalse(TalkActivity.isAssistAllowed(app, assist, shouldRun = true))

        val deniedController = Robolectric.buildActivity(TalkActivity::class.java, assist).create()
        val deniedActivity = deniedController.get()
        assertFalse(deniedActivity.assistAllowed())
        assertTrue(deniedActivity.isFinishing)
        assertFalse(MuseLinkService.running.value)
        deniedController.destroy()

        shadowRole.addHeldRole(RoleManager.ROLE_ASSISTANT)
        assertTrue(TalkActivity.isAssistAllowed(app, assist, shouldRun = true))
        assertFalse(TalkActivity.isAssistAllowed(app, assist, shouldRun = false))
        shadowRole.removeHeldRole(RoleManager.ROLE_ASSISTANT)
    }

    @Test
    fun museLinkServicePolicyEnforcesConsentPauseAndPaymentBlocks() {
        val controller = Robolectric.buildService(MuseLinkService::class.java).create()
        try {
            val service = controller.get()
            assertTrue(service.ownerPolicy().paused)
            assertTrue(service.ownerPolicy().blocksAny(PaymentStop.packages))

            app.swoop.prefs.setAgreed(true)
            assertFalse(service.ownerPolicy().paused)

            app.swoop.prefs.setPaused(true)
            assertTrue(service.ownerPolicy().paused)

            app.swoop.prefs.setPaused(false)
            app.swoop.prefs.setBlocked(setOf("com.bank.secure"))
            val policy = service.ownerPolicy()
            assertTrue(policy.blocksAny(setOf("com.bank.secure")))
            assertTrue(policy.blocksAny(PaymentStop.packages))
            if (BuildConfig.DEBUG) {
                assertFalse(policy.blocksAny(setOf(app.packageName)))
            } else {
                assertTrue(policy.blocksAny(setOf(app.packageName)))
            }
        } finally {
            controller.destroy()
        }
    }
}
