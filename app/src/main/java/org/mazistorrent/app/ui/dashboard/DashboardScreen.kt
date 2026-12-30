package org.mazistorrent.app.ui.dashboard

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.mazistorrent.app.engine.model.SessionStats
import org.mazistorrent.app.engine.model.TorrentItem
import org.mazistorrent.app.engine.model.TorrentStatus
import org.mazistorrent.app.ui.theme.CardBackground
import org.mazistorrent.app.ui.theme.StatusChecking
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
fun DashboardScreen(
    torrents: List<TorrentItem>,
    sessionStats: SessionStats,
    onTorrentClick: (String) -> Unit,
    onPauseClick: (String) -> Unit,
    onResumeClick: (String) -> Unit,
    onDeleteClick: (String, Boolean) -> Unit,
    onAddClick: () -> Unit,
    onSettingsClick: () -> Unit
) {
    var selectedCategory by remember { mutableStateOf(TorrentStatus.ALL) }
    var searchQuery by remember { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }
    var torrentToDelete by remember { mutableStateOf<TorrentItem?>(null) }
    var deleteFilesChecked by remember { mutableStateOf(false) }

    // Filter torrents based on category and search query
    val filteredTorrents = remember(torrents, selectedCategory, searchQuery) {
        torrents.filter { item ->
            val matchesCategory = when (selectedCategory) {
                TorrentStatus.ALL -> true
                TorrentStatus.DOWNLOADING -> item.status == TorrentStatus.DOWNLOADING
                TorrentStatus.SEEDING -> item.status == TorrentStatus.SEEDING
                TorrentStatus.COMPLETED -> item.status == TorrentStatus.COMPLETED
                TorrentStatus.PAUSED -> item.status == TorrentStatus.PAUSED
                TorrentStatus.ACTIVE -> (item.downloadSpeed > 0 || item.uploadSpeed > 0)
                TorrentStatus.INACTIVE -> (item.downloadSpeed == 0L && item.uploadSpeed == 0L)
                TorrentStatus.CHECKING -> item.status == TorrentStatus.CHECKING
                TorrentStatus.ERROR -> item.status == TorrentStatus.ERROR
            }
            val matchesSearch = searchQuery.isBlank() || item.name.contains(searchQuery, ignoreCase = true)
            matchesCategory && matchesSearch
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    if (isSearching) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Search transfers...", fontSize = 14.sp) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Column {
                            Text(
                                "MazisTorrent",
                                fontWeight = FontWeight.Bold,
                                fontSize = 19.sp,
                                color = TextPrimary
                            )
                            Text(
                                "↓ ${Formatters.formatSpeed(sessionStats.downloadRate)}  |  ↑ ${Formatters.formatSpeed(sessionStats.uploadRate)}",
                                fontSize = 12.sp,
                                color = TextSecondary
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { isSearching = !isSearching }) {
                        Icon(Icons.Default.Search, contentDescription = "Search", tint = TextPrimary)
                    }
                    IconButton(onClick = onSettingsClick) {
                        Icon(Icons.Default.Settings, contentDescription = "Settings", tint = TextPrimary)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onAddClick,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = Color.White
            ) {
                Icon(Icons.Default.Add, contentDescription = "Add Torrent")
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // qBittorrent-style category filter row
            CategoryFilterRow(
                torrents = torrents,
                selected = selectedCategory,
                onSelected = { selectedCategory = it }
            )

            if (filteredTorrents.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (torrents.isEmpty()) "No torrents yet.\nTap + to add a magnet link or .torrent file." else "No transfers match this filter.",
                        color = TextMuted,
                        fontSize = 15.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filteredTorrents, key = { it.id }) { torrent ->
                        TorrentCard(
                            torrent = torrent,
                            onClick = { onTorrentClick(torrent.id) },
                            onPauseClick = { onPauseClick(torrent.id) },
                            onResumeClick = { onResumeClick(torrent.id) },
                            onDeleteClick = { torrentToDelete = torrent }
                        )
                    }
                }
            }
        }
    }

    // Delete confirmation dialog
    torrentToDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { torrentToDelete = null },
            title = { Text("Remove Torrent") },
            text = {
                Column {
                    Text("Are you sure you want to remove \"${item.name}\" from MazisTorrent?")
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { deleteFilesChecked = !deleteFilesChecked }
                    ) {
                        Checkbox(
                            checked = deleteFilesChecked,
                            onCheckedChange = { deleteFilesChecked = it }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Also delete downloaded files from disk", color = StatusError, fontSize = 14.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteClick(item.id, deleteFilesChecked)
                        torrentToDelete = null
                        deleteFilesChecked = false
                    }
                ) {
                    Text("Remove", color = StatusError, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { torrentToDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
fun CategoryFilterRow(
    torrents: List<TorrentItem>,
    selected: TorrentStatus,
    onSelected: (TorrentStatus) -> Unit
) {
    val categories = TorrentStatus.values().filter { it != TorrentStatus.CHECKING }

    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        items(categories) { cat ->
            val count = when (cat) {
                TorrentStatus.ALL -> torrents.size
                TorrentStatus.DOWNLOADING -> torrents.count { it.status == TorrentStatus.DOWNLOADING }
                TorrentStatus.SEEDING -> torrents.count { it.status == TorrentStatus.SEEDING }
                TorrentStatus.COMPLETED -> torrents.count { it.status == TorrentStatus.COMPLETED }
                TorrentStatus.PAUSED -> torrents.count { it.status == TorrentStatus.PAUSED }
                TorrentStatus.ACTIVE -> torrents.count { it.downloadSpeed > 0 || it.uploadSpeed > 0 }
                TorrentStatus.INACTIVE -> torrents.count { it.downloadSpeed == 0L && it.uploadSpeed == 0L }
                TorrentStatus.ERROR -> torrents.count { it.status == TorrentStatus.ERROR }
                else -> 0
            }

            FilterChip(
                selected = selected == cat,
                onClick = { onSelected(cat) },
                label = {
                    Text(
                        "${cat.displayName} ($count)",
                        fontSize = 12.sp,
                        fontWeight = if (selected == cat) FontWeight.Bold else FontWeight.Normal
                    )
                }
            )
        }
    }
}

@Composable
fun TorrentCard(
    torrent: TorrentItem,
    onClick: () -> Unit,
    onPauseClick: () -> Unit,
    onResumeClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = CardBackground)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            // Header: Name & Status badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = torrent.name,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                StatusBadge(torrent.status, torrent.statusText)
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Progress bar
            LinearProgressIndicator(
                progress = { torrent.progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = when (torrent.status) {
                    TorrentStatus.SEEDING -> StatusSeeding
                    TorrentStatus.PAUSED -> StatusPaused
                    TorrentStatus.ERROR -> StatusError
                    else -> StatusDownloading
                },
                trackColor = Color(0xFF333333)
            )

            Spacer(modifier = Modifier.height(6.dp))

            // Stats row 1: Progress % & Speeds
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${(torrent.progress * 100).toInt()}% • ${Formatters.formatBytes(torrent.downloadedBytes)} of ${Formatters.formatBytes(torrent.totalSize)}",
                    fontSize = 12.sp,
                    color = TextSecondary
                )
                Text(
                    text = "↓ ${Formatters.formatSpeed(torrent.downloadSpeed)}  ↑ ${Formatters.formatSpeed(torrent.uploadSpeed)}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = StatusDownloading
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Stats row 2: ETA, Ratio, Seeds/Peers
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "ETA: ${Formatters.formatEta(torrent.etaSeconds)} • Ratio: ${Formatters.formatRatio(torrent.shareRatio)}",
                    fontSize = 11.sp,
                    color = TextMuted
                )
                Text(
                    text = "Seeds: ${torrent.seedsConnected} (${torrent.seedsTotal}) • Peers: ${torrent.peersConnected} (${torrent.peersTotal})",
                    fontSize = 11.sp,
                    color = TextMuted
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Action row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (torrent.status == TorrentStatus.PAUSED) {
                    IconButton(onClick = onResumeClick, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.PlayArrow, contentDescription = "Resume", tint = StatusSeeding)
                    }
                } else {
                    IconButton(onClick = onPauseClick, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Pause, contentDescription = "Pause", tint = StatusPaused)
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                IconButton(onClick = onClick, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Info, contentDescription = "Details", tint = MaterialTheme.colorScheme.primary)
                }
                Spacer(modifier = Modifier.width(8.dp))
                IconButton(onClick = onDeleteClick, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete", tint = StatusError)
                }
            }
        }
    }
}

@Composable
fun StatusBadge(status: TorrentStatus, label: String? = null) {
    val (bgColor, textColor) = when (status) {
        TorrentStatus.DOWNLOADING -> Pair(StatusDownloading.copy(alpha = 0.2f), StatusDownloading)
        TorrentStatus.SEEDING -> Pair(StatusSeeding.copy(alpha = 0.2f), StatusSeeding)
        TorrentStatus.COMPLETED -> Pair(StatusSeeding.copy(alpha = 0.2f), StatusSeeding)
        TorrentStatus.PAUSED -> Pair(StatusPaused.copy(alpha = 0.2f), StatusPaused)
        TorrentStatus.CHECKING -> Pair(StatusChecking.copy(alpha = 0.2f), StatusChecking)
        TorrentStatus.ERROR -> Pair(StatusError.copy(alpha = 0.2f), StatusError)
        else -> Pair(Color.DarkGray, Color.White)
    }

    Surface(
        color = bgColor,
        shape = RoundedCornerShape(4.dp)
    ) {
        Text(
            text = label?.takeIf { it.isNotBlank() } ?: status.displayName,
            color = textColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}
