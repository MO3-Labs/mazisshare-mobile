package org.mazistorrent.app.util

import java.util.Locale

object Formatters {

    /**
     * Formats bytes into a human-readable string: B, KB, MB, GB, TB.
     */
    fun formatBytes(bytes: Long): String {
        if (bytes <= 0) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var unitIndex = 0
        while (value >= 1024.0 && unitIndex < units.size - 1) {
            value /= 1024.0
            unitIndex++
        }
        return if (unitIndex == 0) {
            "${bytes} B"
        } else {
            String.format(Locale.US, "%.1f %s", value, units[unitIndex])
        }
    }

    /**
     * Formats bytes per second into standard BitTorrent speed string (e.g. 4.2 MB/s).
     */
    fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0) return "0 B/s"
        return "${formatBytes(bytesPerSec)}/s"
    }

    /**
     * Formats remaining time in seconds to human-readable ETA (e.g. 1h 24m or 34s).
     */
    fun formatEta(seconds: Long): String {
        if (seconds < 0 || seconds >= 86400 * 365) return "∞"
        if (seconds < 60) return "${seconds}s"
        val minutes = seconds / 60
        val remainingSecs = seconds % 60
        if (minutes < 60) {
            return "${minutes}m ${remainingSecs}s"
        }
        val hours = minutes / 60
        val remainingMins = minutes % 60
        if (hours < 24) {
            return "${hours}h ${remainingMins}m"
        }
        val days = hours / 24
        val remainingHours = hours % 24
        return "${days}d ${remainingHours}h"
    }

    /**
     * Formats share ratio to two decimal places (e.g. 1.25).
     */
    fun formatRatio(ratio: Float): String {
        if (ratio < 0f || ratio.isNaN()) return "0.00"
        return String.format(Locale.US, "%.2f", ratio)
    }

    /**
     * Formats elapsed seconds to hh:mm:ss.
     */
    fun formatDuration(seconds: Long): String {
        if (seconds <= 0) return "00:00:00"
        val hours = seconds / 3600
        val minutes = (seconds % 3600) / 60
        val secs = seconds % 60
        return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, secs)
    }
}
