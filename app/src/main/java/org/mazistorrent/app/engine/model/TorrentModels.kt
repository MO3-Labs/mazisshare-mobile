package org.mazistorrent.app.engine.model

/**
 * High-level status of a torrent, matching qBittorrent categories.
 */
enum class TorrentStatus(val displayName: String) {
    ALL("All"),
    DOWNLOADING("Downloading"),
    SEEDING("Seeding"),
    COMPLETED("Completed"),
    PAUSED("Paused"),
    ACTIVE("Active"),
    INACTIVE("Inactive"),
    CHECKING("Checking"),
    ERROR("Error")
}

/**
 * File priority levels, matching qBittorrent piece/file priorities.
 */
enum class Priority(val value: Int, val displayName: String) {
    DO_NOT_DOWNLOAD(0, "Do Not Download"),
    LOW(1, "Low Priority"),
    NORMAL(4, "Normal Priority"),
    HIGH(7, "High Priority");

    companion object {
        fun fromValue(value: Int): Priority = when {
            value <= 0 -> DO_NOT_DOWNLOAD
            value in 1..3 -> LOW
            value in 4..6 -> NORMAL
            else -> HIGH
        }
    }
}

/**
 * Tracker status matching qBittorrent tracker states.
 */
enum class TrackerStatus(val displayName: String) {
    WORKING("Working"),
    UPDATING("Updating"),
    NOT_CONTACTED("Not Contacted"),
    ERROR("Error")
}

/**
 * Represents a single torrent item in the transfer list.
 */
data class TorrentItem(
    val id: String, // info-hash hex string
    val name: String,
    val progress: Float, // 0.0 to 1.0
    val status: TorrentStatus,
    val downloadSpeed: Long, // bytes/sec
    val uploadSpeed: Long, // bytes/sec
    val totalSize: Long, // bytes
    val downloadedBytes: Long,
    val uploadedBytes: Long,
    val etaSeconds: Long, // -1 if unknown / inactive
    val shareRatio: Float,
    val seedsConnected: Int,
    val seedsTotal: Int,
    val peersConnected: Int,
    val peersTotal: Int,
    val savePath: String,
    val isSequential: Boolean = false,
    val firstLastPieceFirst: Boolean = false,
    val pieceSize: Long = 0,
    val pieceCount: Int = 0,
    val completedPieces: Int = 0,
    val creationDateSeconds: Long = 0,
    val comment: String = "",
    val activeTimeSeconds: Long = 0,
    val finishedTimeSeconds: Long = 0,
    val errorMessage: String? = null,
    val statusText: String = "",
    val hasMetadata: Boolean = true
)

/**
 * Represents a file inside a multi-file torrent.
 */
data class FileItem(
    val index: Int,
    val path: String,
    val name: String,
    val sizeBytes: Long,
    val downloadedBytes: Long,
    val priority: Priority,
    val progress: Float // 0.0 to 1.0
)

/**
 * Represents a tracker associated with a torrent.
 */
data class TrackerInfo(
    val url: String,
    val tier: Int,
    val status: TrackerStatus,
    val message: String = "",
    val seeds: Int = -1,
    val peers: Int = -1,
    val downloadCount: Int = -1,
    val nextAnnounceSeconds: Long = -1
)

/**
 * Represents a connected peer in the swarm.
 */
data class PeerInfo(
    val ip: String,
    val port: Int,
    val client: String, // e.g. "qBittorrent 4.6.5", "Transmission 4.0.3"
    val flags: String, // e.g. "D U O I"
    val downloadRate: Long, // bytes/sec
    val uploadRate: Long, // bytes/sec
    val progress: Float, // peer's torrent progress 0.0 to 1.0
    val connectionType: String = "uTP" // uTP or TCP
)

/**
 * Global session transfer rate statistics and DHT status.
 */
data class SessionStats(
    val downloadRate: Long = 0, // bytes/sec
    val uploadRate: Long = 0, // bytes/sec
    val totalDownloaded: Long = 0,
    val totalUploaded: Long = 0,
    val dhtNodes: Long = 0,
    val isRunning: Boolean = false
)

/**
 * Application settings for bandwidth, networking, power, and storage.
 */
data class AppSettings(
    val defaultSavePath: String = "",
    val maxDownloadSpeedKbps: Long = 0, // 0 = unlimited
    val maxUploadSpeedKbps: Long = 0, // 0 = unlimited
    val maxActiveDownloads: Int = 5,
    val maxActiveTorrents: Int = 10,
    val wifiOnly: Boolean = false,
    val chargeOnly: Boolean = false,
    val pauseOnLowBattery: Boolean = true,
    val lowBatteryThreshold: Int = 20, // percentage
    val enableDht: Boolean = true,
    val enablePex: Boolean = true,
    val enableLsd: Boolean = true,
    val enableUtp: Boolean = true,
    val listenPort: Int = 6881,
    val seedUntilRatio: Float = -1f, // -1 = unlimited
    val sequentialDownloadDefault: Boolean = false
)
