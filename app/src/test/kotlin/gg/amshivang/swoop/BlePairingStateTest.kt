// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertiseCallback
import gg.amshivang.swoop.core.muse.MuseBleConstants
import gg.amshivang.swoop.core.muse.MuseBleFraming
import gg.amshivang.swoop.pairing.BlePairingPeripheral
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class BlePairingStateTest {
    private val app = RuntimeEnvironment.getApplication()
    private lateinit var peripheral: BlePairingPeripheral
    private lateinit var adapter: BluetoothAdapter
    private lateinit var devA: BluetoothDevice
    private lateinit var devB: BluetoothDevice

    private val rxChar = BluetoothGattCharacteristic(
        UUID.fromString(MuseBleConstants.RX_UUID),
        BluetoothGattCharacteristic.PROPERTY_WRITE,
        BluetoothGattCharacteristic.PERMISSION_WRITE,
    )
    private val txChar = BluetoothGattCharacteristic(
        UUID.fromString(MuseBleConstants.TX_UUID),
        BluetoothGattCharacteristic.PROPERTY_NOTIFY,
        BluetoothGattCharacteristic.PERMISSION_READ,
    )

    @Before
    fun setUp() {
        val manager = app.getSystemService(BluetoothManager::class.java)
        adapter = manager.adapter
        devA = adapter.getRemoteDevice("02:00:00:00:00:01")
        devB = adapter.getRemoteDevice("02:00:00:00:00:02")
        peripheral = BlePairingPeripheral(app, "mgst_test_token")
    }

    @After
    fun tearDown() {
        peripheral.stop()
    }

    @Test
    fun isolatesConnectedOwnerFromSecondDeviceAndWrongCharacteristics() {
        val cb = peripheral.callback
        cb.onConnectionStateChange(devA, BluetoothGatt.GATT_SUCCESS, BluetoothGatt.STATE_CONNECTED)
        cb.onMtuChanged(devA, 128)
        assertEquals(128, peripheral.currentMtu())

        cb.onCharacteristicWriteRequest(devA, 1, rxChar, true, false, 0, ByteArray(16) { 0x41 })
        assertEquals(16, peripheral.preparedSize())

        // A second BLE client cannot hijack MTU, prepared writes, execute, or disconnect the active owner.
        cb.onConnectionStateChange(devB, BluetoothGatt.GATT_SUCCESS, BluetoothGatt.STATE_CONNECTED)
        cb.onMtuChanged(devB, 64)
        cb.onCharacteristicWriteRequest(devB, 2, rxChar, true, false, 0, ByteArray(32) { 0x42 })
        cb.onExecuteWrite(devB, 3, true)
        cb.onConnectionStateChange(devB, BluetoothGatt.GATT_SUCCESS, BluetoothGatt.STATE_DISCONNECTED)

        assertEquals(128, peripheral.currentMtu())
        assertEquals(16, peripheral.preparedSize())

        // Writes from the active owner targeting non-RX UUID are ignored.
        cb.onCharacteristicWriteRequest(devA, 4, txChar, true, false, 0, ByteArray(10))
        assertEquals(16, peripheral.preparedSize())
    }

    @Test
    fun preparedBufferEnforcesMaxMessageCapAndResetsOnOverflowOrCancel() {
        val cb = peripheral.callback
        cb.onConnectionStateChange(devA, BluetoothGatt.GATT_SUCCESS, BluetoothGatt.STATE_CONNECTED)

        val half = MuseBleFraming.MAX_MESSAGE_BYTES / 2
        cb.onCharacteristicWriteRequest(devA, 1, rxChar, true, false, 0, ByteArray(half))
        assertEquals(half, peripheral.preparedSize())

        // Overflowing MAX_MESSAGE_BYTES resets the buffered prepared writes instead of retaining partial garbage.
        cb.onCharacteristicWriteRequest(
            devA,
            2,
            rxChar,
            true,
            false,
            half,
            ByteArray(MuseBleFraming.MAX_MESSAGE_BYTES - half + 1),
        )
        assertEquals(0, peripheral.preparedSize())

        cb.onCharacteristicWriteRequest(devA, 3, rxChar, true, false, 0, ByteArray(64))
        assertEquals(64, peripheral.preparedSize())
        cb.onExecuteWrite(devA, 4, false)
        assertEquals(0, peripheral.preparedSize())
    }

    @Test
    fun mtuClampsAndResetsAlongWithPreparedBufferOnDisconnectAndStop() {
        val cb = peripheral.callback
        cb.onConnectionStateChange(devA, BluetoothGatt.GATT_SUCCESS, BluetoothGatt.STATE_CONNECTED)

        cb.onMtuChanged(devA, 512)
        assertEquals(185, peripheral.currentMtu())
        cb.onMtuChanged(devA, 10)
        assertEquals(23, peripheral.currentMtu())
        cb.onMtuChanged(devA, 160)
        assertEquals(160, peripheral.currentMtu())

        cb.onCharacteristicWriteRequest(devA, 1, rxChar, true, false, 0, ByteArray(20))
        assertTrue(peripheral.preparedSize() == 20)

        cb.onConnectionStateChange(devA, BluetoothGatt.GATT_SUCCESS, BluetoothGatt.STATE_DISCONNECTED)
        assertEquals(23, peripheral.currentMtu())
        assertEquals(0, peripheral.preparedSize())

        // A subsequent device starts cleanly with default MTU 23.
        cb.onConnectionStateChange(devB, BluetoothGatt.GATT_SUCCESS, BluetoothGatt.STATE_CONNECTED)
        assertEquals(23, peripheral.currentMtu())
        cb.onMtuChanged(devB, 140)
        assertEquals(140, peripheral.currentMtu())

        peripheral.stop()
        assertEquals(23, peripheral.currentMtu())
        assertEquals(0, peripheral.preparedSize())
    }

    @Test
    fun advertiseFailureStopsServerAndReportsReason() {
        val cb = peripheral.callback
        cb.onConnectionStateChange(devA, BluetoothGatt.GATT_SUCCESS, BluetoothGatt.STATE_CONNECTED)
        cb.onMtuChanged(devA, 160)
        cb.onCharacteristicWriteRequest(devA, 1, rxChar, true, false, 0, ByteArray(12))

        peripheral.advertising.onStartFailure(AdvertiseCallback.ADVERTISE_FAILED_DATA_TOO_LARGE)

        assertEquals(
            BlePairingPeripheral.State.Failed("advertise_${AdvertiseCallback.ADVERTISE_FAILED_DATA_TOO_LARGE}"),
            peripheral.state.value,
        )
        assertEquals(23, peripheral.currentMtu())
        assertEquals(0, peripheral.preparedSize())
    }
}
