package com.lagradost.cloudstream4

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lagradost.cloudstream4.theme.CloudStreamPrimaryColor
import com.lagradost.cloudstream4.theme.CloudStreamThemeMode
import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
private data class AppearanceFile(
    val mode: String = CloudStreamThemeMode.Dark.name,
    val primary: String = CloudStreamPrimaryColor.NORMAL.name,
)

/** The colours the window is drawn with, kept in the data folder and read at startup. */
object Appearance {
    private const val FILE = "appearance.json"
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    var mode by mutableStateOf(CloudStreamThemeMode.Dark)
        private set

    var primary by mutableStateOf(CloudStreamPrimaryColor.NORMAL)
        private set

    init {
        load()
    }

    fun setMode(value: CloudStreamThemeMode) {
        mode = value
        save()
    }

    fun setPrimary(value: CloudStreamPrimaryColor) {
        primary = value
        save()
    }

    private fun load() {
        val stored = runCatching {
            val file = File(AppPaths.dataDir, FILE)
            if (file.isFile) json.decodeFromString<AppearanceFile>(file.readText()) else AppearanceFile()
        }.getOrDefault(AppearanceFile())

        mode = CloudStreamThemeMode.entries.firstOrNull { it.name == stored.mode } ?: CloudStreamThemeMode.Dark
        primary = CloudStreamPrimaryColor.entries.firstOrNull { it.name == stored.primary }
            ?: CloudStreamPrimaryColor.NORMAL
    }

    private fun save() {
        runCatching {
            AppPaths.dataDir.mkdirs()
            val target = File(AppPaths.dataDir, FILE)
            val temp = File(target.parentFile, "$FILE.tmp")
            temp.writeText(json.encodeToString(AppearanceFile(mode.name, primary.name)))
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
        }
    }
}
