package com.allmybatteries.helper

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.*
import java.util.UUID

internal val batteryServiceId = UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb")
internal val levelId = UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb")
private val versionId = UUID.fromString("782e1f1c-88fa-4982-af09-8fccf6718a5b")
internal const val BLE_ID = "bleService"
internal val blePermissions = if (Build.VERSION.SDK_INT >= 31)
    arrayOf(Manifest.permission.BLUETOOTH_ADVERTISE, Manifest.permission.BLUETOOTH_CONNECT)
else emptyArray()

internal fun Context.canAdvertise() = blePermissions.all {
    ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
}

enum class BleState(val label: Int) {
    Off(R.string.ble_off), Starting(R.string.starting), Waiting(R.string.ble_waiting),
    Active(R.string.ble_active), ActiveNameTooLong(R.string.ble_active),
    Permission(R.string.ble_permission),
    Unsupported(R.string.ble_unsupported), Retrying(R.string.retrying);

    val sharing get() = this == Active || this == ActiveNameTooLong
}

// The random service ties a Wi-Fi reading to one peripheral without broadcasting ANDROID_ID.
internal fun batteryServices(identity: UUID): List<BluetoothGattService> {
    fun service(id: UUID, characteristic: UUID) =
        BluetoothGattService(id, BluetoothGattService.SERVICE_TYPE_PRIMARY).apply {
            addCharacteristic(BluetoothGattCharacteristic(characteristic,
                BluetoothGattCharacteristic.PROPERTY_READ, BluetoothGattCharacteristic.PERMISSION_READ))
        }
    return listOf(service(batteryServiceId, levelId), service(identity, versionId))
}

// Legacy scan responses have a separate 31-byte budget, including two AD header bytes.
internal const val MAX_NAME_BYTES = 29
internal fun nameTooLong(name: String?) = (name?.toByteArray(Charsets.UTF_8)?.size ?: 0) > MAX_NAME_BYTES

internal fun nameResponse(name: String?): AdvertiseData? =
    if (name.isNullOrBlank() || nameTooLong(name)) null
    else AdvertiseData.Builder().setIncludeDeviceName(true).build()

private fun Context.adapterChanges() = callbackFlow {
    val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            trySend(Unit)
        }
    }
    // Bluetooth state broadcasts can come from the privileged Bluetooth process.
    // Ignore the extras and query the adapter for the actual state.
    ContextCompat.registerReceiver(this@adapterChanges, receiver,
        IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED).apply {
            addAction(BluetoothAdapter.ACTION_LOCAL_NAME_CHANGED)
        }, ContextCompat.RECEIVER_EXPORTED)
    trySend(Unit)
    awaitClose { unregisterReceiver(receiver) }
}.conflate()

@SuppressLint("MissingPermission") // Checked before each session. Revocation ends the session.
internal suspend fun Context.monitorBluetooth(identity: UUID) {
    if (!canAdvertise()) {
        Sharing.ble.value = BleState.Permission
        return
    }
    val manager = getSystemService(BluetoothManager::class.java)
    val adapter = manager?.adapter
    if (manager == null || adapter == null) {
        Sharing.ble.value = BleState.Unsupported
        return
    }
    adapterChanges().collectLatest {
        var retry = 2000L
        while (currentCoroutineContext().isActive) {
            try {
                if (!canAdvertise()) {
                    Sharing.ble.value = BleState.Permission
                    return@collectLatest
                }
                if (!adapter.isEnabled) {
                    Sharing.ble.value = BleState.Waiting
                    return@collectLatest
                }
                if (!adapter.isMultipleAdvertisementSupported) {
                    Sharing.ble.value = BleState.Unsupported
                    return@collectLatest
                }
                Sharing.ble.value = BleState.Starting
                val advertiser = checkNotNull(adapter.bluetoothLeAdvertiser)
                BatteryPeripheral(this, identity, advertiser).use { it.start(manager) }
            } catch (e: SecurityException) {
                Sharing.ble.value = BleState.Permission
                return@collectLatest
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                Log.w("BatteryPeripheral", "Could not start Bluetooth sharing", e)
                Sharing.ble.value = BleState.Retrying
                delay(retry)
                retry = minOf(60_000L, retry * 2)
            }
        }
    }
}

@SuppressLint("MissingPermission")
private class BatteryPeripheral(
    private val context: Context,
    private val identity: UUID,
    private val advertiser: BluetoothLeAdvertiser
) : AutoCloseable {
    @Volatile private var server: BluetoothGattServer? = null
    private val added = Channel<Pair<UUID, Int>>(2)
    private val startResults = Channel<Int?>(1)
    private val advertising = object : AdvertiseCallback() {
        override fun onStartSuccess(settingsInEffect: AdvertiseSettings) {
            if (server == null) runCatching { advertiser.stopAdvertising(this) }
            else startResults.trySend(null)
        }
        override fun onStartFailure(errorCode: Int) {
            startResults.trySend(errorCode)
        }
    }
    private val callback = object : BluetoothGattServerCallback() {
        override fun onServiceAdded(status: Int, service: BluetoothGattService) {
            added.trySend(service.uuid to status)
        }

        override fun onCharacteristicReadRequest(
            device: BluetoothDevice, requestId: Int, offset: Int, characteristic: BluetoothGattCharacteristic
        ) {
            val current = server ?: return
            val sharing = context.preferences.getBoolean("sharing", false) &&
                context.preferences.getString(BLE_ID, null) == identity.toString()
            val byte = when {
                !sharing -> null
                characteristic.uuid == levelId -> context.battery()?.level?.toByte()
                characteristic.uuid == versionId -> 1.toByte()
                else -> null
            }
            val status = when {
                offset != 0 -> BluetoothGatt.GATT_INVALID_OFFSET
                byte == null -> BluetoothGatt.GATT_FAILURE
                else -> BluetoothGatt.GATT_SUCCESS
            }
            val value = if (status == BluetoothGatt.GATT_SUCCESS && byte != null) byteArrayOf(byte) else null
            val sent = runCatching { current.sendResponse(device, requestId, status, offset, value) }.getOrDefault(false)
            if (sent && value != null && characteristic.uuid == levelId) context.recordRead()
        }
    }

    suspend fun start(manager: BluetoothManager) {
        val gatt = checkNotNull(manager.openGattServer(context, callback))
        server = gatt
        // Android permits one pending service registration. Wait before registering the next.
        for (service in batteryServices(identity)) {
            check(gatt.addService(service))
            val (id, status) = withTimeout(10_000) { added.receive() }
            check(id == service.uuid && status == BluetoothGatt.GATT_SUCCESS)
        }
        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_POWER)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM)
            .setConnectable(true).build()
        // 3 flag bytes + 4 for Battery Service + 18 for the private service, within 31 bytes.
        val data = AdvertiseData.Builder()
            .addServiceUuid(ParcelUuid(batteryServiceId))
            .addServiceUuid(ParcelUuid(identity))
            .build()
        suspend fun advertise(response: AdvertiseData?): Int? {
            advertiser.startAdvertising(settings, data, response, advertising)
            return withTimeout(10_000) { startResults.receive() }
        }
        // Android inserts the current adapter name, which can change after the size check.
        val name = manager.adapter?.name
        val response = nameResponse(name)
        var errorCode = advertise(response)
        val rejectedName = response != null && errorCode == AdvertiseCallback.ADVERTISE_FAILED_DATA_TOO_LARGE
        if (rejectedName) {
            errorCode = advertise(null)
        }
        check(errorCode == null) { "Advertising error $errorCode" }
        Sharing.ble.value = if (rejectedName || nameTooLong(name)) BleState.ActiveNameTooLong else BleState.Active
        awaitCancellation()
    }

    override fun close() {
        val current = server
        server = null
        runCatching { advertiser.stopAdvertising(advertising) }
        runCatching { current?.close() }
    }
}
