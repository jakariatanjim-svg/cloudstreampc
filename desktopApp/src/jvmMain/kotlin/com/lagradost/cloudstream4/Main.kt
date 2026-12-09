package com.lagradost.cloudstream4

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.lagradost.cloudstream4.compose.LocalFocusOutlineDefault
import com.lagradost.cloudstream4.compose.WhiteButton
import com.lagradost.cloudstream4.generated.resources.Res
import com.lagradost.cloudstream4.generated.resources.app_name
import com.lagradost.cloudstream4.generated.resources.default_icon
import com.lagradost.cloudstream4.theme.CloudStreamTheme
import com.lagradost.cloudstream4.theme.CloudStreamThemeMode
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import java.awt.Desktop

/** Injected by the build from the release tag, so a packaged app knows what it is. */
private val appVersion: String = System.getProperty("cloudstream.version") ?: "dev"

fun main() {
    AppPaths.prepare()

    if (!SingleInstance.acquire()) return

    application {
        val appName = stringResource(Res.string.app_name)

        Window(
            onCloseRequest = ::exitApplication,
            title = appName,
            icon = painterResource(Res.drawable.default_icon),
            state = rememberWindowState(width = 900.dp, height = 600.dp)
        ) {
            CloudStreamTheme(mode = CloudStreamThemeMode.Dark) {
                CompositionLocalProvider(LocalFocusOutlineDefault provides false) {
                    Scaffold(
                        containerColor = MaterialTheme.colorScheme.background,
                        contentColor = MaterialTheme.colorScheme.onBackground
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(32.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(text = appName, style = MaterialTheme.typography.headlineMedium)
                            Text(text = "Version $appVersion", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = AppPaths.dataDir.absolutePath,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            WhiteButton("Open data folder") { openDataFolder() }
                        }
                    }
                }
            }
        }
    }
}

private fun openDataFolder() {
    runCatching {
        if (Desktop.isDesktopSupported()) Desktop.getDesktop().open(AppPaths.dataDir)
    }
}
