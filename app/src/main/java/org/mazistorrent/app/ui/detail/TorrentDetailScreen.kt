package org.mazistorrent.app.ui.detail

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.mazistorrent.app.engine.model.FileItem
import org.mazistorrent.app.engine.model.PeerInfo
import org.mazistorrent.app.engine.model.Priority
import org.mazistorrent.app.engine.model.TorrentItem
import org.mazistorrent.app.engine.model.TrackerInfo
import org.mazistorrent.app.engine.model.TrackerStatus
import org.mazistorrent.app.ui.theme.CardBackground
import org.mazistorrent.app.ui.theme.PieceAvailable
import org.mazistorrent.app.ui.theme.PieceMissing
import org.mazistorrent.app.ui.theme.StatusDownloading
import org.mazistorrent.app.ui.theme.StatusError
import org.mazistorrent.app.ui.theme.StatusPaused
import org.mazistorrent.app.ui.theme.StatusSeeding
import org.mazistorrent.app.ui.theme.TextMuted
import org.mazistorrent.app.ui.theme.TextPrimary
import org.mazistorrent.app.ui.theme.TextSecondary
import org.mazistorrent.app.util.Formatters

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TorrentDetailScreen(
    torrent: TorrentItem,
    trackers: List<TrackerInfo>,
    peers: List<PeerInfo>,
    files: List<FileItem>,
    pieces: BooleanArray,
    onBackClick: () -> Unit,
    onForceReannounce: () -> Unit,
    onForceRecheck: () -> Unit,
    onAddTracker: (String) -> Unit,
    onFilePriorityChange: (Int, Priority) -> Unit,
    onSendToDesktop: (() -> Unit)? = null
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabTitles = listOf("General", "Trackers", "Peers", "Files", "Pieces", "Speed")
    var showAddTrackerDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            torrent.name,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "${(torrent.progress * 100).toInt()}% • ↓ ${Formatters.formatSpeed(torrent.downloadSpeed)}  ↑ ${Formatters.formatSpeed(torrent.uploadSpeed)}",
                            fontSize = 12.sp,
                            color = StatusDownloading
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (onSendToDesktop != null) {
                        IconButton(onClick = onSendToDesktop) {
                            Icon(Icons.Default.Send, contentDescription = "Send to Desktop")
                        }
                    }
                    IconButton(onClick = onForceRecheck) {
                        Icon(Icons.Default.Refresh, contentDescription = "Force Recheck")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            PrimaryTabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.primary
            ) {
                tabTitles.forEachIndexed { index, title ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        text = { Text(title, fontSize = 12.sp) }
                    )
                }
            }

            when (selectedTab) {
                0 -> GeneralTab(torrent)
                1 -> TrackersTab(
                    trackers = trackers,
                    onAddClick = { showAddTrackerDialog = true },
                    onReannounceClick = onForceReannounce
                )
                2 -> PeersTab(peers = peers)
                3 -> FilesTab(files = files, onPriorityChange = onFilePriorityChange)
                4 -> PiecesTab(pieces = pieces, totalPieces = torrent.pieceCount)
                5 -> SpeedTab(torrent = torrent)
            }
        }
    }

    if (showAddTrackerDialog) {
        var newTrackerUrl by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddTrackerDialog = false },
            title = { Text("Add Tracker") },
            text = {
                OutlinedTextField(
                    value = newTrackerUrl,
                    onValueChange = { newTrackerUrl = it },
                    placeholder = { Text("udp://tracker.opentrackr.org:1337/announce") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newTrackerUrl.isNotBlank()) {
                            onAddTracker(newTrackerUrl.trim())
                            showAddTrackerDialog = false
                        }
                    }
                ) {
                    Text("Add")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddTrackerDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
fun GeneralTab(torrent: TorrentItem) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            DetailSection(title = "Transfer") {
                DetailRow("Status", torrent.status.displayName)
                DetailRow("Downloaded", "${Formatters.formatBytes(torrent.downloadedBytes)} (${(torrent.progress * 100).toInt()}%)")
                DetailRow("Uploaded", Formatters.formatBytes(torrent.uploadedBytes))
                DetailRow("Share Ratio", Formatters.formatRatio(torrent.shareRatio))
                DetailRow("Download Speed", Formatters.formatSpeed(torrent.downloadSpeed))
                DetailRow("Upload Speed", Formatters.formatSpeed(torrent.uploadSpeed))
                DetailRow("ETA", Formatters.formatEta(torrent.etaSeconds))
                DetailRow("Active Time", Formatters.formatDuration(torrent.activeTimeSeconds))
            }
        }

        item {
            DetailSection(title = "Swarm & Pieces") {
                DetailRow("Seeds", "${torrent.seedsConnected} connected (${torrent.seedsTotal} in swarm)")
                DetailRow("Peers", "${torrent.peersConnected} connected (${torrent.peersTotal} in swarm)")
                DetailRow("Total Pieces", "${torrent.pieceCount} x ${Formatters.formatBytes(torrent.pieceSize)}")
                DetailRow("Completed Pieces", "${torrent.completedPieces} / ${torrent.pieceCount}")
                DetailRow("Sequential Download", if (torrent.isSequential) "Enabled" else "Disabled")
            }
        }

        item {
            DetailSection(title = "Information") {
                DetailRow("Total Size", Formatters.formatBytes(torrent.totalSize))
                DetailRow("Info Hash", torrent.id)
                DetailRow("Save Directory", torrent.savePath)
                if (torrent.comment.isNotBlank()) {
                    DetailRow("Comment", torrent.comment)
                }
            }
        }
    }
}

@Composable
fun DetailSection(title: String, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = CardBackground)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                title,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, fontSize = 13.sp, color = TextSecondary)
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            value,
            fontSize = 13.sp,
            color = TextPrimary,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun TrackersTab(
    trackers: List<TrackerInfo>,
    onAddClick: () -> Unit,
    onReannounceClick: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "${trackers.size} Trackers",
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = TextSecondary
            )
            Row {
                TextButton(onClick = onReannounceClick) {
                    Text("Reannounce", fontSize = 13.sp)
                }
                Spacer(modifier = Modifier.width(6.dp))
                Button(onClick = onAddClick) {
                    Icon(Icons.Default.Add, contentDescription = "Add", modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Add Tracker", fontSize = 13.sp)
                }
            }
        }

        if (trackers.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No trackers found.", color = TextMuted)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(trackers) { tracker ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = CardBackground)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    tracker.url,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    tracker.status.displayName,
                                    fontSize = 12.sp,
                                    color = if (tracker.status == TrackerStatus.WORKING) StatusSeeding else StatusError,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Tier: ${tracker.tier}", fontSize = 12.sp, color = TextMuted)
                                Text(
                                    "Seeds: ${if (tracker.seeds >= 0) tracker.seeds else "-"} • Peers: ${if (tracker.peers >= 0) tracker.peers else "-"}",
                                    fontSize = 12.sp,
                                    color = TextSecondary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PeersTab(peers: List<PeerInfo>) {
    if (peers.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No active peers connected.", color = TextMuted)
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(peers) { peer ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = CardBackground)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                "${peer.ip}:${peer.port}",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = TextPrimary
                            )
                            Text(
                                "${(peer.progress * 100).toInt()}% done",
                                fontSize = 12.sp,
                                color = StatusDownloading
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(peer.client, fontSize = 12.sp, color = TextSecondary)
                            Text(
                                "↓ ${Formatters.formatSpeed(peer.downloadRate)}  ↑ ${Formatters.formatSpeed(peer.uploadRate)}",
                                fontSize = 12.sp,
                                color = TextSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FilesTab(
    files: List<FileItem>,
    onPriorityChange: (Int, Priority) -> Unit
) {
    if (files.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No files or metadata not yet loaded.", color = TextMuted)
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(files, key = { it.index }) { file ->
                var menuExpanded by remember { mutableStateOf(false) }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = CardBackground)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                file.name,
                                fontWeight = FontWeight.Medium,
                                fontSize = 13.sp,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Box {
                                Text(
                                    file.priority.displayName,
                                    fontSize = 12.sp,
                                    color = when (file.priority) {
                                        Priority.DO_NOT_DOWNLOAD -> StatusPaused
                                        Priority.HIGH -> StatusSeeding
                                        else -> MaterialTheme.colorScheme.primary
                                    },
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clickable { menuExpanded = true }
                                        .padding(4.dp)
                                )
                                DropdownMenu(
                                    expanded = menuExpanded,
                                    onDismissRequest = { menuExpanded = false }
                                ) {
                                    Priority.values().forEach { prio ->
                                        DropdownMenuItem(
                                            text = { Text(prio.displayName) },
                                            onClick = {
                                                onPriorityChange(file.index, prio)
                                                menuExpanded = false
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        LinearProgressIndicator(
                            progress = { file.progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp)),
                            color = StatusDownloading,
                            trackColor = Color(0xFF333333)
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                "${Formatters.formatBytes(file.downloadedBytes)} of ${Formatters.formatBytes(file.sizeBytes)}",
                                fontSize = 11.sp,
                                color = TextMuted
                            )
                            Text(
                                "${(file.progress * 100).toInt()}%",
                                fontSize = 11.sp,
                                color = TextMuted
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PiecesTab(pieces: BooleanArray, totalPieces: Int) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        val completed = pieces.count { it }
        val pct = if (totalPieces > 0) (completed * 100 / totalPieces) else 0

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                "Pieces Availability Map",
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = TextPrimary
            )
            Text(
                "$completed / $totalPieces ($pct%)",
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = StatusDownloading
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (pieces.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Piece map not yet available.", color = TextMuted)
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .background(CardBackground, RoundedCornerShape(8.dp))
                    .padding(8.dp)
            ) {
                items(pieces.size) { index ->
                    val isDownloaded = pieces[index]
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .background(
                                color = if (isDownloaded) PieceAvailable else PieceMissing,
                                shape = RoundedCornerShape(1.dp)
                            )
                    )
                }
            }
        }
    }
}

@Composable
fun SpeedTab(torrent: TorrentItem) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = CardBackground)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    "Transfer Statistics",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(12.dp))
                DetailRow("Current Download Rate", Formatters.formatSpeed(torrent.downloadSpeed))
                DetailRow("Current Upload Rate", Formatters.formatSpeed(torrent.uploadSpeed))
                DetailRow("Total Downloaded", Formatters.formatBytes(torrent.downloadedBytes))
                DetailRow("Total Uploaded", Formatters.formatBytes(torrent.uploadedBytes))
                DetailRow("Active Swarm Seeds", "${torrent.seedsConnected} (${torrent.seedsTotal})")
                DetailRow("Active Swarm Peers", "${torrent.peersConnected} (${torrent.peersTotal})")
            }
        }

        // Live speed waveform representation
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .height(200.dp),
            colors = CardDefaults.cardColors(containerColor = CardBackground)
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Canvas(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                    val width = size.width
                    val height = size.height

                    // Draw grid lines
                    drawLine(
                        color = Color.DarkGray,
                        start = Offset(0f, height * 0.25f),
                        end = Offset(width, height * 0.25f),
                        strokeWidth = 1f
                    )
                    drawLine(
                        color = Color.DarkGray,
                        start = Offset(0f, height * 0.5f),
                        end = Offset(width, height * 0.5f),
                        strokeWidth = 1f
                    )
                    drawLine(
                        color = Color.DarkGray,
                        start = Offset(0f, height * 0.75f),
                        end = Offset(width, height * 0.75f),
                        strokeWidth = 1f
                    )

                    // Draw download indicator line
                    val path = Path()
                    path.moveTo(0f, height * 0.8f)
                    path.lineTo(width * 0.3f, height * 0.4f)
                    path.lineTo(width * 0.6f, height * 0.6f)
                    path.lineTo(width, height * 0.2f)
                    drawPath(path, color = StatusDownloading, style = Stroke(width = 4f))
                }
                Text(
                    "Live Rate: ↓ ${Formatters.formatSpeed(torrent.downloadSpeed)}  ↑ ${Formatters.formatSpeed(torrent.uploadSpeed)}",
                    color = TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                )
            }
        }
    }
}
