package com.allmybatteries.helper

import android.content.Intent
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.provider.Settings
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

// Run on an isolated test device connected to IPv4 Wi-Fi.
class SharingTest {
    @Test fun bluetoothNameFitsSeparateScanResponse() {
        assertFalse(nameTooLong(null))
        assertFalse(nameTooLong("平".repeat(9) + "ab"))
        assertTrue(nameTooLong("平".repeat(10)))
        assertTrue(nameTooLong("a".repeat(26) + "📱"))
        assertEquals(R.string.ble_both, Status.Sharing.headline(BleState.ActiveNameTooLong))
        assertEquals(R.string.ble_active, Status.Waiting.headline(BleState.ActiveNameTooLong))
        assertEquals(R.string.paused, Status.Paused.headline(BleState.ActiveNameTooLong))
        assertNull(nameResponse(null))
        assertNull(nameResponse("  "))
        assertTrue(nameResponse("拯救者平板 Y700")!!.includeDeviceName)
        assertTrue(nameResponse("平".repeat(9) + "ab")!!.includeDeviceName)
        assertNull(nameResponse("平".repeat(10)))
    }

    @Test fun bluetoothProfile() {
        val identity = java.util.UUID.randomUUID()
        val (battery, marker) = batteryServices(identity)
        assertEquals("0000180f-0000-1000-8000-00805f9b34fb", battery.uuid.toString())
        val level = battery.characteristics.single()
        assertEquals("00002a19-0000-1000-8000-00805f9b34fb", level.uuid.toString())
        assertEquals(android.bluetooth.BluetoothGattCharacteristic.PROPERTY_READ, level.properties)
        assertEquals(identity, marker.uuid)
    }

    @Test fun rapidSharingRestart() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val service = Intent(context, BatteryLevelService::class.java)
        val previous = context.preferences.getBoolean("sharing", true)
        context.preferences.edit().putBoolean("sharing", true).apply()
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                runBlocking {
                    suspend fun awaitStatus(status: Status) {
                        withTimeout(20_000) { Sharing.status.first { it == status } }
                    }
                    awaitStatus(Status.Sharing)
                    repeat(3) {
                        context.preferences.edit().putBoolean("sharing", false).apply()
                        context.stopService(service)
                        awaitStatus(Status.Paused)
                        context.preferences.edit().putBoolean("sharing", true).apply()
                        context.startSharing()
                        awaitStatus(Status.Sharing)
                    }
                }
            }
        } finally {
            context.preferences.edit().putBoolean("sharing", previous).apply()
            context.stopService(service)
        }
    }

    @Test fun discoverAndRead() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val id = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        val nsd = context.getSystemService(NsdManager::class.java)
        val found = CountDownLatch(1)
        val listener = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(info: NsdServiceInfo) {
                if (info.serviceName.equals("AMB_$id", ignoreCase = true)) found.countDown()
            }
            override fun onServiceLost(info: NsdServiceInfo) {}
            override fun onDiscoveryStarted(type: String) {}
            override fun onDiscoveryStopped(type: String) {}
            override fun onStartDiscoveryFailed(type: String, code: Int) {}
            override fun onStopDiscoveryFailed(type: String, code: Int) {}
        }
        val previous = context.preferences.getBoolean("sharing", true)
        context.preferences.edit().putBoolean("sharing", true).apply()
        nsd.discoverServices("_amb-battery._tcp.", NsdManager.PROTOCOL_DNS_SD, listener)
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                val address = runBlocking {
                    withTimeout(20_000) {
                        Sharing.status.first { it == Status.Sharing }
                        context.wifiAddresses().filterNotNull().first()
                    }
                }
                assertTrue("Missing DNS-SD advertisement", found.await(15, TimeUnit.SECONDS))
                Socket().use { client ->
                    client.connect(InetSocketAddress(address, 10868), 3000)
                    client.soTimeout = 5000
                    client.getOutputStream().write(
                        "GET /battery HTTP/1.1\r\nHost: amb_$id.local\r\nConnection: close\r\n\r\n".toByteArray())
                    val result = client.getInputStream().bufferedReader().readText()
                    assertTrue(result.startsWith("HTTP/1.1 200"))
                    val data = JSONObject(result.substringAfter("\r\n\r\n"))
                    assertEquals(id, data.getString("uuid"))
                    assertEquals(context.deviceName, data.getString("deviceName"))
                    assertEquals("Android", data.getString("type"))
                    assertTrue(data.getInt("batteryLevel") in 0..100)
                    assertTrue(data.get("isCharging") is Boolean)
                }
            }
        } finally {
            nsd.stopServiceDiscovery(listener)
            context.preferences.edit().putBoolean("sharing", previous).apply()
            context.stopService(Intent(context, BatteryLevelService::class.java))
        }
    }
}
