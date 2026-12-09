package com.lagradost.cloudstream4.library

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
data class Bookmark(
    val provider: String,
    val titleUrl: String,
    val title: String,
    val posterUrl: String? = null,
    val status: String = Bookmarks.Status.Plan.name,
    val updatedAt: Long = 0,
)

@Serializable
private data class BookmarkFile(val items: List<Bookmark> = emptyList())

/**
 * The titles a person keeps: watching, watched, or for later. It is the same sort of
 * local list as watch progress, for the same reason: there is no account to keep it.
 */
object Bookmarks {
    private const val FILE = "bookmarks.json"

    enum class Status { Watching, Watched, Plan }

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }
    private val lock = Any()

    var items by mutableStateOf<List<Bookmark>>(emptyList())
        private set

    fun of(provider: String, titleUrl: String): Bookmark? =
        items.firstOrNull { it.provider == provider && it.titleUrl == titleUrl }

    fun status(provider: String, titleUrl: String): Status? {
        val stored = of(provider, titleUrl)?.status ?: return null
        return runCatching { Status.valueOf(stored) }.getOrNull()
    }

    /** Pressing the same status again clears it, so one button covers all four cases. */
    fun toggle(provider: String, titleUrl: String, title: String, posterUrl: String?) {
        val current = status(provider, titleUrl)
        val next = when (current) {
            null -> Status.Watching
            Status.Watching -> Status.Watched
            Status.Watched -> Status.Plan
            Status.Plan -> null
        }

        if (next == null) remove(provider, titleUrl)
        else put(Bookmark(provider, titleUrl, title, posterUrl, next.name, System.currentTimeMillis()))
    }

    /** Adds what is not held yet, and says how many entries that was. */
    fun merge(incoming: List<Bookmark>): Int {
        synchronized(lock) {
            val known = items.map { it.provider to it.titleUrl }.toSet()
            val fresh = incoming.filter { (it.provider to it.titleUrl) !in known }
            if (fresh.isNotEmpty()) write(items + fresh)
            return fresh.size
        }
    }

    fun remove(provider: String, titleUrl: String) {
        synchronized(lock) {
            write(items.filterNot { it.provider == provider && it.titleUrl == titleUrl })
        }
    }

    private fun put(bookmark: Bookmark) {
        synchronized(lock) {
            write(items.filterNot { it.provider == bookmark.provider && it.titleUrl == bookmark.titleUrl } + bookmark)
        }
    }

    private fun load(): List<Bookmark> = runCatching {
        val file = File(AppPaths.dataDir, FILE)
        if (file.isFile) json.decodeFromString<BookmarkFile>(file.readText()).items else emptyList()
    }.getOrDefault(emptyList())

    private fun write(list: List<Bookmark>) {
        val ordered = list.sortedByDescending { it.updatedAt }
        items = ordered

        runCatching {
            AppPaths.dataDir.mkdirs()
            val target = File(AppPaths.dataDir, FILE)
            val temp = File(target.parentFile, "$FILE.tmp")
            temp.writeText(json.encodeToString(BookmarkFile(ordered)))
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
        }
    }

    init {
        items = load().sortedByDescending { it.updatedAt }
    }
}
