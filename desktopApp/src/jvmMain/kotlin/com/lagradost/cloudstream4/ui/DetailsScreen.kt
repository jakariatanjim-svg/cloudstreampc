package com.lagradost.cloudstream4.ui

import androidx.compose.foundation.background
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream4.details.DetailsState
import com.lagradost.cloudstream4.download.DownloadRequest
import com.lagradost.cloudstream4.library.Bookmarks
import com.lagradost.cloudstream4.player.PlayRequest
import com.lagradost.cloudstream4.progress.ProgressEntry
import kotlinx.coroutines.launch

@Composable
fun DetailsScreen(
    provider: MainAPI,
    url: String,
    name: String,
    posterUrl: String?,
    saved: ProgressEntry? = null,
    onBack: () -> Unit,
    onPlay: (PlayRequest) -> Unit,
    onDownload: (DownloadRequest) -> Unit,
) {
    val state = remember(url) { DetailsState() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(url) { state.open(provider, url, saved) }

    // A saved place is opened once, then cleared so going back does not play it again.
    LaunchedEffect(state.resume) {
        state.resume?.let { request ->
            state.clearResume()
            onPlay(request)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        TextButton(onClick = onBack) { Text("Back") }

        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            AsyncImage(
                model = state.response?.posterUrl ?: posterUrl,
                contentDescription = name,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .width(180.dp)
                    .height(270.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = state.response?.name ?: name,
                    style = MaterialTheme.typography.headlineSmall
                )

                MetaLine(state, saved)

                val bookmark = Bookmarks.status(provider.name, url)
                TextButton(
                    onClick = {
                        Bookmarks.toggle(
                            provider = provider.name,
                            titleUrl = url,
                            title = state.response?.name ?: name,
                            posterUrl = state.response?.posterUrl ?: posterUrl
                        )
                    }
                ) { Text(bookmark?.name ?: "Save") }

                val plot = state.response?.plot ?: state.media?.description
                if (!plot.isNullOrBlank()) {
                    Text(
                        text = plot,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 8,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                when {
                    state.loading -> Text("Loading...", style = MaterialTheme.typography.bodySmall)
                    state.collecting -> Text("Looking for links...", style = MaterialTheme.typography.bodySmall)
                    else -> state.status?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }

        if (state.links.isNotEmpty()) {
            Text(text = "Links", style = MaterialTheme.typography.titleMedium)
            state.links.forEach { link ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = link.name,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "quality ${link.quality}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = { onDownload(state.downloadRequest(link)) }) { Text("Download") }
                    TextButton(onClick = { onPlay(state.request(link)) }) { Text("Play") }
                }
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(state.entries) { entry ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = entry.label,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        TextButton(
                            onClick = { scope.launch { state.collectLinks(entry) } },
                            enabled = !state.collecting
                        ) { Text("Links") }
                    }
                }
            }
        }
    }
}

/** Year, running time and whatever AniList knows, in one quiet line each. */
@Composable
private fun MetaLine(state: DetailsState, saved: ProgressEntry?) {
    val media = state.media

    val year = state.response?.year ?: media?.year
    val facts = listOfNotNull(
        year?.toString(),
        state.response?.type?.name,
        state.response?.duration?.let { "$it min" },
        media?.score?.let { "$it%" },
        media?.format?.let { it.replace('_', ' ').lowercase() },
        media?.episodes?.let { "$it episodes" },
        saved?.let { "resume at ${clock(it.position)}" },
    ).distinct()

    if (facts.isNotEmpty()) {
        Text(
            text = facts.joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    if (media == null) return

    if (media.genres.isNotEmpty()) {
        Text(
            text = media.genres.take(5).joinToString(", "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    if (media.studios.isNotEmpty()) {
        Text(
            text = "Studio ${media.studios.first()}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    if (media.altTitles.isNotEmpty()) {
        Text(
            text = media.altTitles.joinToString(" / "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
