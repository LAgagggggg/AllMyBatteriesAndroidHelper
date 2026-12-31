package com.allmybatteries.helper

import android.os.BatteryManager.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ReadingTest {
    @Test fun bluetoothIsOptionalAndKeepsTheNetworkIdentity() {
        val token = java.util.UUID.randomUUID().toString()
        val data = JSONObject(Reading(0, false).json("Tablet", "abc", "Android", token))
        assertEquals(token, data["bleService"])
        assertEquals("abc", data["uuid"])
        assertEquals(0, data["batteryLevel"])
    }

    @Test fun invalidSamplesNeverBecomeBatteryPercentages() {
        assertNull(reading(-1, 100, BATTERY_STATUS_UNKNOWN))
        assertNull(reading(0, 0, BATTERY_STATUS_UNKNOWN))
        assertNull(reading(110, 100, BATTERY_STATUS_UNKNOWN))
    }

    @Test fun normalizeFromOneSnapshot() {
        assertEquals(Reading(0, false), reading(0, 100, BATTERY_STATUS_NOT_CHARGING))
        assertEquals(Reading(100, true), reading(255, 255, BATTERY_STATUS_FULL))
        assertEquals(Reading(50, true), reading(50, 100, BATTERY_STATUS_CHARGING))
        assertEquals(Reading(29, false), reading(29, 100, BATTERY_STATUS_DISCHARGING))
    }

    @Test fun applePayloadPreservesKeysTypesAndEscaping() {
        val name = "小李的 \"Pixel\" \\ 8\n📱"
        val body = Reading(73, false).json(name, "abc", "Android 16")
        assertFalse(body.contains(",}"))
        val data = JSONObject(body)
        assertEquals(6, data.length())
        assertEquals(name, data["deviceName"])
        assertEquals("abc", data["uuid"])
        assertEquals("Android 16", data["model"])
        assertEquals("Android", data["type"])
        assertEquals(73, data["batteryLevel"])
        assertEquals(false, data["isCharging"])
    }
}
