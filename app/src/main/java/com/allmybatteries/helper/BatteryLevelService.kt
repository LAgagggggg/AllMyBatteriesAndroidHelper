package com.allmybatteries.helper

import android.app.*
import android.content.*
import android.net.*
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.*
import java.net.Inet4Address

private const val CHANNEL = "sharing"
private const val NOTIFICATION = 1

fun Context.wifiAddresses() = callbackFlow {
    val manager = getSystemService(ConnectivityManager::class.java)
    val request = NetworkRequest.Builder()
        .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
        .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
        .build()
    val addresses = mutableMapOf<Network, Inet4Address>()
    val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            // Before Android 8 a link properties callback is not guaranteed at registration.
            if (Build.VERSION.SDK_INT < 26) {
                manager.getLinkProperties(network)?.let { onLinkPropertiesChanged(network, it) }
            }
        }
        override fun onLinkPropertiesChanged(network: Network, properties: LinkProperties) {
            val address = properties.linkAddresses.map { it.address }.filterIsInstance<Inet4Address>()
                .firstOrNull { !it.isLoopbackAddress && !it.isLinkLocalAddress }
            if (address == null) addresses.remove(network) else addresses[network] = address
            trySend(addresses.values.firstOrNull())
        }
        override fun onLost(network: Network) {
            addresses.remove(network)
            trySend(addresses.values.firstOrNull())
        }
    }
    trySend(null)
    manager.registerNetworkCallback(request, callback)
    awaitClose { manager.unregisterNetworkCallback(callback) }
}.conflate().distinctUntilChanged()

class BatteryLevelService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }
    private var monitor: Job? = null
    private val bleIdentity = MutableStateFlow<Pair<String, Boolean>?>(null)
    private var battery: Reading? = null
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val next = intent.reading()
            if (battery != next) {
                battery = next
                notifications.notify(NOTIFICATION, notification())
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= 26) {
            notifications.createNotificationChannel(NotificationChannel(
                CHANNEL, getString(R.string.app_name), NotificationManager.IMPORTANCE_LOW))
        }
        battery = battery()
        registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!preferences.getBoolean("sharing", false)) {
            stopSelf()
            return START_NOT_STICKY
        }
        bleIdentity.value = preferences.getString(BLE_ID, null)?.let { it to canAdvertise() }
        if (monitor?.isActive == true) return START_STICKY
        Sharing.status.value = Status.Waiting
        startForeground(NOTIFICATION, notification())
        monitor = scope.launch {
            launch {
                combine(Sharing.status, Sharing.ble) { wifi, ble -> wifi to ble }
                    .collect { notifications.notify(NOTIFICATION, notification()) }
            }
            launch(Dispatchers.IO) {
                bleIdentity.collectLatest { config ->
                    val identity = config?.first
                    Sharing.ble.value = BleState.Off
                    if (identity != null) {
                        try {
                            applicationContext.monitorBluetooth(java.util.UUID.fromString(identity))
                        } catch (e: Exception) {
                            currentCoroutineContext().ensureActive()
                            Log.w("Helper", "Bluetooth unavailable", e)
                            Sharing.ble.value = BleState.Unsupported
                        }
                    }
                }
            }
            wifiAddresses().retryWhen { error, _ ->
                Log.w("Helper", "Wi-Fi monitoring unavailable", error)
                Sharing.status.value = Status.Retrying
                delay(30_000)
                true
            }.onEach { address ->
                // collectLatest waits for the previous mDNS shutdown before entering its block.
                Sharing.status.value = if (address == null) Status.Waiting else Status.Starting
            }.collectLatest { address ->
                if (address == null) {
                    Sharing.status.value = Status.Waiting
                    return@collectLatest
                }
                var backoff = 1000L
                while (isActive) {
                    Sharing.status.value = Status.Starting
                    try {
                        withContext(Dispatchers.IO) {
                            BatteryLevelServer(applicationContext).serve(address) {
                                backoff = 1000L
                                Sharing.status.value = Status.Sharing
                            }
                        }
                    } catch (error: Exception) {
                        currentCoroutineContext().ensureActive()
                        Log.w("Helper", "Retrying battery service", error)
                        Sharing.status.value = Status.Retrying
                        delay(backoff)
                        backoff = minOf(60_000L, backoff * 2)
                    }
                }
            }
        }
        return START_STICKY
    }

    private fun notification(): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_status)
            .setContentTitle(getString(Sharing.status.value.headline(Sharing.ble.value)))
            .setContentText(battery?.let {
                getString(R.string.summary, it.level, getString(if (it.charging) R.string.charging else R.string.on_battery))
            } ?: getString(R.string.app_name))
            .setContentIntent(open).setOnlyAlertOnce(true).setOngoing(true).setShowWhen(false).build()
    }

    override fun onDestroy() {
        scope.cancel()
        Sharing.ble.value = BleState.Off
        unregisterReceiver(receiver)
        Sharing.status.value = Status.Paused
        super.onDestroy()
    }

    override fun onBind(intent: Intent?) = null
}
