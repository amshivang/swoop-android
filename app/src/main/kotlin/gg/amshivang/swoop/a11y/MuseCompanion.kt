package gg.amshivang.swoop.a11y

import android.app.KeyguardManager
import android.content.*
import android.graphics.*
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.*
import android.view.WindowManager.LayoutParams as Params
import gg.amshivang.swoop.AvatarSize
import gg.amshivang.swoop.R
import gg.amshivang.swoop.avatar.*
import gg.amshivang.swoop.core.cue.TalkPhase
import gg.amshivang.swoop.link.MuseLinkService
import gg.amshivang.swoop.swoop
import gg.amshivang.swoop.talk.TalkTrigger
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

internal class MuseCompanion(private val service: PilotAccessibilityService) : View(service) {
    private val app = service.swoop
    private val wm = service.getSystemService(WindowManager::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val display = DisplayInfo(service)
    private val position = service.getSharedPreferences("avatar_position", Context.MODE_PRIVATE)
    private var fx = position.getFloat("x", 1f)
    private var fy = position.getFloat("y", .23f)
    private var tucked = position.getBoolean("tucked", false)
    private var peeking = false
    private var suppressed = false
    private var lastOk = false
    private var lastAllowed = false
    private var lastWorking = false
    private var lastLoggedGate: String? = null
    private var stopped = false
    private var intentionalHide = false
    private var retryCount = 0
    private var retryScheduled = false
    @Volatile private var gesturePassThrough = false
    private val flagsBase = Params.FLAG_NOT_FOCUSABLE or Params.FLAG_NOT_TOUCH_MODAL or Params.FLAG_LAYOUT_IN_SCREEN
    private val params = Params(0, 0, Params.TYPE_ACCESSIBILITY_OVERLAY, flagsBase, PixelFormat.TRANSLUCENT).apply {
        gravity = Gravity.TOP or Gravity.LEFT
        title = "Swoop avatar"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            setFitInsetsTypes(0)
            layoutInDisplayCutoutMode = Params.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
    }
    private val scope = MainScope()
    private val screen = MutableStateFlow(true)
    private val recheckRunnables = Array(RECHECK_DELAYS_MS.size) {
        Runnable {
            if (stopped) return@Runnable
            screen.value = isScreenAwake()
            refresh()
        }
    }
    private val retryRunnable = Runnable {
        retryScheduled = false
        if (stopped || intentionalHide) return@Runnable
        refresh()
    }
    private val resetRetryRunnable = Runnable { retryCount = 0 }
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) {
                cancelRechecks()
                cancelRetry()
                screen.value = false
                Log.i(TAG, "broadcast SCREEN_OFF")
                hide()
                return
            }
            val awakeNow = isScreenAwake()
            screen.value = awakeNow
            Log.i(TAG, "broadcast ${intent.action} awake=$awakeNow")
            if (intent.action == Intent.ACTION_SCREEN_ON || intent.action == Intent.ACTION_USER_PRESENT) {
                resetRetry()
                scheduleRechecks()
                refresh()
            }
        }
    }

    private fun isScreenAwake(): Boolean =
        service.getSystemService(PowerManager::class.java).isInteractive &&
            !service.getSystemService(KeyguardManager::class.java).isKeyguardLocked

    private fun scheduleRechecks() {
        cancelRechecks()
        for (i in recheckRunnables.indices) {
            mainHandler.postDelayed(recheckRunnables[i], RECHECK_DELAYS_MS[i])
        }
    }

    private fun cancelRechecks() {
        for (runnable in recheckRunnables) mainHandler.removeCallbacks(runnable)
    }

    private fun scheduleRetry() {
        if (stopped || intentionalHide || retryScheduled || retryCount >= MAX_RETRIES) {
            if (retryCount >= MAX_RETRIES && !intentionalHide && !stopped) {
                Log.w(TAG, "Giving up overlay attach after $MAX_RETRIES retries")
            }
            return
        }
        retryCount++
        retryScheduled = true
        Log.i(TAG, "Scheduling overlay retry $retryCount/$MAX_RETRIES in ${RETRY_DELAY_MS}ms")
        mainHandler.postDelayed(retryRunnable, RETRY_DELAY_MS)
    }

    private fun cancelRetry() {
        retryScheduled = false
        mainHandler.removeCallbacks(retryRunnable)
    }

    private fun resetRetry() {
        retryCount = 0
        mainHandler.removeCallbacks(resetRetryRunnable)
    }

    private fun scheduleResetRetry() {
        mainHandler.removeCallbacks(resetRetryRunnable)
        mainHandler.postDelayed(resetRetryRunnable, STABLE_ATTACH_MS)
    }

    private fun shouldShow(
        allowed: Boolean = lastOk && screen.value,
        resident: Boolean = app.prefs.showAvatar.value,
        phase: TalkPhase = app.status.talk.value,
    ): Boolean = !stopped && allowed && !suppressed && (resident || phase != TalkPhase.IDLE) && MusePixel.available

    private data class VisualState(
        val resident: Boolean,
        val phase: TalkPhase,
        val working: Boolean,
        val level: Float,
        val size: AvatarSize,
    )

    fun start() {
        stopped = false
        intentionalHide = false
        lastLoggedGate = null
        cancelRechecks()
        cancelRetry()
        resetRetry()
        screen.value = isScreenAwake()
        Log.i(TAG, "start() awake=${screen.value} resident=${app.prefs.showAvatar.value}")
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // ACTION_USER_PRESENT comes from SystemUI and Android 14/15 may drop/defer it on NOT_EXPORTED receivers.
            // onReceive reads live PowerManager/KeyguardManager state and never trusts intent extras.
            service.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            service.registerReceiver(receiver, filter)
        }
        val allowed = combine(app.prefs.agreed, app.pairing.paired, MuseLinkService.running,
            app.status.appInFront, app.prefs.policy) { agreed, paired, running, front, policy ->
            agreed && paired && running && !front && !policy.paused
        }
        val visual = combine(
            app.prefs.showAvatar,
            app.status.talk,
            app.status.working,
            app.status.audioLevel,
            app.prefs.avatarSize,
        ) { resident, phase, working, level, size ->
            VisualState(resident, phase, working, level, size)
        }
        scope.launch {
            combine(allowed, screen, visual) { ok, _, v ->
                val awakeNow = isScreenAwake()
                if (ok && !lastOk) resetRetry()
                lastOk = ok
                update(ok && awakeNow, v.resident, v.phase, v.working, v.level, v.size)
            }.collect()
        }
    }

    fun stop() {
        Log.i(TAG, "stop()")
        stopped = true
        cancelRechecks()
        scope.cancel()
        runCatching { service.unregisterReceiver(receiver) }
        hide()
    }

    fun hide() {
        intentionalHide = true
        cancelRetry()
        resetRetry()
        removeCallbacks(longPress)
        if (parent != null) {
            runCatching { wm.removeViewImmediate(this) }
                .onFailure { Log.w(TAG, "removeViewImmediate failed: ${it.javaClass.simpleName}: ${it.message}") }
        }
    }

    /** Makes the floating avatar pass touches through synchronously during automated tap/swipe gestures. */
    fun setGesturePassThrough(passThrough: Boolean) {
        val apply = {
            gesturePassThrough = passThrough
            val desiredFlags = flagsBase or if (lastWorking || gesturePassThrough) Params.FLAG_NOT_TOUCHABLE else 0
            if (params.flags != desiredFlags) {
                params.flags = desiredFlags
                if (parent != null) runCatching { wm.updateViewLayout(this, params) }
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            apply()
            return
        }
        val done = CountDownLatch(1)
        val posted = mainHandler.post {
            try {
                apply()
            } finally {
                done.countDown()
            }
        }
        if (posted) {
            try {
                if (!done.await(PASS_THROUGH_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                    android.util.Log.w("MuseCompanion", "Timed out waiting for gesture pass-through update ($passThrough)")
                }
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                android.util.Log.w("MuseCompanion", "Interrupted waiting for gesture pass-through update ($passThrough)")
            }
        }
    }

    private var look = MuseLook(MuseMode.IDLE)
    fun update(
        allowed: Boolean,
        resident: Boolean,
        phase: TalkPhase,
        working: Boolean,
        level: Float = app.status.audioLevel.value,
        avatarSize: AvatarSize = app.prefs.avatarSize.value,
    ) {
        if (stopped) return
        val wasAllowed = lastAllowed
        lastAllowed = allowed
        lastWorking = working
        if (allowed && !wasAllowed) resetRetry()
        val active = phase != TalkPhase.IDLE
        if (!resident && tucked) setTucked(false)
        if (!active || resident) suppressed = false
        val gateKey = "allowed=$allowed ok=$lastOk awake=${isScreenAwake()} screenFlow=${screen.value} agreed=${app.prefs.agreed.value} " +
            "paired=${app.pairing.paired.value} running=${MuseLinkService.running.value} " +
            "front=${app.status.appInFront.value} paused=${app.prefs.policy.value.paused} " +
            "resident=$resident active=$active suppressed=$suppressed attached=${parent != null} size=$avatarSize"
        if (gateKey != lastLoggedGate) {
            lastLoggedGate = gateKey
            Log.i(TAG, "update: $gateKey")
        }
        if (!allowed || suppressed || (!resident && !active) || !MusePixel.available) return hide()
        intentionalHide = false
        val wasPeeking = peeking
        peeking = tucked && !active
        val mode = when (phase) {
            TalkPhase.IDLE -> if (working) MuseMode.THINKING else MuseMode.IDLE
            TalkPhase.PREPARING -> MuseMode.BOOT
            TalkPhase.LISTENING -> MuseMode.LISTENING
            TalkPhase.ANSWERING -> MuseMode.SPEAKING
            else -> MuseMode.THINKING
        }
        val lookLevel = when (mode) {
            MuseMode.LISTENING -> level.coerceIn(0f, 1f)
            MuseMode.SPEAKING -> level.takeIf { it > 0f }?.coerceIn(0f, 1f)
            else -> null
        }
        look = MuseLook(mode, working && mode == MuseMode.THINKING, level = lookLevel)
        contentDescription = service.getString(when {
            peeking -> R.string.avatar_show
            phase == TalkPhase.LISTENING -> R.string.home_send
            else -> R.string.home_talk
        })
        val newFlags = flagsBase or if (working || gesturePassThrough) Params.FLAG_NOT_TOUCHABLE else 0
        val newSize = dp(
            when {
                active -> avatarSize.overlayActiveDp
                peeking -> avatarSize.overlayPeekDp
                else -> avatarSize.overlayIdleDp
            },
        )
        val layoutChanged = parent == null || params.flags != newFlags ||
            params.width != newSize || params.height != newSize || wasPeeking != peeking
        params.flags = newFlags
        params.width = newSize
        params.height = newSize
        if (layoutChanged) place()
        if (parent == null) {
            try {
                wm.addView(this, params)
                Log.i(TAG, "wm.addView succeeded x=${params.x} y=${params.y} size=${params.width} flags=${params.flags}")
                cancelRetry()
                scheduleResetRetry()
            } catch (e: WindowManager.BadTokenException) {
                Log.w(TAG, "wm.addView BadTokenException: ${e.message}")
                scheduleRetry()
                return // The service can lose its overlay token during unbind or screen transition.
            } catch (e: SecurityException) {
                Log.w(TAG, "wm.addView SecurityException: ${e.message}")
                scheduleRetry()
                return
            } catch (e: WindowManager.InvalidDisplayException) {
                Log.w(TAG, "wm.addView InvalidDisplayException: ${e.message}")
                scheduleRetry()
                return
            } catch (e: IllegalStateException) {
                Log.w(TAG, "wm.addView IllegalStateException: ${e.message}")
                scheduleRetry()
                return
            }
        }
        invalidate()
    }

    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private fun place(dx: Float = 0f, dy: Float = 0f) {
        val size = display.sizePx()
        val w = (size.x - params.width - dp(16)).coerceAtLeast(1)
        val h = (size.y - params.height - dp(112)).coerceAtLeast(1)
        fx = (fx + dx / w).coerceIn(0f, 1f)
        fy = (fy + dy / h).coerceIn(0f, 1f)
        params.x = if (peeking) {
            if (fx < .5f) 0 else size.x - params.width
        } else dp(8) + (fx * w).toInt()
        params.y = dp(8) + (fy * h).toInt()
        if (parent != null) runCatching { wm.updateViewLayout(this, params) }
    }

    override fun onConfigurationChanged(config: android.content.res.Configuration) {
        super.onConfigurationChanged(config)
        place()
    }

    private var x0 = 0f
    private var y0 = 0f
    private var moving = false
    private val slop = ViewConfiguration.get(service).scaledTouchSlop
    private var held = false
    private val longPress = Runnable { if (!moving && isAttachedToWindow) performLongClick() }

    private fun setTucked(value: Boolean) {
        tucked = value
        position.edit().putBoolean("tucked", value).putFloat("x", fx).putFloat("y", fy).apply()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        mainHandler.removeCallbacks(resetRetryRunnable)
        Log.i(TAG, "onDetachedFromWindow stopped=$stopped intentionalHide=$intentionalHide")
        if (!stopped && !intentionalHide && shouldShow(lastOk && screen.value && isScreenAwake())) {
            scheduleRetry()
        }
    }

    private fun refresh() {
        if (stopped) return
        screen.value = isScreenAwake()
        update(
            lastOk && screen.value,
            app.prefs.showAvatar.value,
            app.status.talk.value,
            app.status.working.value,
            app.status.audioLevel.value,
            app.prefs.avatarSize.value,
        )
    }

    init {
        setOnClickListener {
            if (peeking) {
                setTucked(false)
                refresh()
            } else TalkTrigger.press(service)
        }
        setOnLongClickListener {
            held = true
            suppressed = true
            setTucked(false)
            app.prefs.setAvatar(false)
            hide()
            true
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                x0 = event.rawX
                y0 = event.rawY
                moving = false
                held = false
                postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                if (held) return true
                val dx = event.rawX - x0
                val dy = event.rawY - y0
                if (moving || dx * dx + dy * dy > slop * slop) {
                    removeCallbacks(longPress)
                    if (peeking) {
                        setTucked(false)
                        refresh()
                    }
                    moving = true
                    place(dx, dy)
                    x0 = event.rawX
                    y0 = event.rawY
                }
                if (event.actionMasked == MotionEvent.ACTION_UP) {
                    removeCallbacks(longPress)
                    if (moving) {
                        val edge = event.rawX <= dp(28) || event.rawX >= display.sizePx().x - dp(28)
                        setTucked(edge && look.mode == MuseMode.IDLE)
                        refresh()
                    } else performClick()
                }
            }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longPress)
                held = true
            }
        }
        return true
    }

    private val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
    private val pixels = IntArray(4096)
    private val clock = MuseClock()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = false }
    private val lamp = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dest = Rect()
    override fun onDraw(canvas: Canvas) {
        val side = width.toFloat()
        val pose = clock.pose(look, SystemClock.uptimeMillis() / 1000.0)
        if (MusePixel.render(MusePixel.Renderer.OVERLAY, pose, pixels)) {
            bitmap.setPixels(pixels, 0, 64, 0, 0, 64, 64)
            val inset = width / 12
            dest.set(inset, inset, width - inset, width - inset)
            if (peeking) {
                val left = if (fx < .5f) -width * 2 / 3 else 0
                dest.set(left, -width / 4, left + width * 5 / 3, width * 17 / 12)
            }
            canvas.drawBitmap(bitmap, null, dest, paint)
        }
        // The SDK supplies RGB only. Keep lamp alpha independent of subsequent bitmap frames.
        lamp.color = Color.BLACK or (MusePixel.accent(look.mode, look.working) ?: Color.WHITE)
        if (!peeking) canvas.drawCircle(side / 2, side * .93f, side * .025f, lamp)
        if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
            postInvalidateDelayed(if (look.mode == MuseMode.IDLE) 150L else 40L)
        }
    }

    private companion object {
        const val TAG = "MuseCompanion"
        const val PASS_THROUGH_TIMEOUT_MS = 500L
        val RECHECK_DELAYS_MS = longArrayOf(300L, 1000L, 2500L)
        const val RETRY_DELAY_MS = 500L
        const val MAX_RETRIES = 5
        const val STABLE_ATTACH_MS = 2000L
    }
}
