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
