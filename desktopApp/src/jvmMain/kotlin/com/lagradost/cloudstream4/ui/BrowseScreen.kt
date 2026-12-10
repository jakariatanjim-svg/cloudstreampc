package com.lagradost.cloudstream4.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.lagradost.cloudstream4.library.Bookmarks
import coil3.compose.AsyncImage
import com.lagradost.cloudstream4.browse.BrowseState
import com.lagradost.cloudstream4.compose.WhiteButton
import androidx.compose.material3.LinearProgressIndicator
import com.lagradost.cloudstream3.MainPageData
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream4.progress.ProgressEntry
import kotlinx.coroutines.launch

@Composable
fun BrowseScreen(
    state: BrowseState,
    onOpen: (SearchResponse) -> Unit,
    onResume: (ProgressEntry) -> Unit,
    onSave: (SearchResponse) -> Unit,
    onOpenFile: () -> Unit,
    onOpenExtensions: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var typeFilter by remember { mutableStateOf<TvType?>(null) }
    var providerFilter by remember { mutableStateOf<String?>(null) }
    var ascending by remember { mutableStateOf(true) }

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ProviderPicker(state)
            SectionPicker(state) { page -> scope.launch { state.loadSection(page) } }
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                label = { Text("Search") }
            )
            WhiteButton("Search") {
                if (text.isNotBlank() && !state.loading) scope.launch { state.search(text) }
            }
            WhiteButton("All") {
                if (text.isNotBlank() && !state.loading) scope.launch { state.searchAll(text) }
            }
            TextButton(onClick = { scope.launch { state.loadHome() } }, enabled = !state.loading) {
                Text("Home")
            }
            TextButton(onClick = onOpenFile) { Text("Open file") }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            val message = state.error
            when {
                state.loading -> Text("Loading...", style = MaterialTheme.typography.bodyMedium)
                message != null -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                    if (state.providers.isEmpty()) {
                        TextButton(onClick = onOpenExtensions) { Text("Open Extensions") }
                    }
                }

                state.results != null -> {
                    val all = state.results.orEmpty()
                    val shown = remember(all, typeFilter, providerFilter, ascending) {
                        narrow(all, typeFilter, providerFilter, ascending)
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        FilterBar(
                            results = all,
                            shown = shown.size,
                            type = typeFilter,
                            onType = { typeFilter = it },
                            provider = providerFilter,
                            onProvider = { providerFilter = it },
                            ascending = ascending,
                            onAscending = { ascending = !ascending },
                            onClear = {
                                typeFilter = null
                                providerFilter = null
                                ascending = true
                            }
                        )
                        ResultGrid(shown, onOpen, onSave)
                    }
                }
                else -> HomeRows(state, onOpen, onResume, onSave)
            }
        }
    }
}

/** Type, provider and order, applied to whatever the search brought back. */
/** The sections a provider publishes for itself: genres, years, whatever it offers. */
@Composable
private fun SectionPicker(state: BrowseState, onPick: (MainPageData) -> Unit) {
    val sections = state.sections
    if (sections.size < 2) return

    var open by remember { mutableStateOf(false) }

    Box {
        TextButton(onClick = { open = true }) {
            Text(state.section?.name ?: "Sections")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            sections.forEach { page ->
                DropdownMenuItem(
                    text = { Text(page.name) },
                    onClick = {
                        open = false
                        onPick(page)
                    }
                )
            }
        }
    }
}

@Composable
private fun FilterBar(
    results: List<SearchResponse>,
    shown: Int,
    type: TvType?,
    onType: (TvType?) -> Unit,
    provider: String?,
    onProvider: (String?) -> Unit,
    ascending: Boolean,
    onAscending: () -> Unit,
    onClear: () -> Unit,
) {
    var typeOpen by remember { mutableStateOf(false) }
    var providerOpen by remember { mutableStateOf(false) }
    val providers = remember(results) { results.map { it.apiName }.filter { it.isNotBlank() }.distinct().sorted() }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box {
            TextButton(onClick = { typeOpen = true }) {
                Text(type?.name ?: "All types")
            }
            DropdownMenu(expanded = typeOpen, onDismissRequest = { typeOpen = false }) {
                DropdownMenuItem(
                    text = { Text("All types") },
                    onClick = {
                        typeOpen = false
                        onType(null)
                    }
                )
                TvType.entries.forEach { entry ->
                    DropdownMenuItem(
                        text = { Text(entry.name) },
                        onClick = {
                            typeOpen = false
                            onType(entry)
                        }
                    )
                }
            }
        }

        Box {
            TextButton(onClick = { providerOpen = true }) {
                Text(provider ?: "All providers")
            }
            DropdownMenu(expanded = providerOpen, onDismissRequest = { providerOpen = false }) {
                DropdownMenuItem(
                    text = { Text("All providers") },
                    onClick = {
                        providerOpen = false
                        onProvider(null)
                    }
                )
                providers.forEach { name ->
                    DropdownMenuItem(
                        text = { Text(name) },
                        onClick = {
                            providerOpen = false
                            onProvider(name)
                        }
                    )
                }
            }
        }

        TextButton(onClick = onAscending) { Text(if (ascending) "A to Z" else "Z to A") }

        Text(
            text = "$shown of ${results.size}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        TextButton(onClick = onClear) { Text("Clear") }
    }
}

private fun narrow(
    results: List<SearchResponse>,
    type: TvType?,
    provider: String?,
    ascending: Boolean,
): List<SearchResponse> {
    val kept = results.filter { item ->
        (type == null || item.type == type) && (provider == null || item.apiName == provider)
    }

    return if (ascending) kept.sortedBy { it.name.lowercase() } else kept.sortedByDescending { it.name.lowercase() }
}

@Composable
private fun ProviderPicker(state: BrowseState) {
    var expanded by remember { mutableStateOf(false) }
    val selected = state.selected

    Box {
        TextButton(onClick = { expanded = true }) {
            Text(selected?.name ?: "No provider")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            state.providers.forEach { provider ->
                DropdownMenuItem(
                    text = { Text(provider.name) },
                    onClick = {
                        expanded = false
                        state.select(provider)
                    }
                )
            }
        }
    }
}

@Composable
private fun HomeRows(
    state: BrowseState,
    onOpen: (SearchResponse) -> Unit,
    onResume: (ProgressEntry) -> Unit,
    onSave: (SearchResponse) -> Unit,
) {
    val started = state.continueWatching

    if (state.home.isEmpty() && started.isEmpty()) {
        Text(
            text = "Pick a provider, then press Home.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        if (started.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(text = "Continue watching", style = MaterialTheme.typography.titleMedium)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        started.take(12).forEach { entry -> ResumeCard(entry) { onResume(entry) } }
                    }
                }
            }
        }

        items(state.home) { section ->
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(text = section.name, style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    section.list.forEach { item ->
                        PosterCard(item, 150.dp, { onOpen(item) }, { onSave(item) })
                    }
                }
            }
        }
    }
}

/** A title with a saved place: the poster, what episode, and how far in. */
@Composable
private fun ResumeCard(entry: ProgressEntry, onClick: () -> Unit) {
    Column(
        modifier = Modifier.width(150.dp).clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        AsyncImage(
            model = entry.posterUrl,
            contentDescription = entry.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .height(225.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        )
        LinearProgressIndicator(
            progress = { entry.fraction },
            modifier = Modifier.fillMaxWidth().height(3.dp)
        )
        Text(
            text = entry.title,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (entry.episodeLabel.isNotBlank()) {
            Text(
                text = entry.episodeLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ResultGrid(
    results: List<SearchResponse>,
    onOpen: (SearchResponse) -> Unit,
    onSave: (SearchResponse) -> Unit,
) {
    if (results.isEmpty()) {
        Text("Nothing found.", style = MaterialTheme.typography.bodyMedium)
        return
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        gridItems(results) { item -> PosterCard(item, 150.dp, { onOpen(item) }, { onSave(item) }) }
    }
}

/** A poster opens on click; a right click offers the same, plus saving the title. */
@Composable
private fun PosterCard(
    item: SearchResponse,
    width: Dp,
    onClick: () -> Unit,
    onSave: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val saved = Bookmarks.status(item.apiName, item.url) != null

    Box {
    Column(
        modifier = Modifier
            .width(width)
            .pointerInput(item.url) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                            menu = true
                            event.changes.forEach { change -> change.consume() }
                        }
                    }
                }
            }
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        AsyncImage(
            model = item.posterUrl,
            contentDescription = item.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .height(width * 1.5f)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        )
        Text(
            text = item.name,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        item.type?.let { type ->
            Text(
                text = type.name,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text("Open details") },
                onClick = {
                    menu = false
                    onClick()
                }
            )
            DropdownMenuItem(
                text = { Text(if (saved) "Change in library" else "Add to library") },
                onClick = {
                    menu = false
                    onSave()
                }
            )
        }
    }
}
