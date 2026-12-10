package com.lagradost.cloudstream4.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import com.lagradost.cloudstream4.compose.WhiteButton
import com.lagradost.cloudstream4.plugins.ExtensionManager
import com.lagradost.cloudstream4.plugins.InstalledPlugin
import com.lagradost.cloudstream4.plugins.RepositoryInfo
import com.lagradost.cloudstream4.plugins.SitePlugin
import kotlinx.coroutines.launch

@Composable
fun ExtensionsScreen(manager: ExtensionManager) {
    val scope = rememberCoroutineScope()
    var input by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(text = "Extensions", style = MaterialTheme.typography.headlineSmall)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                label = { Text("Repository link or short code") }
            )
            WhiteButton(if (manager.busy) "Working..." else "Add repository") {
                if (input.isNotBlank() && !manager.busy) {
                    val value = input
                    input = ""
                    scope.launch { manager.addRepository(value) }
                }
            }
            TextButton(onClick = { scope.launch { manager.refreshAll() } }, enabled = !manager.busy) {
                Text("Refresh")
            }
            if (manager.problems.isNotEmpty()) {
                TextButton(onClick = { scope.launch { manager.repair() } }, enabled = !manager.busy) {
                    Text("Repair")
                }
            }
        }

        manager.status?.let { message ->
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (manager.plugins.isNotEmpty()) {
            Text(text = "Installed", style = MaterialTheme.typography.titleMedium)
            manager.plugins.forEach { entry ->
                InstalledRow(
                    entry = entry,
                    problem = manager.problems[entry.internalName],
                    onToggle = { enabled -> manager.setEnabled(entry, enabled) },
                    onRemove = { manager.removePlugin(entry) }
                )
            }
        }

        manager.repositories.forEach { repository ->
            RepositoryCard(
                repository = repository,
                plugins = manager.available[repository.url].orEmpty(),
                installed = manager.plugins,
                busy = manager.busy,
                onInstall = { plugin -> scope.launch { manager.install(repository.url, plugin) } },
                onRemove = { manager.removeRepository(repository) }
            )
        }
    }
}

@Composable
private fun InstalledRow(
    entry: InstalledPlugin,
    problem: String?,
    onToggle: (Boolean) -> Unit,
    onRemove: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = entry.name, style = MaterialTheme.typography.bodyLarge)
                Text(
                    text = "version ${entry.version}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (problem != null) {
                    Text(
                        text = problem,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
            Switch(checked = entry.enabled, onCheckedChange = onToggle)
            TextButton(onClick = onRemove) { Text("Remove") }
        }
    }
}

@Composable
private fun RepositoryCard(
    repository: RepositoryInfo,
    plugins: List<SitePlugin>,
    installed: List<InstalledPlugin>,
    busy: Boolean,
    onInstall: (SitePlugin) -> Unit,
    onRemove: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = repository.name, style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = repository.url,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = onRemove) { Text("Remove repository") }
            }

            if (plugins.isEmpty()) {
                Text(
                    text = "This repository has nothing listed yet. Press Refresh to read it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            plugins.forEach { plugin ->
                val isInstalled = installed.any { it.internalName == plugin.internalName }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = plugin.name.ifBlank { plugin.internalName }, style = MaterialTheme.typography.bodyMedium)
                        plugin.language?.let { language ->
                            Text(
                                text = language,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (isInstalled) {
                        Text(text = "Installed", style = MaterialTheme.typography.bodySmall)
                    } else {
                        if (plugin.jarUrl.isNullOrBlank()) {
                            // No jar is published for this one, so it is converted on install.
                            Text(
                                text = "Android build",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(onClick = { onInstall(plugin) }, enabled = !busy) { Text("Install") }
                    }
                }
            }
        }
    }
}
