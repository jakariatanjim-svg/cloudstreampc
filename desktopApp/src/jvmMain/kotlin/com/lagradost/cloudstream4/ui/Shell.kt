package com.lagradost.cloudstream4.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream4.browse.BrowseState
import com.lagradost.cloudstream4.download.DownloadItem
import com.lagradost.cloudstream4.download.DownloadManager
import com.lagradost.cloudstream4.library.Bookmarks
import com.lagradost.cloudstream4.player.PlayRequest
import com.lagradost.cloudstream4.generated.resources.Res
import com.lagradost.cloudstream4.generated.resources.ic_downloads
import com.lagradost.cloudstream4.generated.resources.ic_extensions
import com.lagradost.cloudstream4.generated.resources.ic_home
import com.lagradost.cloudstream4.generated.resources.ic_library
import com.lagradost.cloudstream4.generated.resources.ic_settings
import com.lagradost.cloudstream4.plugins.ExtensionManager
import com.lagradost.cloudstream4.progress.ProgressEntry
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

/** A title on its way to the details page, with a saved place when there is one. */
private data class OpenRequest(
    val provider: MainAPI,
    val url: String,
    val name: String,
    val posterUrl: String?,
    val saved: ProgressEntry? = null,
)

private enum class Page(val label: String, val icon: DrawableResource) {
    Home("Home", Res.drawable.ic_home),
    Library("Library", Res.drawable.ic_library),
    Downloads("Downloads", Res.drawable.ic_downloads),
    Extensions("Extensions", Res.drawable.ic_extensions),
    Settings("Settings", Res.drawable.ic_settings),
}

@Composable
fun DesktopShell(
    manager: ExtensionManager,
    browse: BrowseState,
    appName: String,
    version: String,
) {
    val scope = rememberCoroutineScope()
    var page by remember { mutableStateOf(Page.Home) }
    var opened by remember { mutableStateOf<OpenRequest?>(null) }
    var playing by remember { mutableStateOf<PlayRequest?>(null) }

    LaunchedEffect(Unit) {
        browse.refreshContinue()
        // Lists saved by an earlier run are used straight away; whatever is missing is
        // read here, and extensions that did not load are fetched again.
        manager.refreshMissing()
        manager.repair()
        browse.reloadProviders()
    }

    // Installing or disabling an extension registers or drops its providers, so the
    // browse page is read again whenever it is opened.
    LaunchedEffect(page) {
        if (page == Page.Home) browse.reloadProviders()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Row(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .width(220.dp)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = appName,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp)
                )
                Page.entries.forEach { entry ->
                    SidebarItem(
                        page = entry,
                        selected = entry == page,
                        onClick = {
                            page = entry
                            // Providers only exist while an extension is loaded, so the
                            // list is read again whenever the browse page is opened.
                            if (entry == Page.Home) {
                                browse.reloadProviders()
                                browse.refreshContinue()
                            }
                        }
                    )
                }
            }

            Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                when (page) {
                    Page.Home -> {
                        val item = opened
                        if (item != null) {
                            DetailsScreen(
                                provider = item.provider,
                                url = item.url,
                                name = item.name,
                                posterUrl = item.posterUrl,
                                saved = item.saved,
                                onBack = { opened = null },
                                onPlay = { playing = it },
                                onDownload = { DownloadManager.start(it) }
                            )
                        } else {
                            BrowseScreen(
                                state = browse,
                                onOpen = { response ->
                                    // A search across providers has to open each result where it came from.
                                    val provider = browse.providers.firstOrNull { it.name == response.apiName }
                                        ?: browse.selected
                                    provider?.let {
                                        opened = OpenRequest(it, response.url, response.name, response.posterUrl)
                                    }
                                },
                                onSave = { response ->
                                    Bookmarks.toggle(
                                        provider = response.apiName,
                                        titleUrl = response.url,
                                        title = response.name,
                                        posterUrl = response.posterUrl
                                    )
                                },
                                onOpenExtensions = { page = Page.Extensions },
                                onOpenFile = {
                                    val file = FileDialogs.openVideo()
                                    if (file != null) {
                                        playing = PlayRequest(
                                            title = file.nameWithoutExtension,
                                            url = file.absolutePath
                                        )
                                    }
                                },
                                onResume = { entry ->
                                    browse.providers.firstOrNull { it.name == entry.provider }?.let { provider ->
                                        opened = OpenRequest(
                                            provider = provider,
                                            url = entry.titleUrl,
                                            name = entry.title,
                                            posterUrl = entry.posterUrl,
                                            saved = entry
                                        )
                                    }
                                }
                            )
                        }
                    }
                    Page.Library -> LibraryScreen(
                        onPlay = { download -> playing = localRequest(download) },
                        onOpen = { bookmark ->
                            browse.providers.firstOrNull { it.name == bookmark.provider }?.let { provider ->
                                opened = OpenRequest(
                                    provider = provider,
                                    url = bookmark.titleUrl,
                                    name = bookmark.title,
                                    posterUrl = bookmark.posterUrl
                                )
                                page = Page.Home
                            }
                        }
                    )

                    Page.Downloads -> DownloadsScreen(onPlay = { playing = localRequest(it) })

                    Page.Extensions -> ExtensionsScreen(manager)
                    Page.Settings -> SettingsScreen(version = version, manager = manager)
                }
            }
        }

        // Watching covers the whole window, and the shell underneath keeps its state
        // so closing the player lands back on the same details page.
        val active = playing
        if (active != null) {
            PlayerScreen(
                request = active,
                onClose = {
                    playing = null
                    browse.refreshContinue()
                },
                onEnded = {
                    // The next episode is only fetched once this one is actually over.
                    scope.launch {
                        playing = runCatching { active.next?.invoke() }.getOrNull()
                        browse.refreshContinue()
                    }
                }
            )
        }
    }
}

/** A finished download plays from disk, so the request carries no headers at all. */
private fun localRequest(item: DownloadItem): PlayRequest = PlayRequest(
    title = item.title,
    url = item.path.absolutePath,
    provider = item.provider,
    titleUrl = item.titleUrl,
    posterUrl = item.posterUrl,
    episodeData = item.url,
    episodeLabel = item.episodeLabel,
)

@Composable
private fun SidebarItem(page: Page, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            painter = painterResource(page.icon),
            contentDescription = null,
            modifier = Modifier.size(20.dp)
        )
        Text(text = page.label, style = MaterialTheme.typography.bodyMedium)
    }
}
