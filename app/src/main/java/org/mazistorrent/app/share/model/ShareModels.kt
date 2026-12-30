package org.mazistorrent.app.share.model

enum class ShareCategory(val displayName: String) {
    TORRENTS("Torrents"),
    FILES("Files"),
    MEDIA("Photos / Videos"),
    APKS("Apps")
}

enum class ShareOsType {
    DESKTOP,
    MOBILE,
    UNKNOWN
}

enum class ShareTransferStatus {
    QUEUED,
    TRANSFERRING,
    COMPLETED,
    FAILED,
    CANCELLED
}

data class ShareDevice(
    val id: String,
    val name: String,
    val ip: String,
    val port: Int,
    val recvPort: Int = port,
    val osType: ShareOsType = ShareOsType.DESKTOP,
    val lastSeenMillis: Long = System.currentTimeMillis()
)

data class ShareTransfer(
    val id: String,
    val fileName: String,
    val fileSize: Long,
    val bytesTransferred: Long = 0,
    val speedBytesPerSec: Long = 0,
    val isIncoming: Boolean,
    val status: ShareTransferStatus = ShareTransferStatus.QUEUED,
    val remoteName: String = "",
    val error: String? = null,
    val localPath: String? = null,
    val localUri: String? = null
)

data class ShareableItem(
    val id: String,
    val name: String,
    val path: String,
    val sizeBytes: Long,
    val category: ShareCategory
)
