package com.lagradost.cloudstream4.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lagradost.cloudstream4.AppPaths
import com.lagradost.cloudstream4.Appearance
import com.lagradost.cloudstream4.backup.Backup
import com.lagradost.cloudstream4.plugins.ExtensionManager
import com.lagradost.cloudstream4.theme.CloudStreamPrimaryColor
import com.lagradost.cloudstream4.theme.CloudStreamThemeMode
import com.lagradost.cloudstream4.update.Updater
import java.awt.Desktop
import java.io.File
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(version: String, manager: ExtensionManager) {
    val engine = remember { engineInfo() }
    val scope = rememberCoroutineScope()
    val update = Updater.state
    var note by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(text = "Settings", style = MaterialTheme.typography.headlineSmall)

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text = "Version", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = version,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // mpv and its libraries are GPL software that travels with the install, so the
        // licence and where the source lives are stated here.
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text = "Updates", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = updateLine(update),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (update is Updater.State.Failed) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = { scope.launch { Updater.check(version) } },
                        enabled = update !is Updater.State.Checking && update !is Updater.State.Downloading
                    ) { Text("Check for updates") }

                    if (update is Updater.State.Available) {
                        TextButton(onClick = { scope.launch { Updater.download(update) } }) {
                            Text("Download ${update.version}")
                        }
                    }

                    if (update is Updater.State.Ready) {
                        TextButton(onClick = { Updater.install(update.file) }) {
                            Text("Restart and install")
                        }
                    }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text = "Player engine", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = engine,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "mpv, GPLv2 or later. The licence files sit in the mpv folder of the install; " +
                        "source: github.com/mpv-player/mpv and github.com/FFmpeg/FFmpeg.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { open(File(AppPaths.installDir, "mpv")) }) { Text("Open mpv folder") }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text = "Appearance", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "The colours the window is drawn with. They are kept in the data folder.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ThemeMenu()
                    PrimaryMenu()
                }
            }
        }

        // One file carries the library, the places watched and the repositories.
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text = "Backup", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "The library, the places watched and the repositories can be written to one file and " +
                        "put back here or on another machine. The bookmark file the phone app writes is read too.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                note?.let { line ->
                    Text(
                        text = line,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = {
                        val file = FileDialogs.saveFile("Back up", "cloudstream-backup.json", "json", "Backup file")
                        if (file != null) {
                            note = Backup.write(file, manager.repositories).fold(
                                onSuccess = { "Written to ${file.name}." },
                                onFailure = { "Could not write it: ${it.message}" }
                            )
                        }
                    }) { Text("Back up...") }

                    TextButton(onClick = {
                        val file = FileDialogs.openFile("Restore a backup", "json", "Backup file") ?: return@TextButton

                        runCatching { Backup.restore(file) }.fold(
                            onSuccess = { result ->
                                note = result.message
                                result.repositories
                                    .filterNot { url -> manager.repositories.any { it.url == url } }
                                    .forEach { url -> scope.launch { runCatching { manager.addRepository(url) } } }
                            },
                            onFailure = { note = "Could not read it: ${it.message}" }
                        )
                    }) { Text("Restore...") }

                    TextButton(onClick = {
                        val file = FileDialogs.openFile("Import bookmarks", "json", "Bookmarks file")
                            ?: return@TextButton

                        runCatching { Backup.importBookmarks(file) }.fold(
                            onSuccess = { count ->
                                note = if (count == 0) "Nothing new in that file." else "Imported $count titles."
                            },
                            onFailure = { note = "Could not read it: ${it.message}" }
                        )
                    }) { Text("Import bookmarks...") }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text = "Data folder", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = AppPaths.dataDir.absolutePath,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { open(AppPaths.dataDir) }) { Text("Open data folder") }
                    TextButton(onClick = { open(AppPaths.downloadsDir) }) { Text("Open downloads") }
                    TextButton(onClick = { open(AppPaths.logsDir) }) { Text("Open logs") }
                }
            }
        }
    }
}

@Composable
private fun ThemeMenu() {
    var open by remember { mutableStateOf(false) }

    Box {
        TextButton(onClick = { open = true }) { Text("Theme: ${Appearance.mode.name}") }

        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            CloudStreamThemeMode.entries.forEach { entry ->
                DropdownMenuItem(
                    text = { Text(entry.name) },
                    onClick = {
                        open = false
                        Appearance.setMode(entry)
                    }
                )
            }
        }
    }
}

@Composable
private fun PrimaryMenu() {
    var open by remember { mutableStateOf(false) }

    Box {
        TextButton(onClick = { open = true }) { Text("Colour: ${Appearance.primary.name}") }

        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            CloudStreamPrimaryColor.entries.forEach { entry ->
                DropdownMenuItem(
                    text = { Text(entry.name) },
                    onClick = {
                        open = false
                        Appearance.setPrimary(entry)
                    }
                )
            }
        }
    }
}

private fun updateLine(state: Updater.State): String = when (state) {
    Updater.State.Idle -> "Not checked yet."
    Updater.State.Checking -> "Checking GitHub for a newer release..."
    Updater.State.Latest -> "This is the newest version."
    is Updater.State.Available -> "Version ${state.version} is available."
    is Updater.State.Downloading -> "Downloading ${state.version}..."
    is Updater.State.Ready -> "Version ${state.version} is downloaded; it installs in place."
    is Updater.State.Failed -> state.reason
}

/** What the install actually carries, read from the note written when it was packaged. */
private fun engineInfo(): String {
    val note = File(AppPaths.installDir, "mpv/ENGINE.txt")
    val first = runCatching { note.readLines().firstOrNull { it.isNotBlank() } }.getOrNull()
    return first ?: "mpv is not part of this install."
}

private fun open(folder: File) {
    runCatching {
        if (!folder.exists()) folder.mkdirs()
        if (Desktop.isDesktopSupported()) Desktop.getDesktop().open(folder)
    }
}
