package com.lagradost.cloudstream4.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lagradost.cloudstream4.AppPaths
import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
private data class SubtitleStyle(
    val size: Int = 44,
    val position: Int = 95,
    val border: String = "outline-and-shadow",
    val bold: Boolean = false,
)

/**
 * How subtitles are drawn. The values sit in the data folder and are handed to every engine
 * that starts, so a size chosen once stays chosen across episodes and restarts.
 */
object PlayerPrefs {
    private const val FILE = "subtitles.json"
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
    private val borders = listOf("outline-and-shadow", "background-box", "opaque-box")

    var size by mutableStateOf(44)
        private set

    /** Distance from the bottom of the picture, as the engine counts it. */
    var position by mutableStateOf(95)
        private set

    var border by mutableStateOf(borders.first())
        private set

    var bold by mutableStateOf(false)
        private set

    init {
        load()
    }

    fun stepSize(delta: Int): Int {
        size = (size + delta).coerceIn(24, 96)
        save()
        return size
    }

    fun stepPosition(delta: Int): Int {
        position = (position + delta).coerceIn(0, 100)
        save()
        return position
    }

    fun nextBorder(): String {
        val index = borders.indexOf(border).takeIf { it >= 0 } ?: 0
        border = borders[(index + 1) % borders.size]
        save()
        return border
    }

    fun toggleBold(): Boolean {
        bold = !bold
        save()
        return bold
    }

    private fun load() {
        val stored = runCatching {
            val file = File(AppPaths.dataDir, FILE)
            if (file.isFile) json.decodeFromString<SubtitleStyle>(file.readText()) else SubtitleStyle()
        }.getOrDefault(SubtitleStyle())

        size = stored.size.coerceIn(24, 96)
        position = stored.position.coerceIn(0, 100)
        border = stored.border.takeIf { it in borders } ?: borders.first()
        bold = stored.bold
    }

    private fun save() {
        runCatching {
            AppPaths.dataDir.mkdirs()
            val target = File(AppPaths.dataDir, FILE)
            val temp = File(target.parentFile, "$FILE.tmp")
            temp.writeText(json.encodeToString(SubtitleStyle(size, position, border, bold)))
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
        }
    }
}
