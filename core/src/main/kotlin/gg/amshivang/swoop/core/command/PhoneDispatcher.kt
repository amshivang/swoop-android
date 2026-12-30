// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.core.command

import gg.amshivang.swoop.core.command.ActionResults.Companion.fail
import gg.amshivang.swoop.core.link.GadgetTools
import gg.amshivang.swoop.core.plan.PlanExecutor
import gg.amshivang.swoop.core.plan.PlanText
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonPrimitive

/** Told when Muse starts and ends a command, for the working and finished cues. */
interface CommandListener {
    fun started(command: String) {}
    fun finished(command: String, ok: Boolean) {}

    object None : CommandListener
}

/**
 * Carries out Muse's `phone.*`, `camera.capture` and `device.health` calls on [phone], one at a time in arrival
 * order, and answers with the iPhone's result shapes. `device.guide` is answered by the session itself.
 */
class PhoneDispatcher(
    private val phone: PhoneActions,
    private val clock: Clock,
    private val owner: () -> OwnerPolicy = { OwnerPolicy() },
    museConnected: () -> Boolean = { true },
    upload: suspend (ByteArray) -> String? = { null },
    private val listener: CommandListener = CommandListener.None,
    val trace: CommandTrace = CommandTrace(),
) {
    private val gate = CommandGate()
    private val results = ActionResults(phone, clock, owner)
    private val actions = ActionCommands(phone, clock, results, owner)
    private val typing = TypeCommand(phone, clock, results, actions, owner)
    private val screens = ScreenCommands(phone, results, owner, museConnected, upload)
    private val stopLock = Any()
    private var running: Deferred<JsonObject>? = null
    private var stopGeneration = 0L

    suspend fun handle(command: String, params: JsonObject): JsonObject {
        if (command == "device.health") return screens.health()
        if (command !in GadgetTools.names) return fail("unknown command: $command")
        val arrived = clock.nowMs()
        val (ticket, expectedGen) = synchronized(stopLock) {
            gate.reserve(CommandLimits.queueLimitMs(GadgetTools.timeoutSeconds(command), command)) to stopGeneration
        }
        if (!gate.enter(ticket)) {
            val error = when (ticket.expireReason) {
                CommandGate.ExpireReason.STOPPED -> "stopped by the owner"
                CommandGate.ExpireReason.MUSE_GONE -> "Muse disconnected"
                CommandGate.ExpireReason.TIMEOUT, null -> "another phone action is still running (queue timeout)"
            }
            return noted(command, arrived, fail(error))
        }
        var ok = false
        var started = false
        return try {
            val blocked = if (synchronized(stopLock) { stopGeneration != expectedGen }) {
                fail("stopped by the owner")
            } else {
                notAllowed(command)
            }
            if (blocked != null) {
                noted(command, arrived, blocked)
            } else {
                listener.started(command)
                started = true
                val result = stoppable(expectedGen) { perform(command, Params(params), arrived) }
                ok = result["ok"]?.jsonPrimitive?.boolean == true
                noted(command, arrived, result)
            }
        } finally {
            try {
                if (started) listener.finished(command, ok)
            } finally {
                gate.leave()
            }
        }
    }

    /** The owner pressed Stop: the running command ends and the waiting ones are dropped. */
    fun stopAll() {
        val toCancel = synchronized(stopLock) {
            stopGeneration++
            gate.expireAll(CommandGate.ExpireReason.STOPPED)
            running
        }
        toCancel?.cancel()
    }

    /** Muse went away: what waits in line would run for no one. */
    fun museGone() = gate.expireAll(CommandGate.ExpireReason.MUSE_GONE)

    private fun noted(command: String, arrived: Long, result: JsonObject): JsonObject {
        val ok = result["ok"]?.jsonPrimitive?.boolean == true
        val error = (result["error"] as? JsonPrimitive)?.content
        trace.note(CommandTrace.Entry(command, ok, CommandTrace.code(if (ok) null else error), clock.nowMs() - arrived, arrived))
        return result
    }

    private fun notAllowed(command: String): JsonObject? {
        if (!phone.readiness().accessibility) return fail(NOT_READY)
        val policy = owner()
        if (policy.paused) return fail("paused by the owner")
        // Leaving a blocked app is allowed; its screen is still never read (ActionResults.readable).
        val leaves = command == "phone.home" || command == "phone.back" || command == "phone.open"
        if (!leaves && policy.blocksAny(phone.visiblePackages())) return fail(ActionCommands.BLOCKED)
        return null
    }

    private suspend fun stoppable(expectedGen: Long, work: suspend () -> JsonObject): JsonObject = coroutineScope {
        val job = async(start = CoroutineStart.LAZY) { work() }
        val stoppedBeforeStart = synchronized(stopLock) {
            if (stopGeneration != expectedGen) {
                true
            } else {
                running = job
                false
            }
        }
        if (stoppedBeforeStart) {
            job.cancel()
            return@coroutineScope fail("stopped by the owner")
        }
        try {
            job.await()
        } catch (e: CancellationException) {
            val wasStopped = synchronized(stopLock) { stopGeneration != expectedGen }
            if (!currentCoroutineContext().isActive || !wasStopped) throw e
            fail("stopped by the owner")
        } finally {
            synchronized(stopLock) {
                if (running === job) running = null
            }
        }
    }

    private suspend fun perform(command: String, p: Params, arrived: Long): JsonObject = when (command) {
        "phone.screen" -> screens.screen(p)
        "camera.capture" -> screens.capture(p)
        "phone.tap" -> actions.tap(p)
        "phone.type" -> typing.run(p)
        "phone.key" -> actions.key(p)
        "phone.swipe" -> actions.swipe(p)
        "phone.back" -> actions.back()
        "phone.home" -> actions.home()
        "phone.open" -> actions.open(p)
        "phone.run" -> runPlan(p, arrived)
        else -> fail("unknown command: $command")
    }

    private suspend fun runPlan(p: Params, arrived: Long): JsonObject {
        val text = p.string("plan") ?: return fail("phone.run requires plan")
        val plan = try {
            PlanText.parse(text)
        } catch (e: PlanText.ParseError) {
            return fail("invalid plan: ${e.message}")
        }
        val limit = CommandLimits.planLimitMs(GadgetTools.timeoutSeconds("phone.run") ?: 120.0, clock.nowMs() - arrived)
        val start = clock.nowMs()
        val executor = PlanExecutor(phone, clock, owner)
        val report = try {
            executor.run(plan, start + limit)
        } catch (e: CancellationException) {
            executor.cancel()
            throw e
        }
        val fields = mapOf(
            "outcome" to JsonPrimitive(report.outcome.wire),
            "reason" to JsonPrimitive(report.reason.wire),
            "failed_step" to (report.failedStep?.let { JsonPrimitive(it) } ?: JsonNull),
        )
        return results.finish(start, null, fields, verified = report.outcome.wire == "verified",
            error = report.failureText(plan.steps.size))
    }

    companion object {
        const val NOT_READY = "Android not ready: turn on Swoop in Settings > Accessibility"
    }
}
