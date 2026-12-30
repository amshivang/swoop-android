// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.pairing

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.content.Context
import android.os.Build
import android.os.ParcelUuid
import gg.amshivang.swoop.BuildConfig
import gg.amshivang.swoop.core.muse.MuseBleConstants
import gg.amshivang.swoop.core.muse.MuseBleFraming
import gg.amshivang.swoop.core.muse.MusePairingRecord
import gg.amshivang.swoop.core.pairing.PairingCheck
import gg.amshivang.swoop.core.pairing.PairingResponder
import gg.amshivang.swoop.link.MuseLinkService
import gg.amshivang.swoop.swoop
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * This phone as a Muse gadget over Bluetooth, for a Muse app on another device (DESIGN.md 10.2): the SDK's setup
 * service as a GATT server, with all message handling in core's [PairingResponder]. Untested against the real Muse
 * app; its scanner may want a device name Android cannot advertise (DESIGN.md 16, risk 4).
 */
@SuppressLint("MissingPermission")
class BlePairingPeripheral(private val context: Context, sdkToken: String) {
    sealed class State {
        data object Idle : State()
        data object Advertising : State()
        data object Connected : State()
        data class Paired(val vmName: String) : State()
        data class Failed(val reason: String) : State()
    }

    val state = MutableStateFlow<State>(State.Idle)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val manager = context.getSystemService(BluetoothManager::class.java)
    private val responder = PairingResponder(PairingResponder.newSession(sdkToken.trim(), BuildConfig.VERSION_NAME), sdkToken.trim())
    private val lock = Any()
    @Volatile private var server: BluetoothGattServer? = null
    private var tx: BluetoothGattCharacteristic? = null
    private var device: BluetoothDevice? = null
    private var mtu = DEFAULT_MTU
    private val queue = ArrayDeque<ByteArray>()
    private var sending = false
    private val prepared = ByteArrayOutputStream()
    private var provisionJob: Job? = null

    private val advertising = object : AdvertiseCallback() {
        override fun onStartFailure(errorCode: Int) {
            state.value = State.Failed("advertise_$errorCode")
        }
    }

    fun start() {
        val adapter = manager?.adapter
        val advertiser = adapter?.bluetoothLeAdvertiser
        if (adapter == null || !adapter.isEnabled || advertiser == null) {
            state.value = State.Failed("bluetooth_unavailable")
            return
        }
        val gatt = manager.openGattServer(context, callback) ?: return run { state.value = State.Failed("gatt_unavailable") }
        server = gatt
        gatt.addService(setupService())
        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
            .setConnectable(true)
            .setTimeout(0)
            .build()
        val data = AdvertiseData.Builder().addServiceUuid(ParcelUuid(SERVICE_UUID)).build()
        val name = adapter.name.orEmpty()
        val response = AdvertiseData.Builder().setIncludeDeviceName(name.toByteArray().size <= MAX_NAME_BYTES).build()
        advertiser.startAdvertising(settings, data, response, advertising)
        state.value = State.Advertising
        scope.launch {
            delay(TIMEOUT_MS)
            if (state.value !is State.Paired) stop(State.Failed("timeout"))
        }
    }

    fun stop(final: State = State.Idle) {
        synchronized(lock) {
            provisionJob?.cancel()
            provisionJob = null
            device = null
            mtu = DEFAULT_MTU
            prepared.reset()
            queue.clear()
            sending = false
        }
        runCatching { manager?.adapter?.bluetoothLeAdvertiser?.stopAdvertising(advertising) }
        runCatching { server?.close() }
        server = null
        if (state.value !is State.Paired) state.value = final
        scope.cancel()
    }

    private fun setupService(): BluetoothGattService {
        val service = BluetoothGattService(SERVICE_UUID, BluetoothGattService.SERVICE_TYPE_PRIMARY)
        val rx = BluetoothGattCharacteristic(
            RX_UUID,
            BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE,
            BluetoothGattCharacteristic.PERMISSION_WRITE,
        )
        val notify = BluetoothGattCharacteristic(
            TX_UUID,
            BluetoothGattCharacteristic.PROPERTY_READ or BluetoothGattCharacteristic.PROPERTY_NOTIFY,
            BluetoothGattCharacteristic.PERMISSION_READ,
        )
        notify.addDescriptor(BluetoothGattDescriptor(CCCD, BluetoothGattDescriptor.PERMISSION_READ or BluetoothGattDescriptor.PERMISSION_WRITE))
        service.addCharacteristic(rx)
        service.addCharacteristic(notify)
        tx = notify
        return service
    }

    internal val callback = object : BluetoothGattServerCallback() {
        override fun onConnectionStateChange(dev: BluetoothDevice, status: Int, newState: Int) {
            if (newState == BluetoothGatt.STATE_CONNECTED) {
                val accepted = synchronized(lock) {
                    if (device == null || device == dev) {
                        device = dev
                        true
                    } else {
                        false
                    }
                }
                if (!accepted) {
                    runCatching { server?.cancelConnection(dev) }
                    return
                }
                if (state.value is State.Advertising) state.value = State.Connected
            } else if (newState == BluetoothGatt.STATE_DISCONNECTED) {
                val disconnectedOwner = synchronized(lock) {
                    if (dev != device) return@synchronized false
                    device = null
                    mtu = DEFAULT_MTU
                    prepared.reset()
                    queue.clear()
                    sending = false
                    provisionJob?.cancel()
                    provisionJob = null
                    responder.disconnected()
                    true
                }
                if (disconnectedOwner && state.value is State.Connected) state.value = State.Advertising
            }
        }

        override fun onMtuChanged(dev: BluetoothDevice, newMtu: Int) {
            synchronized(lock) {
                if (dev != device) return
                mtu = newMtu.coerceIn(DEFAULT_MTU, MAX_MTU)
            }
        }

        override fun onCharacteristicWriteRequest(
            dev: BluetoothDevice, requestId: Int, characteristic: BluetoothGattCharacteristic,
            preparedWrite: Boolean, responseNeeded: Boolean, offset: Int, value: ByteArray?,
        ) {
            val bytes = value ?: ByteArray(0)
            var status = BluetoothGatt.GATT_SUCCESS
            var immediate: ByteArray? = null
            synchronized(lock) {
                if (dev != device || characteristic.uuid != RX_UUID) {
                    status = BluetoothGatt.GATT_WRITE_NOT_PERMITTED
                } else if (preparedWrite) {
                    if (prepared.size() + bytes.size > MuseBleFraming.MAX_MESSAGE_BYTES) {
                        prepared.reset()
                        status = BluetoothGatt.GATT_INVALID_ATTRIBUTE_LENGTH
                    } else {
                        prepared.write(bytes)
                    }
                } else if (bytes.size > MuseBleFraming.MAX_MESSAGE_BYTES) {
                    status = BluetoothGatt.GATT_INVALID_ATTRIBUTE_LENGTH
                } else {
                    immediate = bytes
                }
            }
            if (responseNeeded) {
                server?.sendResponse(dev, requestId, status, offset, if (status == BluetoothGatt.GATT_SUCCESS) bytes else null)
            }
            immediate?.let(::receive)
        }

        override fun onExecuteWrite(dev: BluetoothDevice, requestId: Int, execute: Boolean) {
            val (authorized, whole) = synchronized(lock) {
                if (dev != device) return@synchronized false to null
                val data = prepared.toByteArray()
                prepared.reset()
                true to data
            }
            if (!authorized) {
                server?.sendResponse(dev, requestId, BluetoothGatt.GATT_WRITE_NOT_PERMITTED, 0, null)
                return
            }
            if (execute && whole != null && whole.isNotEmpty()) receive(whole)
            server?.sendResponse(dev, requestId, BluetoothGatt.GATT_SUCCESS, 0, null)
        }

        override fun onDescriptorWriteRequest(
            dev: BluetoothDevice, requestId: Int, descriptor: BluetoothGattDescriptor,
            preparedWrite: Boolean, responseNeeded: Boolean, offset: Int, value: ByteArray?,
        ) {
            val allowed = synchronized(lock) { dev == device && descriptor.uuid == CCCD }
            if (responseNeeded) {
                server?.sendResponse(
                    dev,
                    requestId,
                    if (allowed) BluetoothGatt.GATT_SUCCESS else BluetoothGatt.GATT_WRITE_NOT_PERMITTED,
                    offset,
                    if (allowed) value else null,
                )
            }
        }

        override fun onCharacteristicReadRequest(dev: BluetoothDevice, requestId: Int, offset: Int, characteristic: BluetoothGattCharacteristic) {
            val allowed = synchronized(lock) { dev == device && characteristic.uuid == TX_UUID }
            server?.sendResponse(
                dev,
                requestId,
                if (allowed) BluetoothGatt.GATT_SUCCESS else BluetoothGatt.GATT_READ_NOT_PERMITTED,
                offset,
                if (allowed) ByteArray(0) else null,
            )
        }

        override fun onNotificationSent(dev: BluetoothDevice, status: Int) {
            synchronized(lock) {
                if (dev != device) return
                sending = false
            }
            pump()
        }
    }

    private fun receive(write: ByteArray) {
        val step = synchronized(lock) { responder.receive(write) }
        send(step.outgoing)
        step.provisioned?.let { record ->
            synchronized(lock) {
                provisionJob?.cancel()
                provisionJob = scope.launch { verifyProvisioned(record) }
            }
        }
    }

    private suspend fun verifyProvisioned(record: MusePairingRecord) {
        when (val checked = PairingCheck.verify(record)) {
            is PairingCheck.Result.Ok -> {
                coroutineContext.ensureActive()
                val stillConnected = synchronized(lock) { device != null }
                if (!stillConnected) return
                val saved = context.swoop.pairing.save(checked.record)
                val outgoing = synchronized(lock) {
                    if (device == null) return@synchronized emptyList()
                    if (saved) responder.verified(true) else responder.storageFailed()
                }
                send(outgoing)
                if (saved) {
                    state.value = State.Paired(checked.vmName)
                    MuseLinkService.instance?.restartLink()
                    delay(LINGER_MS)
                    stop()
                }
            }
            else -> {
                checked.rotated?.let { context.swoop.pairing.save(it) }
                coroutineContext.ensureActive()
                val outgoing = synchronized(lock) {
                    if (device == null) return@synchronized emptyList()
                    responder.verified(false)
                }
                send(outgoing)
            }
        }
    }

    private fun send(messages: List<PairingResponder.Outgoing>) {
        synchronized(lock) { messages.forEach { queue.addAll(it.packets(mtu)) } }
        pump()
    }

    /** One notification at a time; the next goes out from onNotificationSent. */
    private fun pump() {
        val (dev, packet, characteristic) = synchronized(lock) {
            if (sending) return
            val d = device ?: return
            val c = tx ?: return
            val p = queue.removeFirstOrNull() ?: return
            sending = true
            Triple(d, p, c)
        }
        val gatt = server ?: return
        val queued = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.notifyCharacteristicChanged(dev, characteristic, false, packet) == BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            characteristic.value = packet
            @Suppress("DEPRECATION")
            gatt.notifyCharacteristicChanged(dev, characteristic, false)
        }
        // A refused notification never reports back; the Muse app retries the exchange after a disconnect.
        if (!queued) synchronized(lock) { sending = false }
    }

    internal fun currentMtu(): Int = synchronized(lock) { mtu }

    internal fun preparedSize(): Int = synchronized(lock) { prepared.size() }

    private companion object {
        val SERVICE_UUID: UUID = UUID.fromString(MuseBleConstants.SERVICE_UUID)
        val RX_UUID: UUID = UUID.fromString(MuseBleConstants.RX_UUID)
        val TX_UUID: UUID = UUID.fromString(MuseBleConstants.TX_UUID)
        val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        const val DEFAULT_MTU = 23
        /** The Mac script's cap; larger MTUs gain nothing for these short messages. */
        const val MAX_MTU = 185
        /** A legacy scan response holds 31 bytes; the name field takes 2 of them. */
        const val MAX_NAME_BYTES = 29
        const val TIMEOUT_MS = 10 * 60 * 1000L
        /** Lets the last notification reach the Muse app before the server closes. */
        const val LINGER_MS = 3_000L
    }
}
