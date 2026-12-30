package org.mazistorrent.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import org.mazistorrent.app.engine.TorrentEngine
import org.mazistorrent.app.share.ShareManager

class MazisTorrentApp : Application() {

    companion object {
        const val CHANNEL_ID = "mazistorrent_transfers"
        const val CHANNEL_NAME = "Active Transfers"
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        // Initialize and start torrent engine
        TorrentEngine.getInstance(this).start()
        ShareManager.getInstance(this).start()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows live download and upload status for active torrents"
                setShowBadge(false)
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }
}
