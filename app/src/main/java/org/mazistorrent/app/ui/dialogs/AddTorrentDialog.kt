package org.mazistorrent.app.ui.dialogs

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.mazistorrent.app.ui.theme.TextMuted
import org.mazistorrent.app.ui.theme.TextSecondary

@Composable
fun AddTorrentDialog(
    initialMagnet: String = "",
    defaultSavePath: String,
    onDismiss: () -> Unit,
    onConfirm: (magnet: String, savePath: String, sequential: Boolean, firstLast: Boolean, paused: Boolean) -> Unit
) {
    var magnetInput by remember { mutableStateOf(initialMagnet) }
    var savePathInput by remember { mutableStateOf(defaultSavePath) }
    var sequentialChecked by remember { mutableStateOf(false) }
    var firstLastChecked by remember { mutableStateOf(false) }
    var pausedChecked by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Torrent / Magnet") },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = magnetInput,
                    onValueChange = { magnetInput = it },
                    label = { Text("Magnet URI or Info-Hash") },
                    placeholder = { Text("magnet:?xt=urn:btih:...") },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 4
                )

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = savePathInput,
                    onValueChange = { savePathInput = it },
                    label = { Text("Save Path") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Sequential download toggle (qBittorrent signature)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { sequentialChecked = !sequentialChecked }
                ) {
                    Checkbox(
                        checked = sequentialChecked,
                        onCheckedChange = { sequentialChecked = it }
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Column {
                        Text("Download in sequential order", fontSize = 13.sp)
                        Text("Optimizes for streaming while downloading", fontSize = 11.sp, color = TextMuted)
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // First and last pieces first toggle
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { firstLastChecked = !firstLastChecked }
                ) {
                    Checkbox(
                        checked = firstLastChecked,
                        onCheckedChange = { firstLastChecked = it }
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Column {
                        Text("Download first and last pieces first", fontSize = 13.sp)
                        Text("Fetches file headers for media preview", fontSize = 11.sp, color = TextMuted)
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Start paused toggle
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { pausedChecked = !pausedChecked }
                ) {
                    Checkbox(
                        checked = pausedChecked,
                        onCheckedChange = { pausedChecked = it }
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Start transfer paused", fontSize = 13.sp)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (magnetInput.isNotBlank()) {
                        onConfirm(
                            magnetInput.trim(),
                            savePathInput.trim(),
                            sequentialChecked,
                            firstLastChecked,
                            pausedChecked
                        )
                    }
                },
                enabled = magnetInput.isNotBlank()
            ) {
                Text("Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
