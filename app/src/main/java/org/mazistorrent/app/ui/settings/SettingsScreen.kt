package org.mazistorrent.app.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Button
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.mazistorrent.app.engine.model.AppSettings
import org.mazistorrent.app.ui.theme.CardBackground
import org.mazistorrent.app.ui.theme.TextMuted
import org.mazistorrent.app.ui.theme.TextPrimary
import org.mazistorrent.app.ui.theme.TextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    currentSettings: AppSettings,
    onSaveSettings: (AppSettings) -> Unit,
    onBackClick: () -> Unit,
    hasAllFilesAccess: Boolean = false,
    onRequestAllFilesAccess: () -> Unit = {},
    showBackButton: Boolean = true
) {
    var settings by remember { mutableStateOf(currentSettings) }
    if (!showBackButton) {
        LaunchedEffect(settings) { onSaveSettings(settings) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    if (showBackButton) {
                        IconButton(onClick = {
                            onSaveSettings(settings)
                            onBackClick()
                        }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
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
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                SettingsSectionHeader("Bandwidth & Speed Limits")
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = CardBackground)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        OutlinedTextField(
                            value = settings.maxDownloadSpeedKbps.toString(),
                            onValueChange = {
                                val v = it.toLongOrNull() ?: 0L
                                settings = settings.copy(maxDownloadSpeedKbps = v)
                            },
                            label = { Text("Max Download Speed (KiB/s, 0 = Unlimited)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        OutlinedTextField(
                            value = settings.maxUploadSpeedKbps.toString(),
                            onValueChange = {
                                val v = it.toLongOrNull() ?: 0L
                                settings = settings.copy(maxUploadSpeedKbps = v)
                            },
                            label = { Text("Max Upload Speed (KiB/s, 0 = Unlimited)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = settings.maxActiveDownloads.toString(),
                                onValueChange = {
                                    val v = it.toIntOrNull() ?: 5
                                    settings = settings.copy(maxActiveDownloads = v)
                                },
                                label = { Text("Max Active DL") },
                                modifier = Modifier.weight(1f),
                                singleLine = true
                            )
                            OutlinedTextField(
                                value = settings.maxActiveTorrents.toString(),
                                onValueChange = {
                                    val v = it.toIntOrNull() ?: 10
                                    settings = settings.copy(maxActiveTorrents = v)
                                },
                                label = { Text("Max Total Torrents") },
                                modifier = Modifier.weight(1f),
                                singleLine = true
                            )
                        }
                    }
                }
            }

            item {
                SettingsSectionHeader("Network & Protocols")
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = CardBackground)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        SettingsToggleRow(
                            title = "Enable DHT (Distributed Hash Table)",
                            subtitle = "Discovers peers without trackers",
                            checked = settings.enableDht,
                            onCheckedChange = { settings = settings.copy(enableDht = it) }
                        )
                        SettingsToggleRow(
                            title = "Enable PeX (Peer Exchange)",
                            subtitle = "Exchanges peer lists with connected peers",
                            checked = settings.enablePex,
                            onCheckedChange = { settings = settings.copy(enablePex = it) }
                        )
                        SettingsToggleRow(
                            title = "Enable LSD (Local Service Discovery)",
                            subtitle = "Finds peers on the same local network",
                            checked = settings.enableLsd,
                            onCheckedChange = { settings = settings.copy(enableLsd = it) }
                        )
                        SettingsToggleRow(
                            title = "Enable uTP Protocol",
                            subtitle = "Micro Transport Protocol for congestion control",
                            checked = settings.enableUtp,
                            onCheckedChange = { settings = settings.copy(enableUtp = it) }
                        )
                    }
                }
            }

            item {
                SettingsSectionHeader("Power & Data Rules")
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = CardBackground)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        SettingsToggleRow(
                            title = "Download only on Wi-Fi",
                            subtitle = "Prevents downloading over mobile cellular data",
                            checked = settings.wifiOnly,
                            onCheckedChange = { settings = settings.copy(wifiOnly = it) }
                        )
                        SettingsToggleRow(
                            title = "Download only while charging",
                            subtitle = "Pauses active transfers when running on battery",
                            checked = settings.chargeOnly,
                            onCheckedChange = { settings = settings.copy(chargeOnly = it) }
                        )
                        SettingsToggleRow(
                            title = "Pause when battery is below 20%",
                            subtitle = "Protects your phone from unexpected shutdowns",
                            checked = settings.pauseOnLowBattery,
                            onCheckedChange = { settings = settings.copy(pauseOnLowBattery = it) }
                        )
                    }
                }
            }

            item {
                SettingsSectionHeader("Storage")
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = CardBackground)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        OutlinedTextField(
                            value = settings.defaultSavePath,
                            onValueChange = { settings = settings.copy(defaultSavePath = it) },
                            label = { Text("Default Download Directory") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            "Writable path used by libtorrent. Public Downloads requires All files access on Android 11+.",
                            fontSize = 11.sp,
                            color = TextMuted
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            if (hasAllFilesAccess) "All files access is granted." else "Using app-specific storage until All files access is granted.",
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                        if (!hasAllFilesAccess) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Button(onClick = onRequestAllFilesAccess, modifier = Modifier.fillMaxWidth()) {
                                Text("Grant All files access")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsSectionHeader(title: String) {
    Text(
        text = title,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(bottom = 4.dp)
    )
}

@Composable
fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 13.sp, color = TextPrimary, fontWeight = FontWeight.Medium)
            Text(subtitle, fontSize = 11.sp, color = TextMuted)
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}
