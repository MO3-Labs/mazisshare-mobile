package org.mazistorrent.app.share

import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.core.content.FileProvider
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

import org.json.JSONArray
import org.json.JSONObject
import org.mazistorrent.app.engine.TorrentEngine
import org.mazistorrent.app.engine.model.TorrentStatus
import org.mazistorrent.app.share.model.ShareCategory
import org.mazistorrent.app.share.model.ShareDevice
import org.mazistorrent.app.share.model.ShareOsType
import org.mazistorrent.app.share.model.ShareTransfer
import org.mazistorrent.app.share.model.ShareTransferStatus
import org.mazistorrent.app.share.model.ShareableItem
import org.mazistorrent.app.storage.StorageManager
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max

class ShareManager private constructor(private val context: Context) {

    private val storage = StorageManager(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _devices = MutableStateFlow<List<ShareDevice>>(emptyList())
    val devices: StateFlow<List<ShareDevice>> = _devices.asStateFlow()

    private val _transfers = MutableStateFlow<List<ShareTransfer>>(emptyList())
    val transfers: StateFlow<List<ShareTransfer>> = _transfers.asStateFlow()

    private val _localEndpoint = MutableStateFlow("discovering…")
    val localEndpoint: StateFlow<String> = _localEndpoint.asStateFlow()

    private val deviceMap = ConcurrentHashMap<String, ShareDevice>()
    private val seenOutbox = ConcurrentHashMap.newKeySet<String>()
    private val cancelled = ConcurrentHashMap.newKeySet<String>()

    private var beaconJob: Job? = null
    private var serverJob: Job? = null
    private var pollJob: Job? = null
    private var udpSocket: DatagramSocket? = null
    private var serverSocket: ServerSocket? = null

    val deviceId: String = Build.MODEL.ifBlank { "MazisPhone" } + "-" + Build.DEVICE
    val deviceName: String = "MazisTorrent (${Build.MODEL})"

    companion object {
        private const val TAG = "ShareManager"
        const val HTTP_PORT = 7422
        const val BEACON_PORT = 7421
        const val DESKTOP_PORT = 7420
        private const val MAX_HISTORY = 80

        @Volatile
        private var instance: ShareManager? = null

        fun getInstance(context: Context): ShareManager {
            return instance ?: synchronized(this) {
                instance ?: ShareManager(context.applicationContext).also { instance = it }
            }
        }
    }

    init {
        loadPersistedTransfers()
        migrateLegacyInbox()
        syncInboxHistory()
        persistTransfers()
    }

    fun start() {
        migrateLegacyInbox()
        syncInboxHistory()
        if (beaconJob?.isActive == true) return
        startReceiver()
        startBeacon()
        startDesktopPoll()
        probeEmulatorHost()
    }

    fun stop() {
        beaconJob?.cancel()
        serverJob?.cancel()
        pollJob?.cancel()
        try { udpSocket?.close() } catch (_: Exception) {}
        try { serverSocket?.close() } catch (_: Exception) {}
        udpSocket = null
        serverSocket = null
    }

    fun completedTorrents(): List<ShareableItem> {
        return TorrentEngine.getInstance(context).torrents.value
            .filter { it.status == TorrentStatus.COMPLETED || it.status == TorrentStatus.SEEDING || it.progress >= 1f }
            .map { item ->
                ShareableItem(
                    id = item.id,
                    name = item.name,
                    path = item.savePath,
                    sizeBytes = item.totalSize,
                    category = ShareCategory.TORRENTS
                )
            }
    }

    fun addManualDevice(ip: String, port: Int = DESKTOP_PORT) {
        val cleanIp = ip.trim()
        if (cleanIp.isEmpty()) return
        upsertDevice(
            ShareDevice(
                id = "manual-$cleanIp-$port",
                name = "Manual ($cleanIp)",
                ip = cleanIp,
                port = port,
                osType = ShareOsType.DESKTOP
            )
        )
    }

    fun preferredDesktop(): ShareDevice? = _devices.value.firstOrNull { it.osType == ShareOsType.DESKTOP }

    fun sendTorrentToDesktop(torrentId: String, device: ShareDevice? = preferredDesktop()) {
        val target = device ?: return
        val files = TorrentEngine.getInstance(context).getCompletedFiles(torrentId)
        if (files.isEmpty()) {
            upsertTransfer(
                ShareTransfer(
                    id = UUID.randomUUID().toString(),
                    fileName = "torrent",
                    fileSize = 0,
                    isIncoming = false,
                    status = ShareTransferStatus.FAILED,
                    remoteName = target.name,
                    error = "No completed files found yet"
                )
            )
            return
        }
        files.forEach { sendFile(it, target) }
    }

    fun sendFile(file: File, device: ShareDevice) {
        val transferId = UUID.randomUUID().toString()
        upsertTransfer(
            ShareTransfer(
                id = transferId,
                fileName = file.name,
                fileSize = file.length(),
                isIncoming = false,
                status = ShareTransferStatus.TRANSFERRING,
                remoteName = device.name,
                localPath = file.absolutePath
            )
        )
        scope.launch {
            runCatching { uploadFile(file, device, transferId) }
                .onFailure { err ->
                    Log.e(TAG, "upload failed", err)
                    updateTransfer(transferId) {
                        it.copy(status = ShareTransferStatus.FAILED, error = err.message)
                    }
                }
        }
    }

    fun sendContentUri(uri: Uri, device: ShareDevice, displayName: String, size: Long) {
        val transferId = UUID.randomUUID().toString()
        upsertTransfer(
            ShareTransfer(
                id = transferId,
                fileName = displayName,
                fileSize = size,
                isIncoming = false,
                status = ShareTransferStatus.TRANSFERRING,
                remoteName = device.name,
                localUri = uri.toString()
            )
        )
        scope.launch {
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    uploadStream(input, displayName, size, device, transferId)
                } ?: error("Unable to open $displayName")
            } catch (err: Exception) {
                Log.e(TAG, "uri upload failed", err)
                updateTransfer(transferId) {
                    it.copy(status = ShareTransferStatus.FAILED, error = err.message)
                }
            }
        }
    }

    fun cancel(transferId: String) {
        cancelled.add(transferId)
        updateTransfer(transferId) { it.copy(status = ShareTransferStatus.CANCELLED) }
    }

    fun openTransfer(transfer: ShareTransfer) {
        val path = transfer.localPath
        val storedUri = transfer.localUri
        val uri = when {
            !path.isNullOrBlank() && File(path).exists() -> runCatching {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(path))
            }.getOrNull()
            !storedUri.isNullOrBlank() -> Uri.parse(storedUri)
            else -> null
        }
        if (uri == null) {
            Toast.makeText(context, "File is no longer available", Toast.LENGTH_SHORT).show()
            return
        }
        val mime = resolveMime(transfer.fileName, uri)
        val view = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(
                Intent.createChooser(view, "Open ${transfer.fileName}")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (err: Exception) {
            Toast.makeText(context, "No app can open this file", Toast.LENGTH_SHORT).show()
        }
    }

    private fun resolveMime(fileName: String, uri: Uri): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        if (ext == "apk") return "application/vnd.android.package-archive"
        return context.contentResolver.getType(uri)
            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            ?: "*/*"
    }

    private fun startBeacon() {
        beaconJob = scope.launch {
            val socket = DatagramSocket(null).apply {
                reuseAddress = true
                broadcast = true
                bind(InetSocketAddress(BEACON_PORT))
            }
            udpSocket = socket
            launch {
                val buf = ByteArray(2048)
                while (isActive) {
                    try {
                        val packet = DatagramPacket(buf, buf.size)
                        socket.receive(packet)
                        val text = String(packet.data, 0, packet.length, StandardCharsets.UTF_8)
                        handleBeacon(text, packet.address.hostAddress)
                    } catch (e: Exception) {
                        if (isActive) delay(300)
                    }
                }
            }
            while (isActive) {
                try {
                    val ip = localIpv4() ?: "127.0.0.1"
                    _localEndpoint.value = "$ip:$HTTP_PORT"
                    val payload = JSONObject()
                        .put("id", deviceId)
                        .put("name", deviceName)
                        .put("ip", ip)
                        .put("port", HTTP_PORT)
                        .put("recvPort", HTTP_PORT)
                        .put("type", "mobile")
                        .toString()
                    val data = payload.toByteArray(StandardCharsets.UTF_8)
                    val broadcast = InetAddress.getByName("255.255.255.255")
                    socket.send(DatagramPacket(data, data.size, broadcast, BEACON_PORT))
                    pruneStale()
                } catch (e: Exception) {
                    Log.w(TAG, "beacon send failed: ${e.message}")
                }
                delay(2000)
            }
        }
    }

    private fun handleBeacon(text: String, sourceIp: String?) {
        val json = runCatching { JSONObject(text) }.getOrNull() ?: return
        val type = json.optString("type")
        if (type != "desktop") return
        val ip = json.optString("ip").ifBlank { sourceIp ?: return }
        val port = json.optInt("port", DESKTOP_PORT)
        val name = json.optString("name", "MazisShare Desktop")
        val id = json.optString("id", "$ip:$port")
        upsertDevice(
            ShareDevice(
                id = id,
                name = name,
                ip = ip,
                port = port,
                recvPort = json.optInt("recvPort", port),
                osType = ShareOsType.DESKTOP
            )
        )
    }

    private fun probeEmulatorHost() {
        scope.launch {
            listOf("10.0.2.2", "127.0.0.1").forEach { host ->
                if (pingDesktop(host, DESKTOP_PORT)) {
                    upsertDevice(
                        ShareDevice(
                            id = "emu-$host",
                            name = "Linux Desktop ($host)",
                            ip = host,
                            port = DESKTOP_PORT,
                            osType = ShareOsType.DESKTOP
                        )
                    )
                }
            }
        }
    }

    private fun startDesktopPoll() {
        pollJob = scope.launch {
            while (isActive) {
                preferredDesktop()?.let { desktop ->
                    drainOutbox(desktop)
                }
                delay(2500)
            }
        }
    }

    private fun drainOutbox(desktop: ShareDevice) {
        try {
            val url = URL("http://${desktop.ip}:${desktop.port}/api/outbox")
            val conn = url.openConnection() as HttpURLConnection
            conn.connectTimeout = 1500
            conn.readTimeout = 3000
            conn.requestMethod = "GET"
            if (conn.responseCode != 200) {
                conn.disconnect()
                return
            }
            val body = conn.inputStream.bufferedReader().readText()
            conn.disconnect()
            val arr = org.json.JSONArray(body)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val id = obj.getString("id")
                if (!seenOutbox.add(id)) continue
                val name = obj.optString("name", "file")
                val size = obj.optLong("size", -1)
                downloadOutboxItem(desktop, id, name, size)
            }
        } catch (_: Exception) {
        }
    }

    private fun downloadOutboxItem(desktop: ShareDevice, id: String, name: String, size: Long) {
        val transferId = "in-$id"
        val destDir = storage.getShareInboxDir()
        val dest = uniqueFile(destDir, name)
        upsertTransfer(
            ShareTransfer(
                id = transferId,
                fileName = name,
                fileSize = size,
                isIncoming = true,
                status = ShareTransferStatus.TRANSFERRING,
                remoteName = desktop.name,
                localPath = dest.absolutePath
            )
        )
        scope.launch {
            try {
                val url = URL("http://${desktop.ip}:${desktop.port}/api/outbox/$id")
                val conn = url.openConnection() as HttpURLConnection
                conn.connectTimeout = 4000
                conn.readTimeout = 0
                conn.requestMethod = "GET"
                val expected = if (size > 0) size else conn.contentLengthLong
                conn.inputStream.use { input ->
                    FileOutputStream(dest).use { out ->
                        copyWithProgress(input, out, expected, transferId)
                    }
                }
                conn.disconnect()
                scanMedia(dest)
                updateTransfer(transferId) {
                    it.copy(
                        status = ShareTransferStatus.COMPLETED,
                        bytesTransferred = dest.length(),
                        fileSize = dest.length()
                    )
                }
            } catch (err: Exception) {
                updateTransfer(transferId) {
                    it.copy(status = ShareTransferStatus.FAILED, error = err.message)
                }
            }
        }
    }

    private fun startReceiver() {
        serverJob = scope.launch {
            try {
                val server = ServerSocket()
                server.reuseAddress = true
                server.bind(InetSocketAddress(HTTP_PORT))
                serverSocket = server
                while (isActive) {
                    val socket = try {
                        server.accept()
                    } catch (_: Exception) {
                        break
                    }
                    launch { handleClient(socket) }
                }
            } catch (e: Exception) {
                Log.w(TAG, "receiver bind failed: ${e.message}")
            }
        }
    }

    private fun handleClient(socket: Socket) {
        socket.soTimeout = 30_000
        try {
            val input = BufferedInputStream(socket.getInputStream())
            val requestLine = readLine(input) ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0]
            val path = parts[1]
            val headers = mutableMapOf<String, String>()
            while (true) {
                val line = readLine(input) ?: break
                if (line.isEmpty()) break
                val idx = line.indexOf(':')
                if (idx > 0) {
                    headers[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
                }
            }
            val output = BufferedOutputStream(socket.getOutputStream())
            when {
                method == "GET" && (path == "/api/ping" || path == "/api/device") -> {
                    val body = JSONObject()
                        .put("id", deviceId)
                        .put("name", deviceName)
                        .put("type", "mobile")
                        .put("port", HTTP_PORT)
                        .toString()
                    writeResponse(output, 200, "application/json", body.toByteArray())
                }
                method == "POST" && path == "/api/upload" -> {
                    val fileName = headers["x-filename"] ?: "received.bin"
                    val size = headers["content-length"]?.toLongOrNull() ?: -1L
                    val dest = uniqueFile(storage.getShareInboxDir(), fileName)
                    val transferId = UUID.randomUUID().toString()
                    upsertTransfer(
                        ShareTransfer(
                            id = transferId,
                            fileName = fileName,
                            fileSize = size,
                            isIncoming = true,
                            status = ShareTransferStatus.TRANSFERRING,
                            remoteName = socket.inetAddress.hostAddress ?: "peer",
                            localPath = dest.absolutePath
                        )
                    )
                    FileOutputStream(dest).use { out ->
                        copyWithProgress(input, out, size, transferId)
                    }
                    scanMedia(dest)
                    updateTransfer(transferId) {
                        it.copy(status = ShareTransferStatus.COMPLETED, bytesTransferred = dest.length())
                    }
                    writeResponse(output, 200, "application/json", """{"ok":true}""".toByteArray())
                }
                else -> writeResponse(output, 404, "text/plain", "not found".toByteArray())
            }
            output.flush()
        } catch (e: Exception) {
            Log.w(TAG, "client error: ${e.message}")
        } finally {
            try { socket.close() } catch (_: Exception) {}
        }
    }

    private fun uploadFile(file: File, device: ShareDevice, transferId: String) {
        FileInputStream(file).use { input ->
            uploadStream(input, file.name, file.length(), device, transferId)
        }
    }

    private fun uploadStream(
        input: java.io.InputStream,
        fileName: String,
        size: Long,
        device: ShareDevice,
        transferId: String
    ) {
        val url = URL("http://${device.ip}:${device.port}/api/upload")
        val conn = url.openConnection() as HttpURLConnection
        conn.doOutput = true
        conn.requestMethod = "POST"
        conn.useCaches = false
        conn.connectTimeout = 5000
        conn.readTimeout = 0
        conn.setRequestProperty("Content-Type", "application/octet-stream")
        conn.setRequestProperty("X-Filename", fileName)
        if (size >= 0) {
            conn.setRequestProperty("X-Filesize", size.toString())
            conn.setFixedLengthStreamingMode(size)
        } else {
            conn.setChunkedStreamingMode(64 * 1024)
        }
        conn.outputStream.use { out ->
            copyWithProgress(input, out, size, transferId)
        }
        val code = conn.responseCode
        conn.disconnect()
        if (code in 200..299) {
            updateTransfer(transferId) {
                it.copy(status = ShareTransferStatus.COMPLETED, bytesTransferred = max(size, it.bytesTransferred))
            }
        } else {
            updateTransfer(transferId) {
                it.copy(status = ShareTransferStatus.FAILED, error = "HTTP $code")
            }
        }
    }

    private fun copyWithProgress(
        input: java.io.InputStream,
        output: java.io.OutputStream,
        expected: Long,
        transferId: String
    ) {
        val buf = ByteArray(64 * 1024)
        var copied = 0L
        var lastTs = System.nanoTime()
        var lastCopied = 0L
        while (true) {
            if (cancelled.contains(transferId)) return
            val n = input.read(buf)
            if (n <= 0) break
            output.write(buf, 0, n)
            copied += n
            val now = System.nanoTime()
            val dt = now - lastTs
            if (dt >= 200_000_000L) {
                val speed = ((copied - lastCopied) * 1_000_000_000L) / max(dt, 1)
                lastTs = now
                lastCopied = copied
                updateTransfer(transferId) {
                    it.copy(
                        bytesTransferred = copied,
                        fileSize = if (expected > 0) expected else it.fileSize,
                        speedBytesPerSec = speed,
                        status = ShareTransferStatus.TRANSFERRING
                    )
                }
            }
        }
        output.flush()
        updateTransfer(transferId) {
            it.copy(bytesTransferred = copied, speedBytesPerSec = 0)
        }
    }

    private fun pingDesktop(ip: String, port: Int): Boolean {
        return try {
            val url = URL("http://$ip:$port/api/device")
            val conn = url.openConnection() as HttpURLConnection
            conn.connectTimeout = 800
            conn.readTimeout = 800
            conn.requestMethod = "GET"
            val ok = conn.responseCode == 200
            if (ok) {
                val body = conn.inputStream.bufferedReader().readText()
                val json = JSONObject(body)
                upsertDevice(
                    ShareDevice(
                        id = json.optString("id", "emu-$ip"),
                        name = json.optString("name", "Linux Desktop"),
                        ip = ip,
                        port = json.optInt("port", port),
                        osType = ShareOsType.DESKTOP
                    )
                )
            }
            conn.disconnect()
            ok
        } catch (_: Exception) {
            false
        }
    }

    private fun upsertDevice(device: ShareDevice) {
        deviceMap[device.id] = device.copy(lastSeenMillis = System.currentTimeMillis())
        _devices.value = deviceMap.values.sortedBy { it.name }
    }

    private fun pruneStale() {
        val cutoff = System.currentTimeMillis() - 15_000
        val stale = deviceMap.filterValues { it.lastSeenMillis < cutoff && !it.id.startsWith("manual-") && !it.id.startsWith("emu-") }.keys
        stale.forEach { deviceMap.remove(it) }
        if (stale.isNotEmpty()) {
            _devices.value = deviceMap.values.sortedBy { it.name }
        }
    }

    private fun upsertTransfer(transfer: ShareTransfer) {
        val current = _transfers.value.toMutableList()
        val idx = current.indexOfFirst { it.id == transfer.id }
        if (idx >= 0) current[idx] = transfer else current.add(0, transfer)
        _transfers.value = current.take(MAX_HISTORY)
        persistTransfers()
    }

    private fun updateTransfer(id: String, transform: (ShareTransfer) -> ShareTransfer) {
        val current = _transfers.value.toMutableList()
        val idx = current.indexOfFirst { it.id == id }
        if (idx >= 0) {
            current[idx] = transform(current[idx])
            _transfers.value = current
            persistTransfers()
        }
    }

    private val historyFile: File
        get() = File(context.filesDir, "share_transfers.json")

    private fun nullableString(obj: JSONObject, key: String): String? {
        if (!obj.has(key) || obj.isNull(key)) return null
        return obj.optString(key, "").takeIf { it.isNotEmpty() && it != "null" }
    }

    private fun loadPersistedTransfers() {
        runCatching {
            if (!historyFile.isFile) return
            val arr = JSONArray(historyFile.readText())
            val loaded = mutableListOf<ShareTransfer>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val rawStatus = runCatching {
                    ShareTransferStatus.valueOf(o.optString("status", "COMPLETED"))
                }.getOrDefault(ShareTransferStatus.COMPLETED)
                val status = if (rawStatus == ShareTransferStatus.TRANSFERRING ||
                    rawStatus == ShareTransferStatus.QUEUED
                ) ShareTransferStatus.FAILED else rawStatus
                val error = nullableString(o, "error")
                    ?: if (status == ShareTransferStatus.FAILED) "Interrupted when app closed" else null
                loaded.add(
                    ShareTransfer(
                        id = o.optString("id", UUID.randomUUID().toString()),
                        fileName = o.optString("fileName", "file"),
                        fileSize = o.optLong("fileSize", 0L),
                        bytesTransferred = o.optLong("bytesTransferred", 0L),
                        speedBytesPerSec = o.optLong("speedBytesPerSec", 0L),
                        isIncoming = o.optBoolean("isIncoming", true),
                        status = status,
                        remoteName = o.optString("remoteName", ""),
                        error = error,
                        localPath = nullableString(o, "localPath"),
                        localUri = nullableString(o, "localUri")
                    )
                )
            }
            _transfers.value = loaded.take(MAX_HISTORY)
        }.onFailure { Log.w(TAG, "history load failed: ${it.message}") }
    }

    @Synchronized
    private fun persistTransfers() {
        runCatching {
            val arr = JSONArray()
            _transfers.value.take(MAX_HISTORY).forEach { t ->
                arr.put(JSONObject().apply {
                    put("id", t.id)
                    put("fileName", t.fileName)
                    put("fileSize", t.fileSize)
                    put("bytesTransferred", t.bytesTransferred)
                    put("speedBytesPerSec", t.speedBytesPerSec)
                    put("isIncoming", t.isIncoming)
                    put("status", t.status.name)
                    put("remoteName", t.remoteName)
                    put("error", t.error ?: JSONObject.NULL)
                    put("localPath", t.localPath ?: JSONObject.NULL)
                    put("localUri", t.localUri ?: JSONObject.NULL)
                })
            }
            context.filesDir.mkdirs()
            val tmp = File(context.filesDir, "share_transfers.json.tmp")
            tmp.writeText(arr.toString())
            if (!tmp.renameTo(historyFile)) {
                historyFile.writeText(arr.toString())
                tmp.delete()
            }
        }.onFailure { Log.w(TAG, "history save failed: ${it.message}") }
    }

    private fun safeFileName(name: String): String =
        name.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "file.bin" }

    private fun legacyInboxDir(): File {
        val base = context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        return File(base, "MazisShare")
    }

    private fun migrateLegacyInbox() {
        runCatching {
            val oldDir = legacyInboxDir()
            val newDir = storage.getShareInboxDir()
            if (oldDir.canonicalPath == newDir.canonicalPath) return
            if (!oldDir.isDirectory) return
            newDir.mkdirs()
            oldDir.listFiles()?.forEach { src ->
                if (!src.isFile) return@forEach
                val sameName = File(newDir, safeFileName(src.name))
                if (sameName.isFile && sameName.length() == src.length()) {
                    // Already copied during an earlier attempt; just clean up the hidden duplicate.
                    runCatching { src.delete() }
                    scanMedia(sameName)
                    ensureHistoryEntry(sameName)
                    return@forEach
                }
                val dest = uniqueFile(newDir, src.name)
                val moved = runCatching {
                    if (src.renameTo(dest)) {
                        true
                    } else {
                        src.inputStream().use { input ->
                            dest.outputStream().use { output -> input.copyTo(output) }
                        }
                        val ok = src.delete()
                        if (ok) true else error("Could not remove old file")
                    }
                }.onFailure { Log.w(TAG, "legacy move failed for ${src.name}: ${it.message}") }
                    .getOrDefault(false)
                if (moved) {
                    scanMedia(dest)
                    ensureHistoryEntry(dest)
                }
            }
            if (oldDir.listFiles()?.isEmpty() != false) {
                runCatching { oldDir.delete() }
            }
        }.onFailure { Log.w(TAG, "legacy inbox migration failed: ${it.message}") }
    }

    private fun syncInboxHistory() {
        runCatching {
            val inbox = storage.getShareInboxDir()
            inbox.listFiles()?.forEach { file ->
                if (file.isFile) ensureHistoryEntry(file)
            }
        }.onFailure { Log.w(TAG, "inbox history sync failed: ${it.message}") }
    }

    private fun ensureHistoryEntry(file: File) {
        val absolute = file.absolutePath
        if (file.length() <= 0 && !file.exists()) return
        if (_transfers.value.any { it.localPath == absolute }) return
        val history = ShareTransfer(
            id = "inbox-" + absolute.hashCode().toString(16),
            fileName = file.name,
            fileSize = file.length(),
            bytesTransferred = file.length(),
            isIncoming = true,
            status = ShareTransferStatus.COMPLETED,
            remoteName = "Previous transfer",
            localPath = absolute
        )
        upsertTransfer(history)
    }

    private fun scanMedia(file: File) {
        runCatching {
            MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), null, null)
        }
    }

    private fun uniqueFile(dir: File, name: String): File {
        dir.mkdirs()
        val safe = safeFileName(name)
        var candidate = File(dir, safe)
        var n = 1
        while (candidate.exists()) {
            candidate = File(dir, "${n}_$safe")
            n++
        }
        return candidate
    }

    private fun localIpv4(): String? {
        val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
        for (nif in interfaces) {
            if (!nif.isUp || nif.isLoopback) continue
            val addrs = nif.inetAddresses
            while (addrs.hasMoreElements()) {
                val addr = addrs.nextElement()
                if (addr is Inet4Address && !addr.isLoopbackAddress) {
                    return addr.hostAddress
                }
            }
        }
        return null
    }

    private fun readLine(input: BufferedInputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val b = input.read()
            if (b == -1) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) break
            if (b != '\r'.code) sb.append(b.toChar())
        }
        return sb.toString()
    }

    private fun writeResponse(output: BufferedOutputStream, code: Int, contentType: String, body: ByteArray) {
        val status = when (code) {
            200 -> "OK"
            404 -> "Not Found"
            else -> "OK"
        }
        val header = "HTTP/1.1 $code $status\r\nContent-Type: $contentType\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n"
        output.write(header.toByteArray(StandardCharsets.US_ASCII))
        output.write(body)
    }
}
