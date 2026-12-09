package com.lagradost.cloudstream4.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.lagradost.cloudstream4.download.DownloadItem
import com.lagradost.cloudstream4.download.DownloadManager
import com.lagradost.cloudstream4.download.DownloadState
import com.lagradost.cloudstream4.library.Bookmark
import com.lagradost.cloudstream4.library.Bookmarks

/**
 * The two things a person keeps: what was downloaded, and what is worth coming back to.
 * Both live in the data folder, so the list survives an update.
 */
@Composable
fun LibraryScreen(
    onPlay: (DownloadItem) -> Unit,
    onOpen: (Bookmark) -> Unit,
) {
    val downloads = DownloadManager.items.sortedByDescending { it.createdAt }
    val saved = Bookmarks.items

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(text = "Library", style = MaterialTheme.typography.headlineSmall)
        }

        item {
            Text(
                text = if (downloads.isEmpty()) "No downloads yet." else "Downloads",
                style = MaterialTheme.typography.titleMedium
            )
        }

        items(downloads) { item -> DownloadRow(item, onPlay) }

        item {
            Text(
                text = if (saved.isEmpty()) "Nothing saved yet." else "Saved titles",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 12.dp)
            )
        }

        items(saved) { bookmark -> SavedRow(bookmark, onOpen) }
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

            val line = listOfNotNull(
                item.episodeLabel.takeIf { it.isNotBlank() },
                item.currentLine(),
                item.error?.takeIf { it.isNotBlank() },
            ).joinToString(" · ")

            if (line.isNotBlank()) {
                Text(
                    text = line,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (item.status == DownloadState.Failed) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (item.status == DownloadState.Running || item.status == DownloadState.Queued) {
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

            DownloadState.Failed -> {
                TextButton(onClick = { DownloadManager.retry(item.id) }) { Text("Retry") }
                TextButton(onClick = { DownloadManager.remove(item.id) }) { Text("Remove") }
            }

            DownloadState.Canceled -> {
                TextButton(onClick = { DownloadManager.retry(item.id) }) { Text("Restart") }
                TextButton(onClick = { DownloadManager.remove(item.id) }) { Text("Remove") }
            }

            else -> TextButton(onClick = { DownloadManager.cancel(item.id) }) { Text("Cancel") }
        }
    }
}

@Composable
private fun SavedRow(bookmark: Bookmark, onOpen: (Bookmark) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable { onOpen(bookmark) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AsyncImage(
            model = bookmark.posterUrl,
            contentDescription = bookmark.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .width(48.dp)
                .height(72.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        )

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = bookmark.title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${bookmark.status} · ${bookmark.provider}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Size and speed in one short line, so a download says how it is doing at a glance. */
private fun DownloadItem.currentLine(): String = when (status) {
    DownloadState.Queued -> "Waiting"
    DownloadState.Running -> "${size(bytes)} of ${if (total > 0) size(total) else "unknown"}"
    DownloadState.Paused -> "Paused at %.0f%%".format(fraction * 100)
    DownloadState.Done -> size(if (bytes > 0) bytes else path.length())
    DownloadState.Failed -> "Failed"
    DownloadState.Canceled -> "Canceled"
}

private fun size(bytes: Long): String = when {
    bytes <= 0 -> "0 MB"
    bytes >= 1024L * 1024 * 1024 -> "%.2f GB".format(bytes / (1024.0 * 1024 * 1024))
    else -> "%.1f MB".format(bytes / (1024.0 * 1024))
}
