package com.allmybatteries.helper

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.header
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.Socket
import javax.jmdns.JmDNS
import javax.jmdns.ServiceInfo

private const val PORT = 10868
private const val TYPE = "_amb-battery._tcp.local."

// Android may recreate the service while its previous instance is still closing
// mDNS and the HTTP listener. Keep ownership of the port until stop() returns.
private val listenerLock = Mutex()

// One Wi-Fi address owns the listener, multicast lock and advertisement together.
class BatteryLevelServer(private val context: Context) {
    suspend fun serve(address: Inet4Address, ready: () -> Unit): Unit = listenerLock.withLock {
        val id = requireNotNull(Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID))
        val host = "AMB_$id"
        val server = embeddedServer(CIO, host = requireNotNull(address.hostAddress), port = PORT) {
            routing {
                get("/battery") {
                    call.response.header(HttpHeaders.CacheControl, "no-store")
                    val battery = context.battery()
                    if (battery == null || !context.preferences.getBoolean("sharing", false)) {
                        call.respondText("", status = HttpStatusCode.ServiceUnavailable)
                        return@get
                    }
                    val identity = context.preferences.getString(BLE_ID, null)
                    call.respondText(battery.json(context.deviceName, id, Build.MODEL, identity), ContentType.Application.Json)
                    context.recordRead()
                }
            }
        }
        try {
            server.start(wait = false)
            server.engine.resolvedConnectors()
            currentCoroutineContext().ensureActive()
            val lock = context.getSystemService(WifiManager::class.java).createMulticastLock("amb:discovery")
            lock.acquire()
            try {
                JmDNS.create(address, host).use { dns ->
                    val info = ServiceInfo.create(TYPE, host, PORT, "path=/battery")
                    dns.registerService(info)
                    currentCoroutineContext().ensureActive()
                    ready()
                    while (true) {
                        delay(5 * 60_000L)
                        // A probe must never count as a read by another device.
                        Socket().use { it.connect(InetSocketAddress(address, PORT), 2000) }
                        check(dns.list(TYPE, 2000).any { it.name == info.name && it.port == PORT })
                    }
                }
            } finally {
                lock.release()
            }
        } finally {
            server.stop(0, 1000)
        }
    }
}
