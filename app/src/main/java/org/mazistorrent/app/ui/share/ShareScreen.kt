package org.mazistorrent.app.ui.share

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.mazistorrent.app.share.ShareManager
import org.mazistorrent.app.share.model.ShareCategory
import org.mazistorrent.app.share.model.ShareDevice
import org.mazistorrent.app.share.model.ShareTransfer
import org.mazistorrent.app.share.model.ShareTransferStatus
import org.mazistorrent.app.share.model.ShareableItem
import org.mazistorrent.app.ui.theme.CardBackground
import org.mazistorrent.app.ui.theme.StatusDownloading
import org.mazistorrent.app.ui.theme.StatusError
import org.mazistorrent.app.ui.theme.StatusSeeding
import org.mazistorrent.app.ui.theme.TextMuted
import org.mazistorrent.app.ui.theme.TextPrimary
import org.mazistorrent.app.ui.theme.TextSecondary
import org.mazistorrent.app.util.Formatters
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareScreen(
    shareManager: ShareManager,
    queuedTorrentId: String? = null,
    onQueuedConsumed: () -> Unit = {}
) {
    val context = LocalContext.current
    val devices by shareManager.devices.collectAsState()
    val transfers by shareManager.transfers.collectAsState()
    val localEndpoint by shareManager.localEndpoint.collectAsState()
    var sendMode by remember { mutableStateOf(true) }
    var category by remember { mutableStateOf(ShareCategory.TORRENTS) }
    var selectedDeviceId by remember { mutableStateOf<String?>(null) }
    var manualIp by remember { mutableStateOf("") }

    val selectedDevice = devices.firstOrNull { it.id == selectedDeviceId } ?: shareManager.preferredDesktop()
    val completedTorrents = shareManager.completedTorrents()
    val installedApps = rememberInstalledApps()

    val openDoc = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val device = selectedDevice ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        val (name, size) = queryNameAndSize(context, uri)
        shareManager.sendContentUri(uri, device, name, size)
    }
    val openMedia = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        val device = selectedDevice ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        val (name, size) = queryNameAndSize(context, uri)
        shareManager.sendContentUri(uri, device, name, size)
    }

    androidx.compose.runtime.LaunchedEffect(queuedTorrentId, selectedDevice) {
        val id = queuedTorrentId ?: return@LaunchedEffect
        val device = selectedDevice ?: return@LaunchedEffect
        shareManager.sendTorrentToDesktop(id, device)
        onQueuedConsumed()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("MazisShare", fontWeight = FontWeight.Bold, fontSize = 19.sp)
                        Text("This device · $localEndpoint", fontSize = 12.sp, color = TextSecondary)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = sendMode,
                        onClick = { sendMode = true },
                        shape = SegmentedButtonDefaults.itemShape(0, 2)
                    ) { Text("Send") }
                    SegmentedButton(
                        selected = !sendMode,
                        onClick = { sendMode = false },
                        shape = SegmentedButtonDefaults.itemShape(1, 2)
                    ) { Text("Receive") }
                }
            }

            item {
                Text("Nearby Devices", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                if (devices.isEmpty()) {
                    Text(
                        "Looking for MazisShare Desktop on this Wi-Fi. On the emulator, start the Linux app and keep ADB reverse on ports 7420/7421.",
                        color = TextMuted,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }

            items(devices, key = { it.id }) { device ->
                DeviceCard(
                    device = device,
                    selected = device.id == selectedDevice?.id,
                    onClick = { selectedDeviceId = device.id }
                )
            }

            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = manualIp,
                        onValueChange = { manualIp = it },
                        label = { Text("Manual IP") },
                        placeholder = { Text("10.0.2.2") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(onClick = {
                        shareManager.addManualDevice(manualIp)
                        manualIp = ""
                    }) { Text("Add") }
                }
            }

            if (sendMode) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ShareCategory.entries.forEach { cat ->
                            FilterChip(
                                selected = category == cat,
                                onClick = { category = cat },
                                label = { Text(cat.displayName, fontSize = 12.sp) }
                            )
                        }
                    }
                }
                when (category) {
                    ShareCategory.TORRENTS -> {
                        if (completedTorrents.isEmpty()) {
                            item {
                                Text("Completed torrents will appear here for one-tap send.", color = TextMuted)
                            }
                        }
                        items(completedTorrents, key = { it.id }) { item ->
                            ShareableRow(item) {
                                selectedDevice?.let { shareManager.sendTorrentToDesktop(item.id, it) }
                            }
                        }
                    }
                    ShareCategory.FILES -> item {
                        PickerButton("Choose files", Icons.Default.Folder) {
                            openDoc.launch(arrayOf("*/*"))
                        }
                    }
                    ShareCategory.MEDIA -> item {
                        PickerButton("Choose photos or videos", Icons.Default.Photo) {
                            openMedia.launch("*/*")
                        }
                    }
                    ShareCategory.APKS -> {
                        items(installedApps, key = { it.id }) { item ->
                            ShareableRow(item) {
                                val device = selectedDevice ?: return@ShareableRow
                                shareManager.sendFile(File(item.path), device)
                            }
                        }
                    }
                }
            } else {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = CardBackground), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text("Receive mode", fontWeight = FontWeight.Bold, color = TextPrimary)
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                "Inbox: ${shareManager.let { org.mazistorrent.app.storage.StorageManager(context).getShareInboxDir().absolutePath }}",
                                color = TextSecondary,
                                fontSize = 12.sp
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                "Files sent from Linux Desktop are pulled automatically. Drop files on the desktop app, then keep this tab open.",
                                color = TextMuted,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }

            item { Text("Transfers", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) }
            if (transfers.isEmpty()) {
                item { Text("No transfers yet.", color = TextMuted) }
            }
            items(transfers, key = { it.id }) { transfer ->
                TransferRow(
                    transfer,
                    onCancel = { shareManager.cancel(transfer.id) },
                    onOpen = { shareManager.openTransfer(transfer) }
                )
            }
        }
    }
}

@Composable
private fun DeviceCard(device: ShareDevice, selected: Boolean, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else CardBackground
        ),
        shape = RoundedCornerShape(10.dp)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Computer, contentDescription = null, tint = StatusDownloading)
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(device.name, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                Text("${device.ip}:${device.port}", fontSize = 12.sp, color = TextSecondary)
            }
            if (selected) Text("Selected", color = StatusSeeding, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun ShareableRow(item: ShareableItem, onSend: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = CardBackground)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(item.name, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                Text(Formatters.formatBytes(item.sizeBytes), fontSize = 12.sp, color = TextMuted)
            }
            TextButton(onClick = onSend) {
                Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Send")
            }
        }
    }
}

@Composable
private fun PickerButton(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Icon(icon, contentDescription = null)
        Spacer(modifier = Modifier.width(8.dp))
        Text(label)
    }
}

@Composable
private fun TransferRow(transfer: ShareTransfer, onCancel: () -> Unit, onOpen: () -> Unit) {
    val color = when (transfer.status) {
        ShareTransferStatus.COMPLETED -> StatusSeeding
        ShareTransferStatus.FAILED, ShareTransferStatus.CANCELLED -> StatusError
        else -> StatusDownloading
    }
    val progress = if (transfer.fileSize > 0) {
        (transfer.bytesTransferred.toFloat() / transfer.fileSize).coerceIn(0f, 1f)
    } else 0f
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = CardBackground)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (transfer.isIncoming) Icons.Default.Smartphone else Icons.Default.Send,
                    contentDescription = null,
                    tint = color
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(transfer.fileName, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${transfer.status.name.lowercase()} · ${Formatters.formatSpeed(transfer.speedBytesPerSec)} · ${transfer.remoteName}",
                        fontSize = 12.sp,
                        color = TextMuted
                    )
                }
                if (transfer.status == ShareTransferStatus.TRANSFERRING) {
                    TextButton(onClick = onCancel) { Text("Cancel") }
                } else if (transfer.status == ShareTransferStatus.COMPLETED &&
                    (!transfer.localPath.isNullOrBlank() || !transfer.localUri.isNullOrBlank())
                ) {
                    TextButton(onClick = onOpen) { Text("Open") }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            if (!transfer.error.isNullOrBlank()) {
                Text(transfer.error, color = StatusError, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun rememberInstalledApps(): List<ShareableItem> {
    val context = LocalContext.current
    return remember {
        val pm = context.packageManager
        val launch = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        pm.queryIntentActivities(launch, 0).mapNotNull { resolve ->
            val appInfo: ApplicationInfo = resolve.activityInfo.applicationInfo
            val apk = File(appInfo.sourceDir ?: return@mapNotNull null)
            if (!apk.isFile) return@mapNotNull null
            ShareableItem(
                id = appInfo.packageName,
                name = resolve.loadLabel(pm).toString(),
                path = apk.absolutePath,
                sizeBytes = apk.length(),
                category = ShareCategory.APKS
            )
        }.distinctBy { it.id }.sortedBy { it.name.lowercase() }
    }
}

private fun queryNameAndSize(context: android.content.Context, uri: Uri): Pair<String, Long> {
    var name = "file.bin"
    var size = -1L
    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
        if (cursor.moveToFirst()) {
            if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: name
            if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
        }
    }
    return name to size
}
