package com.lagradost.cloudstream4.progress

import com.lagradost.cloudstream4.AppPaths
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Where a title was left off. One entry per title, holding the last episode played. */
@Serializable
data class ProgressEntry(
    val provider: String,
    val titleUrl: String,
    val title: String,
    val posterUrl: String? = null,
    val episodeData: String = "",
    val episodeLabel: String = "",
    val position: Double = 0.0,
    val duration: Double = 0.0,
    val updatedAt: Long = 0L,
) {
    /** How much of the title is behind, for the bar under the poster. */
    val fraction: Float
        get() = if (duration <= 0.0) 0f else (position / duration).toFloat().coerceIn(0f, 1f)
}

@Serializable
private data class ProgressFile(val entries: List<ProgressEntry> = emptyList())

/**
 * Watch progress stayed local by design: there is no account and no server, so the
 * file lives in the data folder and nothing about what was watched leaves the PC.
 */
object WatchProgress {
    private const val FILE = "progress.json"
    private const val LIMIT = 60

    /** Past this the title counts as watched and drops out of continue watching. */
    private const val FINISHED = 0.95

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    private val lock = Any()
    private var cache: MutableList<ProgressEntry>? = null

    fun all(): List<ProgressEntry> = synchronized(lock) {
        entries().sortedByDescending { it.updatedAt }
    }

    fun find(provider: String, titleUrl: String): ProgressEntry? = synchronized(lock) {
        entries().firstOrNull {
            it.provider == provider && it.titleUrl == titleUrl && it.position > 0
        }
    }

    fun record(entry: ProgressEntry) {
        synchronized(lock) {
            val list = entries()
            list.removeAll { it.provider == entry.provider && it.titleUrl == entry.titleUrl }

            val done = entry.duration > 0 && entry.position / entry.duration >= FINISHED
            if (!done && entry.position > 0) {
                list += entry.copy(updatedAt = System.currentTimeMillis())
            }

            write(list.sortedBy { it.updatedAt }.takeLast(LIMIT))
        }
    }

    /** Adds the places that are not known yet, and says how many that was. */
    fun merge(incoming: List<ProgressEntry>): Int {
        synchronized(lock) {
            val list = entries()
            val known = list.map { it.provider to it.titleUrl }.toSet()
            val fresh = incoming.filter { (it.provider to it.titleUrl) !in known && it.position > 0 }
            if (fresh.isNotEmpty()) {
                write((list + fresh).sortedBy { it.updatedAt }.takeLast(LIMIT))
            }
            return fresh.size
        }
    }

    fun forget(provider: String, titleUrl: String) {
        synchronized(lock) {
            val list = entries()
            list.removeAll { it.provider == provider && it.titleUrl == titleUrl }
            write(list)
        }
    }

    private fun entries(): MutableList<ProgressEntry> {
        cache?.let { return it }

        val loaded = runCatching {
            val file = file()
            if (!file.isFile) emptyList()
            else json.decodeFromString<ProgressFile>(file.readText()).entries
        }.getOrDefault(emptyList())

        return loaded.toMutableList().also { cache = it }
    }

    private fun file(): File = File(AppPaths.dataDir, FILE)

    private fun write(list: List<ProgressEntry>) {
        cache = list.toMutableList()

        runCatching {
            AppPaths.dataDir.mkdirs()
            val target = file()
            val temp = File(target.parentFile, "$FILE.tmp")
            temp.writeText(json.encodeToString(ProgressFile(list)))
            // A half written file would lose every place, so it is swapped in one move.
            Files.move(
                temp.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        }
    }
}
