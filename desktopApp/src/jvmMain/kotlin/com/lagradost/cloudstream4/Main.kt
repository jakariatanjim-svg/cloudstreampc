package com.lagradost.cloudstream4

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.lagradost.cloudstream4.browse.BrowseState
import com.lagradost.cloudstream4.compose.LocalFocusOutlineDefault
import com.lagradost.cloudstream4.generated.resources.Res
import com.lagradost.cloudstream4.generated.resources.app_name
import com.lagradost.cloudstream4.generated.resources.default_icon
import com.lagradost.cloudstream4.plugins.ExtensionManager
import com.lagradost.cloudstream4.theme.CloudStreamTheme
import com.lagradost.cloudstream4.theme.CloudStreamThemeMode
import com.lagradost.cloudstream4.ui.DesktopShell
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** Injected by the build from the release tag, so a packaged app knows what it is. */
private val appVersion: String = System.getProperty("cloudstream.version") ?: "dev"

fun main() {
    AppPaths.prepare()
    // The library resolves its own paths; the browser engine unpacks its natives here.
    System.setProperty("cloudstream.dataDir", AppPaths.dataDir.absolutePath)

    if (!SingleInstance.acquire()) return

    application {
        val appName = stringResource(Res.string.app_name)
        val extensions = remember { ExtensionManager().also { it.start() } }
        val browse = remember { BrowseState().also { it.reloadProviders() } }

        Window(
            onCloseRequest = ::exitApplication,
            title = appName,
            icon = painterResource(Res.drawable.default_icon),
            state = rememberWindowState(width = 1180.dp, height = 760.dp)
        ) {
            CloudStreamTheme(mode = CloudStreamThemeMode.Dark) {
                CompositionLocalProvider(LocalFocusOutlineDefault provides false) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                    ) {
                        DesktopShell(
                            manager = extensions,
                            browse = browse,
                            appName = appName,
                            version = appVersion
                        )
                    }
                }
            }
        }
    }
}
