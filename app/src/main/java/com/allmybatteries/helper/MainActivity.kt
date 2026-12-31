package com.allmybatteries.helper

import android.Manifest
import android.app.ActivityManager
import android.app.NotificationManager
import android.content.*
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.text.format.DateUtils
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.allmybatteries.helper.ui.theme.AllMyBatteriesHelperTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import java.util.Locale

class MainActivity : ComponentActivity() {
    private var power by mutableIntStateOf(R.string.optimized)
    private var notifications by mutableStateOf(false)
    private var batteryState by mutableStateOf<Reading?>(null)
    private val permission = registerForActivityResult(RequestPermission()) { notifications = it }
    private var bleEnabled by mutableStateOf(false)
    private val bleRequest = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
    ) {
        if (canAdvertise()) setBluetooth(true) else Sharing.ble.value = BleState.Permission
    }

    private fun setBluetooth(enabled: Boolean) {
        if (enabled && !canAdvertise()) {
            if (Sharing.ble.value == BleState.Permission &&
                blePermissions.none { shouldShowRequestPermissionRationale(it) }) {
                settings()
            } else {
                bleRequest.launch(blePermissions)
            }
            return
        }
        bleEnabled = enabled
        val id = if (enabled) preferences.getString(BLE_ID, null) ?: java.util.UUID.randomUUID().toString() else null
        preferences.edit().putString(BLE_ID, id).apply()
        if (!enabled) Sharing.ble.value = BleState.Off
        if (preferences.getBoolean("sharing", false)) startSharing()
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) { batteryState = intent.reading() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (!preferences.contains("sharing")) preferences.edit().putBoolean("sharing", true).apply()
        Sharing.lastRead.value = preferences.getLong("lastRead", 0L)
        setContent {
            AllMyBatteriesHelperTheme {
                Surface(Modifier.fillMaxSize()) { Dashboard() }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        if (preferences.getBoolean("sharing", false)) startSharing()
    }

    override fun onStop() {
        unregisterReceiver(receiver)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        bleEnabled = preferences.contains(BLE_ID)
        notifications = getSystemService(NotificationManager::class.java).areNotificationsEnabled()
        power = when {
            Build.VERSION.SDK_INT >= 28 && getSystemService(ActivityManager::class.java).isBackgroundRestricted ->
                R.string.restricted
            getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName) ->
                R.string.unrestricted
            else -> R.string.optimized
        }
    }

    private fun settings(action: String = Settings.ACTION_APPLICATION_DETAILS_SETTINGS) {
        val intent = Intent(action)
        if (action != Settings.ACTION_BLUETOOTH_SETTINGS) intent.data = Uri.parse("package:$packageName")
        if (Build.VERSION.SDK_INT >= 26 && action == Settings.ACTION_APP_NOTIFICATION_SETTINGS) {
            intent.data = null
            intent.putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        }
        try { startActivity(intent) } catch (_: ActivityNotFoundException) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    @Composable
    private fun Dashboard() {
        val status by Sharing.status.collectAsStateWithLifecycle()
        val last by Sharing.lastRead.collectAsStateWithLifecycle()
        val address by remember { wifiAddresses().catch { emit(null) } }.collectAsStateWithLifecycle(null)
        var name by remember { mutableStateOf(deviceName) }
        var edit by remember { mutableStateOf(false) }
        var help by remember { mutableStateOf<Int?>(null) }
        val colors = MaterialTheme.colorScheme
        val ble by Sharing.ble.collectAsStateWithLifecycle()
        val paused = status == Status.Paused || status == Status.Failed
        val active = !paused && (status == Status.Sharing || ble.sharing)
        val accent = if (isSystemInDarkTheme()) Color(0xFF66E3BA) else Color(0xFF00765A)
        val tint = if (active) accent else colors.onSurfaceVariant

        Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState())
            .wrapContentWidth().widthIn(max = 520.dp).fillMaxWidth().padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.amb_icon), null, Modifier.size(34.dp))
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(28.dp))
            Box(contentAlignment = Alignment.Center) {
                CircularProgressIndicator(progress = { (batteryState?.level ?: 0) / 100f },
                    modifier = Modifier.size(164.dp), color = accent, strokeWidth = 12.dp,
                    trackColor = accent.copy(alpha = 0.13f), strokeCap = StrokeCap.Round)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(batteryState?.let { "${it.level}%" } ?: "—", fontSize = 38.sp, fontWeight = FontWeight.Bold)
                    batteryState?.let {
                        Text(stringResource(if (it.charging) R.string.charging else R.string.on_battery),
                            style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            Text(stringResource(status.headline(ble)), color = tint, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.background(tint.copy(alpha = .10f), RoundedCornerShape(50))
                    .padding(horizontal = 16.dp, vertical = 7.dp))
            Spacer(Modifier.height(22.dp))
            Surface(color = colors.surfaceContainer, shape = RoundedCornerShape(22.dp)) {
                Column {
                    Detail(R.string.name, name, { edit = true })
                    Detail(R.string.wifi, stringResource(if (address != null) R.string.connected else R.string.offline),
                        { startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) })
                    Row(Modifier.fillMaxWidth()
                        .toggleable(bleEnabled, enabled = !paused, role = Role.Switch, onValueChange = ::setBluetooth)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.ble_title), style = MaterialTheme.typography.bodyMedium)
                            Text(stringResource(if (paused) R.string.paused else ble.label),
                                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                        }
                        Switch(checked = bleEnabled, enabled = !paused, onCheckedChange = null)
                    }
                    if (!paused && ble == BleState.ActiveNameTooLong) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                            .background(colors.tertiaryContainer, RoundedCornerShape(12.dp))
                            .padding(start = 12.dp, end = 12.dp, top = 12.dp)) {
                            Text(stringResource(R.string.ble_name_warning, MAX_NAME_BYTES),
                                style = MaterialTheme.typography.bodySmall, color = colors.onTertiaryContainer)
                            TextButton(onClick = { settings(Settings.ACTION_BLUETOOTH_SETTINGS) },
                                modifier = Modifier.align(Alignment.End)) {
                                Text(stringResource(R.string.ble_settings), color = colors.onTertiaryContainer,
                                    fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    Detail(R.string.background, stringResource(power), { settings() })
                    Detail(R.string.autostart, stringResource(R.string.check_settings)) {
                        help = R.string.autostart
                    }
                    val now by produceState(System.currentTimeMillis(), last) {
                        while (true) { value = System.currentTimeMillis(); delay(30_000) }
                    }
                    Detail(R.string.last_read, if (last == 0L) stringResource(R.string.never)
                        else if (now - last < DateUtils.MINUTE_IN_MILLIS) stringResource(R.string.just_now)
                        else DateUtils.getRelativeTimeSpanString(last, now, DateUtils.MINUTE_IN_MILLIS).toString())
                }
            }
            Spacer(Modifier.height(20.dp))
            Button(onClick = {
                preferences.edit().putBoolean("sharing", paused).apply()
                if (paused) startSharing() else {
                    stopService(Intent(this@MainActivity, BatteryLevelService::class.java))
                    Sharing.status.value = Status.Paused
                }
            }, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = colors.surface)) {
                Text(stringResource(when (status) {
                    Status.Failed -> R.string.retry
                    Status.Paused -> R.string.resume
                    else -> R.string.pause
                }))
            }
            TextButton(onClick = { help = R.string.help }) { Text(stringResource(R.string.help)) }
            if (!notifications) {
                TextButton(onClick = {
                    if (Build.VERSION.SDK_INT >= 33 && !preferences.getBoolean("asked", false)) {
                        preferences.edit().putBoolean("asked", true).apply()
                        permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else if (Build.VERSION.SDK_INT >= 26) settings(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    else settings()
                }) { Text(stringResource(R.string.notifications)) }
            }
            Text(stringResource(R.string.ble_note), style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.privacy), style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant)
        }
        if (edit) {
            var draft by remember { mutableStateOf(preferences.getString("name", "") ?: "") }
            AlertDialog(onDismissRequest = { edit = false }, title = { Text(stringResource(R.string.name)) },
                text = {
                    OutlinedTextField(draft, { if (it.length <= 64) draft = it }, singleLine = true,
                        placeholder = { Text(deviceName) }, supportingText = { Text(stringResource(R.string.default_name)) })
                }, confirmButton = {
                    TextButton(onClick = {
                        preferences.edit().putString("name", draft.trim()).apply()
                        name = deviceName
                        edit = false
                    }) { Text(stringResource(R.string.save)) }
                }, dismissButton = {
                    TextButton(onClick = { edit = false }) { Text(stringResource(R.string.cancel)) }
                })
        }
        help?.let { topic ->
            val boot = topic == R.string.autostart
            AlertDialog(onDismissRequest = { help = null }, title = { Text(stringResource(topic)) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        if (boot) {
                            Text(stringResource(R.string.boot_guide))
                        } else {
                            Text(stringResource(R.string.guide))
                            Text(stringResource(R.string.generic))
                            val vendor = when (Build.MANUFACTURER.lowercase(Locale.ROOT)) {
                                "xiaomi", "redmi", "poco" -> R.string.xiaomi
                                "huawei", "honor" -> R.string.huawei
                                "samsung" -> R.string.samsung
                                "oppo", "oneplus", "realme", "vivo" -> R.string.oppo
                                else -> null
                            }
                            vendor?.let { Text(stringResource(it)) }
                            TextButton(onClick = { help = R.string.autostart }) {
                                Text(stringResource(R.string.autostart))
                            }
                        }
                    }
                }, confirmButton = {
                    TextButton(onClick = { help = null }) { Text(stringResource(R.string.done)) }
                }, dismissButton = {
                    if (boot) {
                        TextButton(onClick = { startActivity(Intent(Settings.ACTION_SETTINGS)) }) {
                            Text(stringResource(R.string.system_settings))
                        }
                    } else {
                        TextButton(onClick = { settings() }) { Text(stringResource(R.string.settings)) }
                    }
                })
        }
    }
}

@Composable
private fun Detail(label: Int, value: String, action: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().then(if (action != null) Modifier.clickable(onClick = action) else Modifier)
        .heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(label), color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Text(value, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.End, fontWeight = FontWeight.Medium,
            style = MaterialTheme.typography.bodyMedium)
        if (action != null) Text("  ›", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 20.sp)
    }
}
