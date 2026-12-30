package org.mazistorrent.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import org.mazistorrent.app.engine.TorrentEngine
import org.mazistorrent.app.engine.model.TorrentStatus
import org.mazistorrent.app.service.TorrentForegroundService
import org.mazistorrent.app.share.ShareManager
import org.mazistorrent.app.storage.StorageManager
import org.mazistorrent.app.ui.dashboard.DashboardScreen
import org.mazistorrent.app.ui.detail.TorrentDetailScreen
import org.mazistorrent.app.ui.dialogs.AddTorrentDialog
import org.mazistorrent.app.ui.settings.SettingsScreen
import org.mazistorrent.app.ui.share.ShareScreen
import org.mazistorrent.app.ui.theme.MazisTorrentTheme
import java.io.InputStream

class MainActivity : ComponentActivity() {

    private lateinit var engine: TorrentEngine
    private lateinit var shareManager: ShareManager
    private var pendingMagnetUri by mutableStateOf<String?>(null)

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        TorrentForegroundService.start(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        engine = TorrentEngine.getInstance(this)
        engine.start()
        shareManager = ShareManager.getInstance(this)
        shareManager.start()

        checkPermissionsAndStartService()
        handleIntent(intent)

        setContent {
            MazisTorrentTheme {
                MazisRoot(
                    engine = engine,
                    shareManager = shareManager,
                    pendingMagnetUri = pendingMagnetUri,
                    onPendingConsumed = { pendingMagnetUri = null },
                    storageManager = StorageManager(this),
                    onRequestAllFiles = { requestAllFilesAccess() }
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        shareManager.start()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val data: Uri? = intent?.data
        if (data != null) {
            val scheme = data.scheme
            if (scheme.equals("magnet", ignoreCase = true)) {
                pendingMagnetUri = data.toString()
            } else if (scheme.equals("content", ignoreCase = true) || scheme.equals("file", ignoreCase = true)) {
                try {
                    val inputStream: InputStream? = contentResolver.openInputStream(data)
                    val bytes = inputStream?.readBytes()
                    inputStream?.close()
                    if (bytes != null && bytes.isNotEmpty()) {
                        engine.addTorrentFile(bytes)
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
    }

    private fun checkPermissionsAndStartService() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        TorrentForegroundService.start(this)
    }

    private fun requestAllFilesAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
            try {
                val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                intent.data = Uri.parse("package:$packageName")
                startActivity(intent)
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        }
    }
}

@Composable
private fun MazisRoot(
    engine: TorrentEngine,
    shareManager: ShareManager,
    pendingMagnetUri: String?,
    onPendingConsumed: () -> Unit,
    storageManager: StorageManager,
    onRequestAllFiles: () -> Unit
) {
    val torrents by engine.torrents.collectAsState()
    val sessionStats by engine.sessionStats.collectAsState()
    val settings by engine.settings.collectAsState()
    val navController = rememberNavController()
    var showAddDialog by remember { mutableStateOf(false) }
    var dialogInitialMagnet by remember { mutableStateOf("") }
    var queuedShareTorrent by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(pendingMagnetUri) {
        pendingMagnetUri?.let { uri ->
            dialogInitialMagnet = uri
            showAddDialog = true
            onPendingConsumed()
        }
    }

    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    val showBottomBar = currentRoute in setOf("torrents", "share", "settings")

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    NavigationBarItem(
                        selected = currentRoute == "torrents",
                        onClick = { navController.navigateTab("torrents") },
                        icon = { Icon(Icons.Default.Download, contentDescription = "Torrents") },
                        label = { Text("Torrents") }
                    )
                    NavigationBarItem(
                        selected = currentRoute == "share",
                        onClick = { navController.navigateTab("share") },
                        icon = { Icon(Icons.Default.SwapHoriz, contentDescription = "Share") },
                        label = { Text("Share") }
                    )
                    NavigationBarItem(
                        selected = currentRoute == "settings",
                        onClick = { navController.navigateTab("settings") },
                        icon = { Icon(Icons.Default.Settings, contentDescription = "Settings") },
                        label = { Text("Settings") }
                    )
                }
            }
        }
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = "torrents",
            modifier = Modifier.padding(padding)
        ) {
            composable("torrents") {
                DashboardScreen(
                    torrents = torrents,
                    sessionStats = sessionStats,
                    onTorrentClick = { id -> navController.navigate("detail/$id") },
                    onPauseClick = { id -> engine.pauseTorrent(id) },
                    onResumeClick = { id -> engine.resumeTorrent(id) },
                    onDeleteClick = { id, deleteFiles -> engine.removeTorrent(id, deleteFiles) },
                    onAddClick = {
                        dialogInitialMagnet = ""
                        showAddDialog = true
                    },
                    onSettingsClick = { navController.navigateTab("settings") }
                )
            }
            composable("share") {
                ShareScreen(
                    shareManager = shareManager,
                    queuedTorrentId = queuedShareTorrent,
                    onQueuedConsumed = { queuedShareTorrent = null }
                )
            }
            composable("settings") {
                SettingsScreen(
                    currentSettings = settings.copy(
                        defaultSavePath = settings.defaultSavePath.ifBlank {
                            storageManager.getDefaultDownloadDir().absolutePath
                        }
                    ),
                    onSaveSettings = { newSettings -> engine.updateSettings(newSettings) },
                    onBackClick = { navController.navigateTab("torrents") },
                    hasAllFilesAccess = storageManager.hasAllFilesAccess(),
                    onRequestAllFilesAccess = onRequestAllFiles,
                    showBackButton = false
                )
            }
            composable("detail/{id}") { backStackEntry ->
                val id = backStackEntry.arguments?.getString("id") ?: ""
                val torrent = torrents.find { it.id == id }
                if (torrent != null) {
                    val trackers = remember(id) { engine.getTrackers(id) }
                    val peers = remember(id) { engine.getPeers(id) }
                    val files = remember(id) { engine.getFiles(id) }
                    val pieces = remember(id) { engine.getPieces(id) }
                    val canShare = torrent.status == TorrentStatus.COMPLETED ||
                        torrent.status == TorrentStatus.SEEDING ||
                        torrent.progress >= 1f
                    TorrentDetailScreen(
                        torrent = torrent,
                        trackers = trackers,
                        peers = peers,
                        files = files,
                        pieces = pieces,
                        onBackClick = { navController.popBackStack() },
                        onForceReannounce = { engine.forceReannounce(id) },
                        onForceRecheck = { engine.forceRecheck(id) },
                        onAddTracker = { url -> engine.addTracker(id, url) },
                        onFilePriorityChange = { fileIndex, prio ->
                            engine.setFilePriority(id, fileIndex, prio)
                        },
                        onSendToDesktop = if (canShare) {
                            {
                                queuedShareTorrent = id
                                navController.navigateTab("share")
                            }
                        } else null
                    )
                } else {
                    LaunchedEffect(Unit) { navController.popBackStack() }
                }
            }
        }
    }

    if (showAddDialog) {
        val defaultPath = if (settings.defaultSavePath.isNotBlank()) {
            settings.defaultSavePath
        } else {
            storageManager.getDefaultDownloadDir().absolutePath
        }
        AddTorrentDialog(
            initialMagnet = dialogInitialMagnet,
            defaultSavePath = defaultPath,
            onDismiss = { showAddDialog = false },
            onConfirm = { magnet, savePath, sequential, firstLast, paused ->
                engine.addMagnet(
                    magnetUri = magnet,
                    customSavePath = savePath,
                    sequential = sequential,
                    firstLastPieceFirst = firstLast,
                    paused = paused
                )
                showAddDialog = false
            }
        )
    }
}

private fun androidx.navigation.NavHostController.navigateTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
