package com.clumsy.mobile

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import hev.htproxy.TProxyService
import java.io.File
import java.net.InetAddress
import java.util.concurrent.Executors

class ClumsyVpnService : VpnService() {
    @Volatile private var tun: ParcelFileDescriptor? = null
    @Volatile private var socksServer: LocalSocks5Server? = null
    @Volatile private var shaper: NetworkShaper? = null
    private val worker = Executors.newSingleThreadExecutor()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> stopTunnel()
            ACTION_START -> {
                if (tun == null && RuntimeState.status.value != VpnStatus.STARTING) {
                    RuntimeState.setStatus(VpnStatus.STARTING, "Подготовка локального VPN…")
                    startForegroundCompat()
                    worker.execute { startTunnel() }
                }
            }
        }
        return START_STICKY
    }

    private fun startTunnel() {
        var localSocks: LocalSocks5Server? = null
        var activeShaper: NetworkShaper? = null
        var established: ParcelFileDescriptor? = null
        try {
            SettingsStore.init(this)
            RuntimeState.resetStats()
            val profile = SettingsStore.load()
            if (profile.selectedOnly && profile.selectedApps.isEmpty()) {
                throw IllegalStateException("Сначала выбери приложения для обработки")
            }

            activeShaper = NetworkShaper()
            localSocks = LocalSocks5Server(this, activeShaper)
            val socksPort = localSocks.start()

            val builder = Builder()
                .setSession("Clumsy Mobile")
                .setMtu(1500)
                .addAddress("198.18.0.1", 32)
                .addRoute("0.0.0.0", 0)
                .addDnsServer(InetAddress.getByName("1.1.1.1"))
                .addAddress("fc00::1", 128)
                .addRoute("::", 0)
                .addDnsServer(InetAddress.getByName("2606:4700:4700::1111"))
                .setBlocking(false)

            if (profile.selectedOnly) {
                var allowedCount = 0
                profile.selectedApps.forEach { packageName ->
                    try {
                        builder.addAllowedApplication(packageName)
                        allowedCount++
                    } catch (e: Exception) {
                        android.util.Log.w(TAG, "Cannot include $packageName", e)
                    }
                }
                if (allowedCount == 0) throw IllegalStateException("Нет доступных приложений в выбранном списке")
            } else {
                builder.addDisallowedApplication(packageName)
            }

            established = builder.establish()
                ?: throw IllegalStateException("Android не создал VPN-интерфейс")

            val config = File(cacheDir, "hev-tun2socks.yml")
            config.writeText(
                """
                tunnel:
                  mtu: 1500
                  ipv4: 198.18.0.1
                  ipv6: 'fc00::1'
                  icmp: 'reply'
                socks5:
                  address: '127.0.0.1'
                  port: $socksPort
                  udp: 'udp'
                misc:
                  max-session-count: 2048
                  tcp-read-write-timeout: 300000
                  udp-read-write-timeout: 60000
                  log-level: warn
                """.trimIndent()
            )

            val started = TProxyService.TProxyStartService(config.absolutePath, established.fd)
            if (!started) throw IllegalStateException("Не удалось запустить сетевой движок")

            tun = established
            socksServer = localSocks
            shaper = activeShaper
            established = null
            localSocks = null
            activeShaper = null
            RuntimeState.setStatus(VpnStatus.RUNNING, "VPN включён · локальная обработка трафика")
            updateNotification("Обработка трафика активна")
        } catch (e: Exception) {
            android.util.Log.e(TAG, "VPN start failed", e)
            try { TProxyService.TProxyStopService() } catch (_: Throwable) { }
            try { established?.close() } catch (_: Exception) { }
            try { localSocks?.stop() } catch (_: Exception) { }
            try { activeShaper?.close() } catch (_: Exception) { }
            RuntimeState.setStatus(VpnStatus.ERROR, e.message ?: "Не удалось запустить VPN")
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun startForegroundCompat() {
        createNotificationChannel()
        val notification = buildNotification("Запускается локальный VPN")
        if (Build.VERSION.SDK_INT >= 34) {
            ServiceCompat.startForeground(
                this, NOTIFICATION_ID, notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(message: String) {
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification(message))
    }

    private fun buildNotification(message: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 1, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this, 2, Intent(this, ClumsyVpnService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_upload_done)
            .setContentTitle("Clumsy Mobile")
            .setContentText(message)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(android.R.drawable.ic_media_pause, "Остановить", stopIntent)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, "Clumsy Mobile VPN", NotificationManager.IMPORTANCE_LOW
            )
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
        }
    }

    private fun stopTunnel() {
        if (RuntimeState.status.value == VpnStatus.STOPPED) {
            stopSelf()
            return
        }
        RuntimeState.setStatus(VpnStatus.STOPPED, "Останавливаю VPN…")
        worker.execute {
            try { TProxyService.TProxyStopService() } catch (e: Throwable) {
                android.util.Log.w(TAG, "Native tunnel stop failed", e)
            }
            try { tun?.close() } catch (_: Exception) { }
            tun = null
            try { socksServer?.stop() } catch (_: Exception) { }
            socksServer = null
            try { shaper?.close() } catch (_: Exception) { }
            shaper = null
            RuntimeState.setStatus(VpnStatus.STOPPED, "VPN отключён")
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    override fun onRevoke() {
        stopTunnel()
        super.onRevoke()
    }

    override fun onDestroy() {
        try { TProxyService.TProxyStopService() } catch (_: Throwable) { }
        try { tun?.close() } catch (_: Exception) { }
        try { socksServer?.stop() } catch (_: Exception) { }
        try { shaper?.close() } catch (_: Exception) { }
        worker.shutdownNow()
        RuntimeState.setStatus(VpnStatus.STOPPED, "VPN отключён")
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.clumsy.mobile.START"
        const val ACTION_STOP = "com.clumsy.mobile.STOP"
        private const val TAG = "ClumsyVpnService"
        private const val CHANNEL_ID = "clumsy_vpn"
        private const val NOTIFICATION_ID = 7301
    }
}
