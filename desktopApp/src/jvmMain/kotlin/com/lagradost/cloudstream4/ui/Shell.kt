package com.lagradost.cloudstream4.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream4.browse.BrowseState
import com.lagradost.cloudstream4.details.PlayRequest
import com.lagradost.cloudstream4.generated.resources.Res
import com.lagradost.cloudstream4.generated.resources.ic_extensions
import com.lagradost.cloudstream4.generated.resources.ic_home
import com.lagradost.cloudstream4.generated.resources.ic_settings
import com.lagradost.cloudstream4.plugins.ExtensionManager
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

private enum class Page(val label: String, val icon: DrawableResource) {
    Home("Home", Res.drawable.ic_home),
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
    var page by remember { mutableStateOf(Page.Home) }
    var opened by remember { mutableStateOf<SearchResponse?>(null) }
    var playing by remember { mutableStateOf<PlayRequest?>(null) }

    // The player covers the window: watching is not a tab, it is the whole screen.
    val active = playing
    if (active != null) {
        PlayerScreen(request = active, onClose = { playing = null })
        return
    }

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
                        if (entry == Page.Home) browse.reloadProviders()
                    }
                )
            }
        }

        Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
            when (page) {
                Page.Home -> {
                    val item = opened
                    val provider = browse.selected
                    if (item != null && provider != null) {
                        DetailsScreen(
                            item = item,
                            provider = provider,
                            onBack = { opened = null },
                            onPlay = { playing = it }
                        )
                    } else {
                        BrowseScreen(browse, onOpen = { opened = it })
                    }
                }
                Page.Extensions -> ExtensionsScreen(manager)
                Page.Settings -> SettingsScreen(version)
            }
        }
    }
}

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
