// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.core.plan

import gg.amshivang.swoop.core.command.FakeClock
import gg.amshivang.swoop.core.command.FakePhone
import gg.amshivang.swoop.core.command.LauncherApp
import gg.amshivang.swoop.core.command.OwnerPolicy
import gg.amshivang.swoop.core.command.PhoneActions
import gg.amshivang.swoop.core.command.ScreenSnapshot
import gg.amshivang.swoop.core.command.TextField
import gg.amshivang.swoop.core.plan.RunReport.Outcome
import gg.amshivang.swoop.core.plan.RunReport.Reason
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class PlanExecutorTest {
    private val clock = FakeClock()
    private val phone = FakePhone(clock)
    private var policy = OwnerPolicy()
    private val executor = PlanExecutor(phone, clock, owner = { policy })

    private suspend fun run(text: String) = executor.run(PlanText.parse(text), clock.now + 60_000)

    @Test
    fun homeAndOpenCheckThemselves() = runTest {
        val start = clock.now
        val report = run("ADVPILOT 1\nHOME\nOPEN Nope | Chrome\nEND")
        assertEquals(Outcome.VERIFIED, report.outcome)
        assertEquals(listOf("com.android.chrome"), phone.launched)
        assertEquals(500L, clock.now - start)
        assertEquals(Reason.APP_NOT_FOUND, run("ADVPILOT 1\nOPEN Nope\nEND").reason)
    }

    @Test
    fun seeMustFindTheLabelOnAChangedScreen() = runTest {
        phone.show("Save" to (100.0 to 100.0))
        val nothing = run("ADVPILOT 1\nTAP Save\nSEE Save\nEND")
        assertEquals(Reason.NOT_SEEN, nothing.reason)
        assertEquals(1, nothing.failedStep)
        phone.onTap = { _, _ -> phone.show("Saved" to (100.0 to 100.0)) }
        phone.show("Save" to (100.0 to 100.0))
        assertEquals(Outcome.VERIFIED, run("ADVPILOT 1\nTAP Save\nSEE Saved\nEND").outcome)
    }

    @Test
    fun tapsNeedOneClearTarget() = runTest {
        phone.show("OK" to (100.0 to 100.0), "OK" to (100.0 to 400.0))
        assertEquals(Reason.LABEL_AMBIGUOUS, run("ADVPILOT 1\nTAP OK\nEND").reason)
        assertEquals(Reason.LABEL_NOT_FOUND, run("ADVPILOT 1\nTAP Cancel\nEND").reason)
    }

    @Test
    fun typingAndEnterAreLeftUncheckedWithoutSee() = runTest {
        phone.field = TextField("", -1, -1)
        val report = run("ADVPILOT 1\nTYPE hello\nENTER\nEND")
        assertEquals(Reason.NOTHING_CHECKED, report.reason)
        assertEquals("hello", phone.field!!.text)
        assertEquals(
            "plan not verified (nothingChecked): every step ran (2 in all), but the last action was not checked with SEE. " +
                "Look with phone.screen before running any of them again.",
            report.failureText(2),
        )
    }

    @Test
    fun theOwnersBlocksAndPauseStopAPlan() = runTest {
        policy = OwnerPolicy(blockedPackages = setOf("com.android.chrome"))
        val open = run("ADVPILOT 1\nOPEN Chrome\nEND")
        assertEquals(Reason.POLICY, open.reason)
        assertEquals(0, open.failedStep)
        assertEquals(emptyList(), phone.launched)

        // A tap that lands in a blocked app: the next step does not read it.
        phone.show("Link" to (100.0 to 100.0))
        phone.onTap = { _, _ ->
            phone.pkg = "com.android.chrome"
            phone.show("Search" to (100.0 to 100.0))
        }
        val landed = run("ADVPILOT 1\nTAP Link\nTAP Search\nEND")
        assertEquals(Reason.POLICY, landed.reason)
        assertEquals(1, landed.failedStep)
        assertEquals(1, phone.taps.size)

        policy = OwnerPolicy(paused = true)
        phone.pkg = "com.example.app"
        assertEquals(Reason.POLICY, run("ADVPILOT 1\nHOME\nEND").reason)
        assertEquals(emptyList(), phone.globals)
    }

    @Test
    fun deadlineAndCancelStopTheRun() = runTest {
        phone.show("A" to (100.0 to 100.0))
        assertEquals(Reason.DEADLINE, executor.run(PlanText.parse("ADVPILOT 1\nWAIT 1\nSEE B\nEND"), clock.now + 500).reason)
        val stopped = PlanExecutor(phone, clock).also { it.cancel() }
        assertEquals(Reason.CANCELLED, stopped.run(PlanText.parse("ADVPILOT 1\nHOME\nEND"), clock.now + 60_000).reason)
    }

    @Test
    fun verifyWindowPollsActivePackageInsteadOfSnapshotting() = runTest {
        var snapshots = 0
        var activeChecks = 0
        var visibleChecks = 0
        var launchAt = Long.MAX_VALUE
        fun currentPkg() = if (clock.now >= launchAt + 450) "com.android.chrome" else "com.example.app"
        val counting = object : PhoneActions by phone {
            override fun activePackage(): String {
                activeChecks++
                return currentPkg()
            }
            override fun visiblePackages(): Set<String> {
                visibleChecks++
                return setOf(currentPkg())
            }
            override suspend fun launch(app: LauncherApp): Boolean {
                launchAt = clock.now
                phone.launched += app.packageName
                phone.changed()
                return true
            }
            override suspend fun snapshot(): ScreenSnapshot {
                snapshots++
                return ScreenSnapshot(411.0, 914.0, phone.items.toList(), currentPkg(), false, setOf(currentPkg()))
            }
        }
        val report = PlanExecutor(counting, clock, owner = { policy }).run(PlanText.parse("ADVPILOT 1\nOPEN Chrome\nEND"), clock.now + 60_000)
        assertEquals(Outcome.VERIFIED, report.outcome)
        assertEquals(1, snapshots)
        assertTrue(activeChecks >= 4, "expected polling via activePackage, got $activeChecks")
        assertTrue(visibleChecks >= 4, "expected policy checks via visiblePackages, got $visibleChecks")
    }
}
