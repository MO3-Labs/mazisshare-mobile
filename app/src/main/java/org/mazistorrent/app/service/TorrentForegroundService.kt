package org.mazistorrent.app.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.mazistorrent.app.MazisTorrentApp
import org.mazistorrent.app.R
import org.mazistorrent.app.engine.TorrentEngine
import org.mazistorrent.app.engine.model.TorrentStatus
import org.mazistorrent.app.ui.MainActivity
import org.mazistorrent.app.util.Formatters

class TorrentForegroundService : Service() {

    private val scope = CoroutineScope(Dispatchers.Main + Job())
    private var engine: TorrentEngine? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var connectivityManager: ConnectivityManager? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    companion object {
        const val NOTIFICATION_ID = 1001
        const val ACTION_START = "org.mazistorrent.action.START"
        const val ACTION_PAUSE_ALL = "org.mazistorrent.action.PAUSE_ALL"
        const val ACTION_RESUME_ALL = "org.mazistorrent.action.RESUME_ALL"
        const val ACTION_STOP = "org.mazistorrent.action.STOP"

        fun start(context: Context) {
            val intent = Intent(context, TorrentForegroundService::class.java).apply {
                action = ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, TorrentForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }

    override fun onCreate() {
        super.onCreate()
        engine = TorrentEngine.getInstance(this)
        acquireWakeLock()
        registerNetworkMonitoring()
        registerBatteryMonitoring()
        startNotificationFlow()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE_ALL -> engine?.pauseAll()
            ACTION_RESUME_ALL -> engine?.resumeAll()
            ACTION_STOP -> {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
        }
        startForeground(NOTIFICATION_ID, buildNotification("MazisTorrent Active", "Engine running"))
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        releaseWakeLock()
        networkCallback?.let { connectivityManager?.unregisterNetworkCallback(it) }
    }

    private fun startNotificationFlow() {
        val eng = engine ?: return
        scope.launch {
            combine(eng.sessionStats, eng.torrents) { stats, torrents ->
                Pair(stats, torrents)
            }.collect { (stats, torrents) ->
                val downloadingCount = torrents.count { it.status == TorrentStatus.DOWNLOADING }
                val seedingCount = torrents.count { it.status == TorrentStatus.SEEDING }
                val totalSpeed = "↓ ${Formatters.formatSpeed(stats.downloadRate)}  |  ↑ ${Formatters.formatSpeed(stats.uploadRate)}"
                val statusText = when {
                    downloadingCount > 0 && seedingCount > 0 -> "$downloadingCount downloading, $seedingCount seeding"
                    downloadingCount > 0 -> "$downloadingCount downloading"
                    seedingCount > 0 -> "$seedingCount seeding"
                    torrents.isNotEmpty() -> "${torrents.size} transfers inactive"
                    else -> "No active transfers"
                }

                val notification = buildNotification(totalSpeed, statusText)
                val manager = getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
                manager.notify(NOTIFICATION_ID, notification)

                // Manage wake lock based on active transfers
                if (downloadingCount > 0) {
                    acquireWakeLock()
                } else {
                    releaseWakeLock()
                }
            }
        }
    }

    private fun buildNotification(title: String, content: String): Notification {
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val pauseAllIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, TorrentForegroundService::class.java).apply { action = ACTION_PAUSE_ALL },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val resumeAllIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, TorrentForegroundService::class.java).apply { action = ACTION_RESUME_ALL },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, MazisTorrentApp.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(content)
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(0, "Pause All", pauseAllIntent)
            .addAction(0, "Resume All", resumeAllIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun acquireWakeLock() {
        if (wakeLock == null) {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MazisTorrent::TransferWakeLock")
        }
        if (wakeLock?.isHeld == false) {
            wakeLock?.acquire(24 * 60 * 60 * 1000L) // 24 hours max
        }
    }

    private fun releaseWakeLock() {
        if (wakeLock?.isHeld == true) {
            wakeLock?.release()
        }
    }

    private fun registerNetworkMonitoring() {
        connectivityManager = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()

        networkCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                checkNetworkRules()
            }

            override fun onLost(network: Network) {
                checkNetworkRules()
            }
        }
        connectivityManager?.registerNetworkCallback(request, networkCallback!!)
    }

    private fun checkNetworkRules() {
        val eng = engine ?: return
        val settings = eng.settings.value
        if (settings.wifiOnly) {
            val isWifi = isWifiConnected()
            if (!isWifi) {
                eng.pauseAll()
            }
        }
    }

    private fun isWifiConnected(): Boolean {
        val cm = connectivityManager ?: return false
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    private fun registerBatteryMonitoring() {
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val eng = engine ?: return
                val settings = eng.settings.value
                val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
                val batteryPct = if (level >= 0 && scale > 0) (level * 100 / scale) else 100
                val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
                val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                        status == BatteryManager.BATTERY_STATUS_FULL

                if (settings.chargeOnly && !isCharging) {
                    eng.pauseAll()
                } else if (settings.pauseOnLowBattery && !isCharging && batteryPct <= settings.lowBatteryThreshold) {
                    eng.pauseAll()
                }
            }
        }, filter)
    }
}
