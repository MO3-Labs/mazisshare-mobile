package org.mazistorrent.app.engine

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.libtorrent4j.AlertListener
import org.libtorrent4j.AnnounceEntry
import org.libtorrent4j.Priority as LtPriority
import org.libtorrent4j.SessionManager
import org.libtorrent4j.SessionParams
import org.libtorrent4j.SettingsPack
import org.libtorrent4j.Sha1Hash
import org.libtorrent4j.TorrentFlags
import org.libtorrent4j.TorrentHandle
import org.libtorrent4j.TorrentInfo
import org.libtorrent4j.TorrentStatus as LtStatus
import org.libtorrent4j.alerts.Alert
import org.libtorrent4j.alerts.AlertType
import org.libtorrent4j.alerts.MetadataReceivedAlert
import org.libtorrent4j.alerts.PieceFinishedAlert
import org.libtorrent4j.alerts.TorrentFinishedAlert
import org.libtorrent4j.swig.error_code
import org.libtorrent4j.swig.libtorrent
import org.libtorrent4j.swig.session_handle
import org.libtorrent4j.swig.settings_pack
import org.libtorrent4j.swig.string_vector
import org.libtorrent4j.swig.torrent_flags_t
import org.mazistorrent.app.engine.model.AppSettings
import org.mazistorrent.app.engine.model.FileItem
import org.mazistorrent.app.engine.model.PeerInfo
import org.mazistorrent.app.engine.model.Priority
import org.mazistorrent.app.engine.model.SessionStats
import org.mazistorrent.app.engine.model.TorrentItem
import org.mazistorrent.app.engine.model.TorrentStatus
import org.mazistorrent.app.engine.model.TrackerInfo
import org.mazistorrent.app.engine.model.TrackerStatus
import org.mazistorrent.app.storage.StorageManager
import java.io.File

class TorrentEngine private constructor(private val context: Context) {

    private val storageManager = StorageManager(context)
    private val sessionManager = SessionManager()
    private val scope = CoroutineScope(Dispatchers.IO + Job())
    private var statsLoopJob: Job? = null

    private val _torrents = MutableStateFlow<List<TorrentItem>>(emptyList())
    val torrents: StateFlow<List<TorrentItem>> = _torrents.asStateFlow()

    private val _sessionStats = MutableStateFlow(SessionStats())
    val sessionStats: StateFlow<SessionStats> = _sessionStats.asStateFlow()

    private val _settings = MutableStateFlow(AppSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    // Sequential tracking
    private val sequentialMap = mutableMapOf<String, Boolean>()
    private val firstLastMap = mutableMapOf<String, Boolean>()
    private val savePathMap = mutableMapOf<String, String>()

    companion object {
        private const val TAG = "TorrentEngine"

        @Volatile
        private var instance: TorrentEngine? = null

        fun getInstance(context: Context): TorrentEngine {
            return instance ?: synchronized(this) {
                instance ?: TorrentEngine(context.applicationContext).also { instance = it }
            }
        }
    }

    /**
     * Initializes the libtorrent engine and background listener loop.
     */
    fun start() {
        if (sessionManager.isRunning) return

        try {
            val sp = SettingsPack()
            sp.setBoolean(settings_pack.bool_types.enable_dht.swigValue(), _settings.value.enableDht)
            sp.setBoolean(settings_pack.bool_types.enable_lsd.swigValue(), _settings.value.enableLsd)
            sp.setBoolean(settings_pack.bool_types.enable_incoming_utp.swigValue(), _settings.value.enableUtp)
            sp.setBoolean(settings_pack.bool_types.enable_outgoing_utp.swigValue(), _settings.value.enableUtp)
            sp.setBoolean(settings_pack.bool_types.enable_incoming_tcp.swigValue(), true)
            sp.setBoolean(settings_pack.bool_types.enable_outgoing_tcp.swigValue(), true)
            sp.setDhtBootstrapNodes(MagnetSupport.DHT_BOOTSTRAP_NODES)
            sp.listenInterfaces(MagnetSupport.listenInterfaces(_settings.value.listenPort))

            val params = SessionParams(sp)
            sessionManager.start(params)
            if (_settings.value.enableDht) {
                sessionManager.startDht()
            }

            sessionManager.addListener(object : AlertListener {
                override fun types(): IntArray? = null

                override fun alert(alert: Alert<*>) {
                    when (alert.type()) {
                        AlertType.TORRENT_FINISHED -> {
                            val tf = alert as? TorrentFinishedAlert
                            tf?.handle()?.let { onTorrentFinished(it) }
                        }
                        AlertType.PIECE_FINISHED -> {
                            val pf = alert as? PieceFinishedAlert
                            pf?.handle()?.let { handleSequential(it) }
                        }
                        AlertType.METADATA_RECEIVED -> {
                            val md = alert as? MetadataReceivedAlert
                            md?.handle()?.let { applyFirstLastPieces(it) }
                        }
                        else -> Unit
                    }
                }
            })

            if (_settings.value.defaultSavePath.isBlank()) {
                _settings.value = _settings.value.copy(
                    defaultSavePath = storageManager.getDefaultDownloadDir().absolutePath
                )
            }
            startStatsPolling()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start torrent session", e)
        }
    }

    /**
     * Stops the libtorrent engine.
     */
    fun stop() {
        statsLoopJob?.cancel()
        if (sessionManager.isRunning) {
            sessionManager.stop()
        }
    }

    /**
     * Adds a magnet link to the download queue.
     */
    fun addMagnet(
        magnetUri: String,
        customSavePath: String? = null,
        sequential: Boolean = false,
        firstLastPieceFirst: Boolean = false,
        paused: Boolean = false
    ): String? {
        try {
            val savePath = storageManager.prepareDownloadDir(customSavePath)
            val parseEc = error_code()
            val params = libtorrent.parse_magnet_uri(magnetUri.trim(), parseEc)
            if (parseEc.failed()) {
                Log.e(TAG, "Magnet parse failed: ${parseEc.message()}")
                return null
            }
            params.setSave_path(savePath)

            val merged = MagnetSupport.mergeTrackers(params.getTrackers() ?: emptyList())
            val trackerVec = string_vector()
            merged.forEach { trackerVec.add(it) }
            params.setTrackers(trackerVec)

            var flags: torrent_flags_t = params.getFlags() ?: torrent_flags_t()
            flags = flags.or_(TorrentFlags.AUTO_MANAGED)
            if (paused) {
                flags = flags.or_(TorrentFlags.PAUSED)
            }
            if (sequential) {
                flags = flags.or_(TorrentFlags.SEQUENTIAL_DOWNLOAD)
            }
            params.setFlags(flags)

            val addEc = error_code()
            val swigHandle = sessionManager.swig().add_torrent(params, addEc)
            if (addEc.failed() || swigHandle == null || !swigHandle.is_valid()) {
                Log.e(TAG, "add_torrent failed: ${addEc.message()}")
                return null
            }
            val handle = TorrentHandle(swigHandle)
            val id = handle.infoHash().toHex()
            sequentialMap[id] = sequential
            firstLastMap[id] = firstLastPieceFirst
            savePathMap[id] = savePath
            refreshTorrents()
            return id
        } catch (e: Exception) {
            Log.e(TAG, "addMagnet crashed", e)
        }
        return null
    }

    /**
     * Adds a .torrent file bytes to the download queue.
     */
    fun addTorrentFile(
        torrentBytes: ByteArray,
        customSavePath: String? = null,
        priorities: List<Priority>? = null,
        sequential: Boolean = false,
        firstLastPieceFirst: Boolean = false,
        paused: Boolean = false
    ): String? {
        try {
            val savePath = storageManager.prepareDownloadDir(customSavePath)
            val ti = TorrentInfo(torrentBytes)
            val params = org.libtorrent4j.swig.add_torrent_params()
            params.setSave_path(savePath)
            params.set_ti(ti.swig())

            val merged = MagnetSupport.mergeTrackers(emptyList())
            val trackerVec = string_vector()
            merged.forEach { trackerVec.add(it) }
            params.setTrackers(trackerVec)

            var flags = torrent_flags_t()
            flags = flags.or_(TorrentFlags.AUTO_MANAGED)
            if (paused) flags = flags.or_(TorrentFlags.PAUSED)
            if (sequential) flags = flags.or_(TorrentFlags.SEQUENTIAL_DOWNLOAD)
            params.setFlags(flags)

            val addEc = error_code()
            val swigHandle = sessionManager.swig().add_torrent(params, addEc)
            if (addEc.failed() || swigHandle == null || !swigHandle.is_valid()) {
                Log.e(TAG, "add torrent file failed: ${addEc.message()}")
                return null
            }
            val handle = TorrentHandle(swigHandle)
            val id = handle.infoHash().toHex()
            sequentialMap[id] = sequential
            firstLastMap[id] = firstLastPieceFirst
            savePathMap[id] = savePath
            if (priorities != null) {
                priorities.forEachIndexed { index, priority ->
                    handle.filePriority(index, mapToLtPriority(priority))
                }
            }
            applyFirstLastPieces(handle)
            refreshTorrents()
            return id
        } catch (e: Exception) {
            Log.e(TAG, "addTorrentFile crashed", e)
        }
        return null
    }

    fun pauseTorrent(id: String) {
        findHandle(id)?.pause()
        refreshTorrents()
    }

    fun resumeTorrent(id: String) {
        findHandle(id)?.resume()
        refreshTorrents()
    }

    fun pauseAll() {
        sessionManager.pause()
        getAllHandles().forEach { it.pause() }
        refreshTorrents()
    }

    fun resumeAll() {
        sessionManager.resume()
        getAllHandles().forEach { it.resume() }
        refreshTorrents()
    }

    fun removeTorrent(id: String, deleteFiles: Boolean = false) {
        val handle = findHandle(id) ?: return
        if (deleteFiles) {
            sessionManager.remove(handle, session_handle.delete_files)
        } else {
            sessionManager.remove(handle)
        }
        sequentialMap.remove(id)
        firstLastMap.remove(id)
        savePathMap.remove(id)
        refreshTorrents()
    }

    fun forceRecheck(id: String) {
        findHandle(id)?.forceRecheck()
    }

    fun forceReannounce(id: String) {
        findHandle(id)?.forceReannounce(0, "", TorrentHandle.IGNORE_MIN_INTERVAL)
    }

    fun setSequential(id: String, sequential: Boolean) {
        sequentialMap[id] = sequential
        val handle = findHandle(id) ?: return
        if (sequential) {
            handle.setFlags(TorrentFlags.SEQUENTIAL_DOWNLOAD)
        } else {
            handle.unsetFlags(TorrentFlags.SEQUENTIAL_DOWNLOAD)
        }
        refreshTorrents()
    }

    fun addTracker(id: String, trackerUrl: String) {
        val handle = findHandle(id) ?: return
        handle.addTracker(AnnounceEntry(trackerUrl))
    }

    fun setFilePriority(id: String, fileIndex: Int, priority: Priority) {
        val handle = findHandle(id) ?: return
        handle.filePriority(fileIndex, mapToLtPriority(priority))
    }

    fun getTrackers(id: String): List<TrackerInfo> {
        val handle = findHandle(id) ?: return emptyList()
        return try {
            handle.trackers().map { entry ->
                val endpoint = entry.endpoints().firstOrNull()
                val infohash = endpoint?.infohashV1()
                val isWorking = infohash?.isWorking ?: false
                TrackerInfo(
                    url = entry.url(),
                    tier = entry.tier(),
                    status = if (isWorking) TrackerStatus.WORKING else TrackerStatus.ERROR,
                    message = infohash?.message() ?: "",
                    seeds = -1,
                    peers = -1,
                    downloadCount = -1,
                    nextAnnounceSeconds = -1
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun getPeers(id: String): List<PeerInfo> {
        val handle = findHandle(id) ?: return emptyList()
        return try {
            handle.peerInfo().map { p ->
                val clientName = p.client() ?: "Unknown"
                PeerInfo(
                    ip = p.ip(),
                    port = 0,
                    client = clientName,
                    flags = p.flags().toString(),
                    downloadRate = p.downSpeed().toLong(),
                    uploadRate = p.upSpeed().toLong(),
                    progress = p.progress()
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun getFiles(id: String): List<FileItem> {
        val handle = findHandle(id) ?: return emptyList()
        val ti = handle.torrentFile() ?: return emptyList()
        val files = ti.files()
        val count = files.numFiles()
        val priorities = handle.filePriorities()

        val list = mutableListOf<FileItem>()
        for (i in 0 until count) {
            val size = files.fileSize(i)
            val path = files.filePath(i)
            val name = files.fileName(i)
            val pValue = if (i < priorities.size) priorities[i].swig() else 4
            val priority = Priority.fromValue(pValue.toInt())
            val downloaded = (size * handle.status().progress()).toLong()
            val fileProgress = if (size > 0) (downloaded.toFloat() / size).coerceIn(0f, 1f) else 1f

            list.add(
                FileItem(
                    index = i,
                    path = path,
                    name = name,
                    sizeBytes = size,
                    downloadedBytes = downloaded,
                    priority = priority,
                    progress = fileProgress
                )
            )
        }
        return list
    }

    fun getCompletedFiles(id: String): List<File> {
        val handle = findHandle(id) ?: return emptyList()
        val ti = handle.torrentFile() ?: return emptyList()
        val root = File(savePathMap[id] ?: storageManager.getDefaultDownloadDir().absolutePath)
        val files = ti.files()
        val result = mutableListOf<File>()
        for (i in 0 until files.numFiles()) {
            val candidate = File(root, files.filePath(i))
            if (candidate.isFile) {
                result.add(candidate)
            }
        }
        if (result.isEmpty() && root.isFile) {
            result.add(root)
        }
        return result
    }

    fun getPieces(id: String): BooleanArray {
        val handle = findHandle(id) ?: return BooleanArray(0)
        val status = handle.status()
        val count = status.numPieces()
        val pieces = status.pieces()
        if (pieces == null || count <= 0) return BooleanArray(0)

        val result = BooleanArray(count)
        for (i in 0 until count) {
            result[i] = pieces.getBit(i)
        }
        return result
    }

    fun updateSettings(newSettings: AppSettings) {
        _settings.value = newSettings
        try {
            val sp = sessionManager.settings() ?: SettingsPack()
            val dlLimit = (newSettings.maxDownloadSpeedKbps * 1024).toInt()
            val ulLimit = (newSettings.maxUploadSpeedKbps * 1024).toInt()
            sp.setInteger(settings_pack.int_types.download_rate_limit.swigValue(), dlLimit)
            sp.setInteger(settings_pack.int_types.upload_rate_limit.swigValue(), ulLimit)
            sp.setInteger(settings_pack.int_types.active_downloads.swigValue(), newSettings.maxActiveDownloads)
            sp.setInteger(settings_pack.int_types.active_limit.swigValue(), newSettings.maxActiveTorrents)
            sessionManager.applySettings(sp)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun findHandle(id: String): TorrentHandle? {
        val hash = try {
            Sha1Hash.parseHex(id)
        } catch (e: Exception) {
            return null
        }
        return sessionManager.find(hash)
    }

    private fun getAllHandles(): List<TorrentHandle> {
        return try {
            val vector = sessionManager.swig().get_torrents()
            val size = vector.size
            val list = mutableListOf<TorrentHandle>()
            for (i in 0 until size) {
                list.add(TorrentHandle(vector.get(i)))
            }
            list
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun startStatsPolling() {
        statsLoopJob?.cancel()
        statsLoopJob = scope.launch {
            while (isActive) {
                try {
                    refreshTorrents()
                    refreshSessionStats()
                } catch (e: Exception) {
                    e.printStackTrace()
                }
                delay(1000)
            }
        }
    }

    private fun refreshTorrents() {
        val handles = getAllHandles()
        val items = handles.mapNotNull { handle ->
            try {
                val status = handle.status()
                val id = handle.infoHash().toHex()
                val hasMetadata = status.hasMetadata()
                val name = status.name().ifBlank { "Fetching metadata..." }
                val torrentState = mapStatus(handle, status)
                val err = status.errorCode()?.message?.takeIf { it.isNotBlank() }
                val statusText = when {
                    !hasMetadata || status.state() == LtStatus.State.DOWNLOADING_METADATA -> "Fetching metadata..."
                    !err.isNullOrBlank() -> err
                    else -> torrentState.displayName
                }
                val progress = status.progress().coerceIn(0f, 1f)
                val dlSpeed = status.downloadRate().toLong()
                val ulSpeed = status.uploadRate().toLong()
                val totalSize = status.totalWanted()
                val downloaded = status.totalWantedDone()
                val uploaded = status.allTimeUpload()
                val isSeq = sequentialMap[id] ?: false
                val firstLast = firstLastMap[id] ?: false

                val eta = if (dlSpeed > 0 && totalSize > downloaded) {
                    (totalSize - downloaded) / dlSpeed
                } else {
                    -1L
                }

                val ratio = if (downloaded > 0) uploaded.toFloat() / downloaded else 0f

                val ti = handle.torrentFile()
                val pieceCount = ti?.numPieces() ?: status.numPieces()
                val pieceSize = ti?.pieceLength()?.toLong() ?: 0L
                val piecesBitfield = status.pieces()
                val completedPieces = piecesBitfield?.count() ?: (progress * pieceCount).toInt()

                TorrentItem(
                    id = id,
                    name = name,
                    progress = progress,
                    status = torrentState,
                    downloadSpeed = dlSpeed,
                    uploadSpeed = ulSpeed,
                    totalSize = totalSize,
                    downloadedBytes = downloaded,
                    uploadedBytes = uploaded,
                    etaSeconds = eta,
                    shareRatio = ratio,
                    seedsConnected = status.numSeeds(),
                    seedsTotal = status.numComplete(),
                    peersConnected = status.numPeers(),
                    peersTotal = status.numIncomplete(),
                    savePath = savePathMap[id] ?: storageManager.getDefaultDownloadDir().absolutePath,
                    isSequential = isSeq,
                    firstLastPieceFirst = firstLast,
                    pieceSize = pieceSize,
                    pieceCount = pieceCount,
                    completedPieces = completedPieces,
                    creationDateSeconds = ti?.creationDate() ?: 0L,
                    comment = ti?.comment() ?: "",
                    activeTimeSeconds = 0L,
                    finishedTimeSeconds = status.finishedDuration(),
                    errorMessage = err,
                    statusText = statusText,
                    hasMetadata = hasMetadata
                )
            } catch (e: Exception) {
                null
            }
        }
        _torrents.value = items
    }

    private fun refreshSessionStats() {
        val stats = sessionManager.stats()
        _sessionStats.value = SessionStats(
            downloadRate = stats.downloadRate().toLong(),
            uploadRate = stats.uploadRate().toLong(),
            totalDownloaded = stats.totalDownload(),
            totalUploaded = stats.totalUpload(),
            dhtNodes = sessionManager.dhtNodes(),
            isRunning = sessionManager.isRunning
        )
    }

    private fun mapStatus(handle: TorrentHandle, status: LtStatus): TorrentStatus {
        val state = status.state()
        val isPaused = handle.flags.and_(TorrentFlags.PAUSED).non_zero()
        return when {
            isPaused -> TorrentStatus.PAUSED
            state == LtStatus.State.CHECKING_FILES || state == LtStatus.State.CHECKING_RESUME_DATA -> TorrentStatus.CHECKING
            state == LtStatus.State.DOWNLOADING || state == LtStatus.State.DOWNLOADING_METADATA -> TorrentStatus.DOWNLOADING
            state == LtStatus.State.SEEDING || state == LtStatus.State.FINISHED -> {
                if (status.isFinished) TorrentStatus.COMPLETED else TorrentStatus.SEEDING
            }
            else -> TorrentStatus.INACTIVE
        }
    }

    private fun mapToLtPriority(priority: Priority): LtPriority {
        return when (priority) {
            Priority.DO_NOT_DOWNLOAD -> LtPriority.IGNORE
            Priority.LOW -> LtPriority.LOW
            Priority.NORMAL -> LtPriority.DEFAULT
            Priority.HIGH -> LtPriority.TOP_PRIORITY
        }
    }

    private fun onTorrentFinished(handle: TorrentHandle) {
        val ratioCap = _settings.value.seedUntilRatio
        if (ratioCap > 0f) {
            val status = handle.status()
            val downloaded = status.totalWantedDone()
            val uploaded = status.allTimeUpload()
            val ratio = if (downloaded > 0) uploaded.toFloat() / downloaded else 0f
            if (ratio >= ratioCap) {
                handle.pause()
            }
        }
    }

    private fun handleSequential(handle: TorrentHandle) {
        val id = handle.infoHash().toHex()
        if (sequentialMap[id] == true) {
            handle.setFlags(TorrentFlags.SEQUENTIAL_DOWNLOAD)
        }
    }

    private fun applyFirstLastPieces(handle: TorrentHandle) {
        val id = handle.infoHash().toHex()
        if (firstLastMap[id] != true) return
        val ti = handle.torrentFile() ?: return
        val count = ti.numPieces()
        if (count <= 0) return
        handle.piecePriority(0, LtPriority.TOP_PRIORITY)
        handle.setPieceDeadline(0, 0)
        if (count > 1) {
            handle.piecePriority(count - 1, LtPriority.TOP_PRIORITY)
            handle.setPieceDeadline(count - 1, 0)
        }
    }
}
