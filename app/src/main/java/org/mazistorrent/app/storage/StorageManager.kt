package org.mazistorrent.app.storage

import android.content.Context
import android.os.Build
import android.os.Environment
import java.io.File

class StorageManager(private val context: Context) {

    fun hasAllFilesAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            true
        }
    }

    /**
     * Resolves a POSIX-writable download folder for the native torrent engine.
     * Public Downloads is used only when all-files access is granted; otherwise
     * the app-specific external directory is used so libtorrent can open files.
     */
    fun getDefaultDownloadDir(): File {
        if (hasAllFilesAccess()) {
            val publicDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val appFolder = File(publicDir, "MazisTorrent")
            if (ensureWritable(appFolder)) {
                return appFolder
            }
        }
        return appSpecificDownloadDir("MazisTorrent")
    }

    fun getShareInboxDir(): File {
        if (hasAllFilesAccess()) {
            val publicDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val appFolder = File(publicDir, "MazisShare")
            if (ensureWritable(appFolder)) {
                return appFolder
            }
        }
        return appSpecificDownloadDir("MazisShare")
    }

    fun prepareDownloadDir(customPath: String?): String {
        val dir = if (!customPath.isNullOrBlank()) {
            File(customPath)
        } else {
            getDefaultDownloadDir()
        }
        if (!ensureWritable(dir)) {
            return appSpecificDownloadDir("MazisTorrent").absolutePath
        }
        return dir.absolutePath
    }

    private fun appSpecificDownloadDir(child: String): File {
        val appSpecificDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: context.filesDir
        val folder = File(appSpecificDir, child)
        folder.mkdirs()
        return folder
    }

    companion object {
        fun ensureWritable(dir: File): Boolean {
            return try {
                if (!dir.exists() && !dir.mkdirs()) return false
                if (!dir.isDirectory) return false
                val probe = File(dir, ".mazis_write_probe")
                probe.writeText("ok")
                probe.delete()
                true
            } catch (_: Exception) {
                false
            }
        }
    }
}
