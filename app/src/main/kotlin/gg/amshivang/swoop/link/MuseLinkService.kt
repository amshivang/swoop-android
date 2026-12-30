// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.link

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.IBinder
import gg.amshivang.swoop.AppStatus
import gg.amshivang.swoop.BuildConfig
import gg.amshivang.swoop.a11y.AccessibilityPhone
import gg.amshivang.swoop.a11y.AndroidClock
import gg.amshivang.swoop.a11y.PaymentStop
import gg.amshivang.swoop.core.command.OwnerPolicy
import gg.amshivang.swoop.core.command.PhoneDispatcher
import gg.amshivang.swoop.core.link.DefaultNetwork
import gg.amshivang.swoop.core.link.GadgetConnection
import gg.amshivang.swoop.core.link.GadgetTools
import gg.amshivang.swoop.core.link.LinkState
import gg.amshivang.swoop.cue.Notifications
import gg.amshivang.swoop.cue.WorkNotifier
import gg.amshivang.swoop.swoop
import gg.amshivang.swoop.talk.TalkController
import gg.amshivang.swoop.ui.Language
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Holds the gadget link to the owner's Muse while the owner has pressed Start (DESIGN.md 12): the connection with
 * reconnection, the command dispatcher, the talk controller and the working/finished cues.
 */
class MuseLinkService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val app by lazy { swoop }
    private lateinit var work: WorkNotifier
    private lateinit var dispatcher: PhoneDispatcher
    lateinit var talk: TalkController
        private set
    @Volatile private var connection: GadgetConnection? = null
    private val linkMutex = Mutex()
    @Volatile private var linkJob: Job? = null
    private var notificationJob: Job? = null
    private var foregrounded = false
    private val defaultNetwork = DefaultNetwork()
    private val network = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            if (defaultNetwork.available(network.networkHandle)) connection?.networkChanged()
            else connection?.reconnectNow()
        }
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(Language.wrap(newBase))
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        work = WorkNotifier(this)
        dispatcher = PhoneDispatcher(
            phone = AccessibilityPhone(this),
            clock = AndroidClock,
            owner = ::ownerPolicy,
            museConnected = { connection?.session?.isRegistered == true },
            upload = ::upload,
            listener = work,
            trace = app.status.trace,
        )
        talk = TalkController(this, scope, { connection?.session }, { connection?.record?.nodeId }, work::replied)
        getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(network)
        // However the owner pauses (the Home switch, the notification, withdrawing consent), what runs stops at once.
        scope.launch {
            combine(app.prefs.policy, app.prefs.agreed) { policy, agreed -> policy.paused || !agreed }
                .distinctUntilChanged()
                .collect { paused -> if (paused) dispatcher.stopAll() }
        }
        scope.launch {
            while (isActive) {
                work.tick()
                delay(TICK_MS)
            }
        }
        instance = this
        running.value = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE -> app.prefs.setPaused(true).also { dispatcher.stopAll() }
            ACTION_RESUME -> app.prefs.setPaused(false)
            ACTION_STOP_WORK -> stopWorkNow()
            ACTION_QUIT -> {
                app.prefs.shouldRun = false
                stopSelf()
            }
            else -> {
                val wantMic = intent?.getBooleanExtra(EXTRA_MIC, false) == true
                if (!promote(wantMic)) {
                    micFallback.value = wantMic
                    if (!foregrounded) {
                        stopSelf()
                        return START_NOT_STICKY
                    }
                }
                app.prefs.shouldRun = true
                followStatusInNotification()
                ensureLink()
                if (intent?.action == ACTION_TALK && (!wantMic || micReady.value)) talk.press()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        foregrounded = false
        instance = null
        running.value = false
        micReady.value = false
        micFallback.value = false
        runCatching { getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(network) }
        talk.shutdown()
        dispatcher.stopAll()
        scope.cancel()
        app.status.link.value = AppStatus.Link.Off
        getSystemService(NotificationManager::class.java).cancel(Notifications.ID_WORK)
        super.onDestroy()
    }

    fun stopWorkNow() {
        if (::dispatcher.isInitialized) dispatcher.stopAll()
        if (::work.isInitialized) work.stopped()
    }

    /** Starts the link again with a newly imported pairing. */
    fun restartLink() {
        scope.launch {
            linkMutex.withLock {
                linkJob?.cancelAndJoin()
                linkJob = this@MuseLinkService.scope.launch { linkLoop() }
            }
        }
    }

    // Started only after startForeground: its notification would otherwise overwrite a newer one posted from here.
    private fun followStatusInNotification() {
        if (notificationJob != null) return
        notificationJob = scope.launch {
            combine(app.status.link, app.prefs.policy, app.status.talk) { link, policy, phase -> Triple(link, policy.paused, phase) }
                .collect { (link, paused, phase) ->
                    getSystemService(NotificationManager::class.java)
                        .notify(Notifications.ID_LINK, Notifications.link(this@MuseLinkService, link, paused, phase))
                }
        }
    }

    private fun ensureLink() {
        scope.launch {
            linkMutex.withLock {
                if (linkJob?.isActive == true) return@withLock
                linkJob = this@MuseLinkService.scope.launch { linkLoop() }
            }
        }
    }

    private suspend fun linkLoop() {
        while (true) {
            val record = app.pairing.load()
            if (record == null) {
                app.status.link.value = AppStatus.Link.NotPaired
                // Still "paired" after a failed load means the Keystore had a transient error: try again shortly.
                if (app.pairing.paired.value) delay(LOAD_RETRY_MS) else app.pairing.paired.first { it }
                continue
            }
            val current = GadgetConnection(
                record = record,
                http = OkHttpMuseHttp(),
                sockets = OkHttpSockets(),
                appVersion = BuildConfig.VERSION_NAME,
                onInvoke = dispatcher::handle,
                onState = ::onLinkState,
                onRecordChanged = { app.pairing.save(it) },
            )
            connection = current
            try {
                current.run()
            } finally {
                connection = null
                dispatcher.museGone()
            }
            // Muse forgot this gadget, or its tokens can no longer be refreshed: the owner has to pair again.
            app.pairing.clear()
            app.status.link.value = AppStatus.Link.PairAgain
            app.pairing.paired.first { it }
        }
    }

    private fun onLinkState(state: LinkState) {
        app.status.link.value = when (state) {
            LinkState.Connected -> AppStatus.Link.Ready
            is LinkState.Retrying -> AppStatus.Link.Retrying(state.reason)
            else -> AppStatus.Link.Connecting
        }
        if (state != LinkState.Connected) dispatcher.museGone()
    }

    /**
     * What Muse may do now. Without the owner's consent it may do nothing. A release build also treats Swoop
     * itself as blocked, so Muse cannot change these settings; debug builds keep their test screen in this package.
     */
    internal fun ownerPolicy(): OwnerPolicy {
        val policy = app.prefs.policy.value
        val own = if (BuildConfig.DEBUG) emptySet() else setOf(packageName)
        return policy.copy(
            paused = policy.paused || !app.prefs.agreed.value,
            blockedPackages = policy.blockedPackages + own + PaymentStop.packages,
        )
    }

    private suspend fun upload(jpeg: ByteArray): String? {
        val session = connection?.session ?: return null
        val path = GadgetTools.SCREEN_UPLOAD_PATH
        return if (session.uploadFile(path, jpeg, path.substringAfterLast('/'), "image/jpeg")) path else null
    }

    /**
     * Foreground with the microphone only when started from something the owner can see (Android lets a service
     * use the microphone only then); otherwise without it, and the next talk press goes through TalkActivity.
     */
    private fun promote(withMic: Boolean): Boolean {
        val notification = Notifications.link(this, app.status.link.value, app.prefs.policy.value.paused, app.status.talk.value)
        val micAllowed = withMic && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        return try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(Notifications.ID_LINK, notification)
                foregrounded = true
            } else {
                val special = ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                try {
                    startForeground(Notifications.ID_LINK, notification,
                        if (micAllowed) special or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else special)
                    foregrounded = true
                } catch (e: SecurityException) {
                    startForeground(Notifications.ID_LINK, notification, special)
                    foregrounded = true
                    micReady.value = false
                    if (micAllowed) micFallback.value = true
                    return true
                }
            }
            if (micAllowed) {
                micFallback.value = false
                micReady.value = true
            } else if (withMic) {
                micReady.value = false
                micFallback.value = true
            }
            true
        } catch (e: IllegalStateException) {
            // Android 12+ refuses a foreground start from the background (e.g. a sticky restart).
            false
        }
    }

    companion object {
        const val ACTION_START = "gg.amshivang.swoop.START"
        const val ACTION_TALK = "gg.amshivang.swoop.TALK"
        const val ACTION_PAUSE = "gg.amshivang.swoop.PAUSE"
        const val ACTION_RESUME = "gg.amshivang.swoop.RESUME"
        const val ACTION_STOP_WORK = "gg.amshivang.swoop.STOP_WORK"
        const val ACTION_QUIT = "gg.amshivang.swoop.QUIT"
        private const val EXTRA_MIC = "microphone"
        private const val TICK_MS = 500L
        private const val LOAD_RETRY_MS = 5_000L

        val running = MutableStateFlow(false)
        /** The service runs as a microphone foreground service, so a talk press can record straight away. */
        val micReady = MutableStateFlow(false)
        /** True when a microphone FGS start fell back to specialUse only on Android 14+. */
        val micFallback = MutableStateFlow(false)
        @Volatile var instance: MuseLinkService? = null
            private set

        /** False when Android refuses a foreground start from the background (Android 12+). */
        fun start(context: Context, withMicrophone: Boolean, talk: Boolean = false): Boolean {
            if (withMicrophone) micFallback.value = false
            val intent = Intent(context, MuseLinkService::class.java)
                .setAction(if (talk) ACTION_TALK else ACTION_START)
                .putExtra(EXTRA_MIC, withMicrophone)
            return runCatching { context.startForegroundService(intent) }.isSuccess
        }

        fun pendingAction(context: Context, action: String): PendingIntent = PendingIntent.getService(
            context, action.hashCode(), Intent(context, MuseLinkService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        fun quit(context: Context) {
            context.startService(Intent(context, MuseLinkService::class.java).setAction(ACTION_QUIT))
        }
    }
}
