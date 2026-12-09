package com.lagradost.cloudstream4.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.lagradost.cloudstream4.AppPaths
import com.lagradost.cloudstream4.download.DownloadItem
import com.lagradost.cloudstream4.download.DownloadManager
import com.lagradost.cloudstream4.download.DownloadState
import java.awt.Desktop

/**
 * Everything that was asked to be kept: running, held, finished or broken, each with the
 * one or two buttons that make sense for it. A held download keeps its bytes, so resuming
 * carries on instead of starting over.
 */
@Composable
fun DownloadsScreen(onPlay: (DownloadItem) -> Unit) {
    val downloads = DownloadManager.items.sortedByDescending { it.createdAt }

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Downloads",
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f)
            )
            AtOnceMenu()
            TextButton(onClick = { openFolder() }) { Text("Open folder") }
        }

        if (downloads.isEmpty()) {
            Text(
                text = "Nothing downloaded yet. A download starts from the title page.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            return@Column
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(downloads) { item -> DownloadRow(item, onPlay) }
        }
    }
}

/** How many files may travel at once; the queue starts another as soon as one ends. */
@Composable
private fun AtOnceMenu() {
    var open by remember { mutableStateOf(false) }

    Box {
        TextButton(onClick = { open = true }) { Text("At once: ${DownloadManager.limit}") }

        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            (1..4).forEach { value ->
                DropdownMenuItem(
                    text = { Text(if (value == 1) "One at a time" else "$value at a time") },
                    onClick = {
                        open = false
                        DownloadManager.setLimit(value)
                    }
                )
            }
        }
    }
}

@Composable
private fun DownloadRow(item: DownloadItem, onPlay: (DownloadItem) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AsyncImage(
            model = item.posterUrl,
            contentDescription = item.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .width(48.dp)
                .height(72.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        )

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = statusLine(item),
                style = MaterialTheme.typography.bodySmall,
                color = if (item.status == DownloadState.Failed) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (item.status == DownloadState.Running ||
                item.status == DownloadState.Queued ||
                item.status == DownloadState.Paused
            ) {
                LinearProgressIndicator(
                    progress = { item.fraction },
                    modifier = Modifier.fillMaxWidth().height(3.dp)
                )
            }
        }

        when (item.status) {
            DownloadState.Done -> {
                TextButton(onClick = { onPlay(item) }) { Text("Play") }
                TextButton(onClick = { DownloadManager.remove(item.id) }) { Text("Delete") }
            }

            DownloadState.Running -> {
                TextButton(onClick = { DownloadManager.pause(item.id) }) { Text("Pause") }
                TextButton(onClick = { DownloadManager.cancel(item.id) }) { Text("Cancel") }
            }

            DownloadState.Queued -> {
                TextButton(onClick = { DownloadManager.pause(item.id) }) { Text("Hold") }
                TextButton(onClick = { DownloadManager.cancel(item.id) }) { Text("Cancel") }
            }

            DownloadState.Paused -> {
                TextButton(onClick = { DownloadManager.resume(item.id) }) { Text("Resume") }
                TextButton(onClick = { DownloadManager.cancel(item.id) }) { Text("Cancel") }
            }

            DownloadState.Failed -> {
                TextButton(onClick = { DownloadManager.retry(item.id) }) { Text("Retry") }
                TextButton(onClick = { DownloadManager.remove(item.id) }) { Text("Remove") }
            }

            DownloadState.Canceled -> {
                TextButton(onClick = { DownloadManager.resume(item.id) }) { Text("Restart") }
                TextButton(onClick = { DownloadManager.remove(item.id) }) { Text("Remove") }
            }
        }
    }
}

/** What the row says under the title: where the download is, in plain words. */
private fun statusLine(item: DownloadItem): String {
    val state = when (item.status) {
        DownloadState.Queued -> "Waiting"
        DownloadState.Running ->
            "${percent(item)} · ${size(item.bytes)} of ${if (item.total > 0) size(item.total) else "unknown"}"

        DownloadState.Paused -> "Paused at ${percent(item)}"
        DownloadState.Done -> size(if (item.bytes > 0) item.bytes else item.path.length())
        DownloadState.Failed -> item.error?.takeIf { it.isNotBlank() } ?: "Failed"
        DownloadState.Canceled -> "Canceled"
    }

    return listOfNotNull(item.episodeLabel.takeIf { it.isNotBlank() }, state).joinToString(" · ")
}

private fun percent(item: DownloadItem): String = "%.0f%%".format(item.fraction * 100)

private fun size(bytes: Long): String = when {
    bytes <= 0 -> "0 MB"
    bytes >= 1024L * 1024 * 1024 -> "%.2f GB".format(bytes / (1024.0 * 1024 * 1024))
    else -> "%.1f MB".format(bytes / (1024.0 * 1024))
}

private fun openFolder() {
    runCatching {
        AppPaths.downloadsDir.mkdirs()
        if (Desktop.isDesktopSupported()) Desktop.getDesktop().open(AppPaths.downloadsDir)
    }
}
