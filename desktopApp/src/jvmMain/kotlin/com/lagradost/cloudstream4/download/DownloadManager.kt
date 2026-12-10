package com.lagradost.cloudstream4.download

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lagradost.cloudstream4.AppPaths
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** What a provider hands over when the user asks to keep a stream. */
data class DownloadRequest(
    val provider: String,
    val titleUrl: String,
    val title: String,
    val posterUrl: String?,
    val episodeLabel: String,
    val url: String,
    val referer: String = "",
    val headers: Map<String, String> = emptyMap(),
    val quality: Int = 0,
)

enum class DownloadState { Queued, Running, Paused, Done, Failed, Canceled }

@Serializable
data class DownloadItem(
    val id: String,
    val provider: String = "",
    val titleUrl: String = "",
    val title: String,
    val posterUrl: String? = null,
    val episodeLabel: String = "",
    val url: String,
    val referer: String = "",
    val headers: Map<String, String> = emptyMap(),
    val file: String,
    val state: String = DownloadState.Queued.name,
    val bytes: Long = 0,
    val total: Long = 0,
    val error: String? = null,
    val createdAt: Long = 0,
) {
    val status: DownloadState
        get() = runCatching { DownloadState.valueOf(state) }.getOrDefault(DownloadState.Queued)

    val path: File
        get() = File(AppPaths.downloadsDir, file)

    val fraction: Float
        get() = if (total <= 0) 0f else (bytes.toDouble() / total).toFloat().coerceIn(0f, 1f)
}

@Serializable
private data class DownloadFile(
    val items: List<DownloadItem> = emptyList(),
    val limit: Int = 2,
)

/**
 * Downloads travel in the background, a few at a time. Each stream is fetched to a
 * temporary file and then moved into place, so a half written episode never looks finished.
 */
object DownloadManager {
    private const val INDEX = "downloads.json"

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }
    private val worker = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()

    private var limitState by mutableStateOf(2)

    /** How many files may travel at the same time; kept with the list it belongs to. */
    var limit: Int
        get() = limitState
        set(value) {
            limitState = value.coerceIn(1, 4)
            save(items)
            pump()
        }

    /** Downloads in flight, so the queue never starts more than [limit]. */
    private var running = 0

    var items by mutableStateOf<List<DownloadItem>>(emptyList())
        private set

    init {
        val stored = runCatching {
            val file = File(AppPaths.dataDir, INDEX)
            if (file.isFile) json.decodeFromString<DownloadFile>(file.readText()) else DownloadFile()
        }.getOrDefault(DownloadFile())

        limitState = stored.limit.coerceIn(1, 4)

        // Anything left mid-flight by a previous run goes back to the queue.
        items = stored.items.map {
            if (it.status == DownloadState.Running) it.copy(state = DownloadState.Queued.name) else it
        }
    }

    fun start(request: DownloadRequest) {
        val name = fileName(request)
        val item = DownloadItem(
            id = UUID.randomUUID().toString(),
            provider = request.provider,
            titleUrl = request.titleUrl,
            title = request.title,
            posterUrl = request.posterUrl,
            episodeLabel = request.episodeLabel,
            url = request.url,
            referer = request.referer,
            headers = request.headers,
            file = name,
            createdAt = System.currentTimeMillis(),
        )

        update { list -> list.filterNot { it.file == name } + item }
        pump()
    }

    fun retry(id: String) {
        update { list -> list.map { if (it.id == id) it.copy(state = DownloadState.Queued.name, error = null) else it } }
        pump()
    }

    fun cancel(id: String) {
        update { list ->
            list.map {
                when {
                    it.id != id -> it
                    it.status == DownloadState.Done -> it
                    else -> it.copy(state = DownloadState.Canceled.name)
                }
            }
        }
    }

    /** A paused download keeps its bytes and picks up from that point later. */
    fun pause(id: String) {
        update { list ->
            list.map {
                if (it.id == id && (it.status == DownloadState.Running || it.status == DownloadState.Queued)) {
                    it.copy(state = DownloadState.Paused.name)
                } else it
            }
        }
    }

    fun resume(id: String) {
        update { list ->
            list.map {
                if (it.id == id && (it.status == DownloadState.Paused || it.status == DownloadState.Canceled)) {
                    it.copy(state = DownloadState.Queued.name, error = null)
                } else it
            }
        }
        pump()
    }

    fun remove(id: String) {
        val item = items.firstOrNull { it.id == id } ?: return
        runCatching { item.path.delete() }
        update { list -> list.filterNot { it.id == id } }
    }

    private fun pump() {
        val claimed = synchronized(lock) {
            val free = limit - running
            if (free <= 0) return

            val next = items.filter { it.status == DownloadState.Queued }.take(free)
            if (next.isEmpty()) return

            // Taking them out of the queue here means two pumps cannot take the same file.
            val ids = next.map { it.id }.toSet()
            running += next.size
            update { list -> list.map { if (it.id in ids) it.copy(state = DownloadState.Running.name) else it } }
            next
        }

        claimed.forEach { item ->
            worker.launch {
                try {
                    // Whatever goes wrong in here ends up on the item, never as a lost coroutine.
                    runCatching { fetch(item) }.onFailure { throwable ->
                        update { list ->
                            list.map {
                                if (it.id == item.id && it.status == DownloadState.Running) {
                                    it.copy(
                                        state = DownloadState.Failed.name,
                                        error = throwable.message ?: "The download stopped."
                                    )
                                } else it
                            }
                        }
                    }
                } finally {
                    synchronized(lock) { running -= 1 }
                    pump()
                }
            }
        }
    }

    private fun fetch(item: DownloadItem) {
        val target = item.path
        val partial = File(target.parentFile, "${target.name}.part")
        val carried = if (partial.isFile) partial.length() else 0L

        val result = runCatching {
            AppPaths.downloadsDir.mkdirs()
            val connection = (URI.create(item.url).toURL().openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 20_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
                if (item.referer.isNotBlank()) setRequestProperty("Referer", item.referer)
                item.headers.forEach { (key, value) -> setRequestProperty(key, value) }
                // A stopped download left its bytes behind, so the server is asked for the rest.
                if (carried > 0) setRequestProperty("Range", "bytes=$carried-")
            }

            try {
                val code = connection.responseCode
                if (code !in 200..299) {
                    error("The server answered $code.")
                }

                // 206 means the range was honoured. A plain 200 means it was not, and the
                // file has to start over from the first byte.
                val appending = code == 206 && carried > 0
                if (!appending) runCatching { partial.delete() }

                val length = connection.contentLengthLong
                val total = if (appending && length > 0) carried + length else length
                update { list -> list.map { if (it.id == item.id) it.copy(total = total) else it } }

                connection.inputStream.use { input ->
                    FileOutputStream(partial, appending).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var written = if (appending) carried else 0L
                        var lastTick = 0L

                        while (true) {
                            if (stopped(item.id)) error("Stopped.")

                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            written += read

                            val now = System.currentTimeMillis()
                            if (now - lastTick > 400) {
                                lastTick = now
                                progress(item.id, written, total)
                            }
                        }
                        progress(item.id, written, total)
                    }
                }
            } finally {
                connection.disconnect()
            }

            if (!partial.renameTo(target)) {
                partial.copyTo(target, overwrite = true)
                partial.delete()
            }
            target
        }

        result.fold(
            onSuccess = {
                update { list ->
                    list.map {
                        if (it.id == item.id) {
                            val size = it.path.length()
                            it.copy(state = DownloadState.Done.name, bytes = size, total = size, error = null)
                        } else it
                    }
                }
            },
            onFailure = { throwable ->
                val state = currentState(item.id)
                // Only a failure starts over; paused and canceled work keeps its bytes.
                if (state != DownloadState.Paused && state != DownloadState.Canceled) {
                    runCatching { partial.delete() }
                }
                update { list ->
                    list.map {
                        if (it.id == item.id) {
                            it.copy(
                                state = when (state) {
                                    DownloadState.Paused -> DownloadState.Paused.name
                                    DownloadState.Canceled -> DownloadState.Canceled.name
                                    else -> DownloadState.Failed.name
                                },
                                bytes = if (state == DownloadState.Paused && partial.isFile) {
                                    partial.length()
                                } else {
                                    it.bytes
                                },
                                error = if (state == DownloadState.Paused || state == DownloadState.Canceled) null
                                else throwable.message ?: throwable::class.simpleName
                            )
                        } else it
                    }
                }
            }
        )
    }

    /** A download that was paused or canceled is told to stop between two reads. */
    private fun stopped(id: String): Boolean = when (currentState(id)) {
        DownloadState.Paused, DownloadState.Canceled -> true
        else -> false
    }

    private fun currentState(id: String): DownloadState =
        items.firstOrNull { it.id == id }?.status ?: DownloadState.Canceled

    /** Ticks are frequent, so the index is left alone until the state actually changes. */
    private fun progress(id: String, bytes: Long, total: Long) {
        // Several files report at once, and a state change must not be undone by a tick.
        synchronized(lock) {
            items = items.map {
                if (it.id == id) it.copy(bytes = bytes, total = if (total > 0) total else it.total) else it
            }
        }
    }

    private fun update(change: (List<DownloadItem>) -> List<DownloadItem>) {
        // Several files travel at once, so the list is changed under the same lock as the queue.
        synchronized(lock) {
            val next = change(items)
            items = next
            save(next)
        }
    }

    private fun save(list: List<DownloadItem>) {
        runCatching {
            AppPaths.dataDir.mkdirs()
            val target = File(AppPaths.dataDir, INDEX)
            val temp = File(target.parentFile, "$INDEX.tmp")
            temp.writeText(json.encodeToString(DownloadFile(list, limit)))
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
        }
    }

    private fun fileName(request: DownloadRequest): String {
        val label = listOf(request.title, request.episodeLabel)
            .filter { it.isNotBlank() }
            .joinToString(" - ")
            .replace(Regex("[\\\\/:*?\"<>|]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(90)
            .ifBlank { "download" }

        val quality = request.quality.takeIf { it > 0 }?.let { " ${it}p" }.orEmpty()
        val extension = extensionOf(request.url)
        return "$label$quality.$extension"
    }

    private fun extensionOf(url: String): String {
        val path = url.substringBefore('?').substringBefore('#')
        val name = path.substringAfterLast('/')
        val extension = name.substringAfterLast('.', "")
        return extension.takeIf { it.length in 2..4 && it.all(Char::isLetterOrDigit) } ?: "mp4"
    }
}
