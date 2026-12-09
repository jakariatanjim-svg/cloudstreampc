package com.lagradost.cloudstream4.backup

import com.lagradost.cloudstream4.library.Bookmark
import com.lagradost.cloudstream4.library.Bookmarks
import com.lagradost.cloudstream4.plugins.RepositoryInfo
import com.lagradost.cloudstream4.progress.ProgressEntry
import com.lagradost.cloudstream4.progress.WatchProgress
import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement

/** Everything this app keeps, in one file a person can carry to another machine. */
@Serializable
private data class BackupFile(
    val app: String = "cloudstream4",
    val format: Int = 1,
    val createdAt: Long = 0,
    val bookmarks: List<Bookmark> = emptyList(),
    val progress: List<ProgressEntry> = emptyList(),
    val repositories: List<RepositoryInfo> = emptyList(),
)

/** What a restored file actually brought back. */
data class RestoreResult(val titles: Int, val places: Int, val repositories: List<String>) {
    val message: String
        get() {
            val parts = mutableListOf("$titles titles", "$places places")
            if (repositories.isNotEmpty()) parts += "${repositories.size} repositories"
            return "Restored ${parts.joinToString(", ")}."
        }
}

/**
 * Writes its own backup, and reads both that and the bookmark files the phone app writes,
 * so a library that already exists does not have to be built again by hand.
 */
object Backup {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    fun write(file: File, repositories: List<RepositoryInfo>): Result<Unit> = runCatching {
        val data = BackupFile(
            createdAt = System.currentTimeMillis(),
            bookmarks = Bookmarks.items,
            progress = WatchProgress.all(),
            repositories = repositories,
        )

        file.parentFile?.mkdirs()
        file.writeText(json.encodeToString(data))
    }

    fun restore(file: File): RestoreResult {
        val root = json.parseToJsonElement(file.readText())
        val titles = Bookmarks.merge(bookmarksOf(root))
        val places = WatchProgress.merge(placesOf(root))
        return RestoreResult(titles, places, repositoriesOf(root))
    }

    /** Only the library: the phone app keeps its bookmarks in a file of their own. */
    fun importBookmarks(file: File): Int {
        val root = json.parseToJsonElement(file.readText())
        return Bookmarks.merge(bookmarksOf(root))
    }

    private fun bookmarksOf(root: JsonElement): List<Bookmark> = when (root) {
        is JsonArray -> root.mapNotNull { bookmarkOf(it) }
        is JsonObject -> {
            val nested = root["bookmarks"] ?: root["items"] ?: root["data"]
            if (nested is JsonArray) nested.mapNotNull { bookmarkOf(it) } else emptyList()
        }
        else -> emptyList()
    }

    private fun placesOf(root: JsonElement): List<ProgressEntry> {
        val array = (root as? JsonObject)?.get("progress") as? JsonArray ?: return emptyList()
        return runCatching {
            array.mapNotNull { element -> runCatching { json.decodeFromJsonElement<ProgressEntry>(element) }.getOrNull() }
        }.getOrDefault(emptyList())
    }

    private fun repositoriesOf(root: JsonElement): List<String> {
        val array = (root as? JsonObject)?.get("repositories") as? JsonArray ?: return emptyList()
        return array.mapNotNull { element ->
            when (element) {
                is JsonPrimitive -> element.contentOrNull
                is JsonObject -> (element["url"] as? JsonPrimitive)?.contentOrNull
                else -> null
            }
        }.filter { it.isNotBlank() }
    }

    /**
     * The phone app writes a list of what it saved, with its own names for the fields, so
     * each entry is read by what it holds instead of by a fixed shape.
     */
    private fun bookmarkOf(element: JsonElement): Bookmark? {
        val obj = element as? JsonObject ?: return null

        fun field(vararg keys: String): String? = keys.firstNotNullOfOrNull { key ->
            (obj[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
        }

        val title = field("title", "name") ?: return null
        val url = field("titleUrl", "url", "link") ?: return null
        val provider = field("provider", "apiName", "api").orEmpty()
        val poster = field("posterUrl", "poster", "image")
        val status = field("status")?.let { raw ->
            Bookmarks.Status.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }?.name
        } ?: Bookmarks.Status.Plan.name

        return Bookmark(
            provider = provider,
            titleUrl = url,
            title = title,
            posterUrl = poster,
            status = status,
            updatedAt = System.currentTimeMillis(),
        )
    }
}
