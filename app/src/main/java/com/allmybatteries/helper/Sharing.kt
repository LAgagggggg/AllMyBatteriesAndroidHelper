package com.allmybatteries.helper

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject

enum class Status(val label: Int) {
    Paused(R.string.paused), Waiting(R.string.waiting), Starting(R.string.starting),
    Sharing(R.string.sharing), Retrying(R.string.retrying), Failed(R.string.failed)
}

fun Status.headline(ble: BleState): Int = when {
    !ble.sharing || this == Status.Paused || this == Status.Failed -> label
    this == Status.Sharing -> R.string.ble_both
    else -> R.string.ble_active
}

data class Reading(val level: Int, val charging: Boolean)

fun reading(level: Int, scale: Int, status: Int): Reading? {
    if (scale <= 0 || level !in 0..scale) return null
    return Reading((level * 100L / scale).toInt(),
        status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL)
}

fun Intent.reading() = reading(
    getIntExtra(BatteryManager.EXTRA_LEVEL, -1),
    getIntExtra(BatteryManager.EXTRA_SCALE, -1),
    getIntExtra(BatteryManager.EXTRA_STATUS, -1)
)

fun Context.battery() = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.reading()

fun Reading.json(name: String, id: String, model: String, bleService: String? = null): String = JSONObject()
    .put("deviceName", name)
    .put("uuid", id)
    .put("model", model)
    .put("type", "Android")
    .put("batteryLevel", level)
    .put("isCharging", charging)
    .putOpt(BLE_ID, bleService)
    .toString()

fun Context.recordRead() {
    val now = System.currentTimeMillis()
    Sharing.lastRead.value = now
    preferences.edit().putLong("lastRead", now).apply()
}

val Context.preferences get() = getSharedPreferences("helper", Context.MODE_PRIVATE)
val Context.deviceName: String get() = preferences.getString("name", null)?.takeIf { it.isNotBlank() }
    ?: runCatching { Settings.Global.getString(contentResolver, "device_name") }
        .getOrNull()?.takeIf { it.isNotBlank() } ?: Build.MODEL

object Sharing {
    val ble = MutableStateFlow(BleState.Off)
    val status = MutableStateFlow(Status.Paused)
    val lastRead = MutableStateFlow(0L)
}

fun Context.startSharing() {
    try {
        ContextCompat.startForegroundService(this, Intent(this, BatteryLevelService::class.java))
    } catch (error: RuntimeException) {
        Log.w("Helper", "Could not start foreground service", error)
        Sharing.status.value = Status.Failed
    }
}
