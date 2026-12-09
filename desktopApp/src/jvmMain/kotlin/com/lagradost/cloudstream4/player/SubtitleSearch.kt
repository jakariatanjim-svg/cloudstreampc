package com.lagradost.cloudstream4.player

import com.lagradost.cloudstream4.AppPaths
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import java.util.zip.ZipInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One subtitle a site offered, before it is fetched. */
data class FoundSubtitle(val title: String, val language: String, val url: String)

/**
 * Subtitles from a site that needs no key and no account. The answer is either the subtitle
 * itself or a zip holding it, so both are unpacked into the data folder and the player is
 * handed a real file — it cannot read a zip.
 */
object SubtitleSearch {
    private const val BASE = "https://www.podnapisi.net"
    private const val AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64)"

    suspend fun search(query: String): List<FoundSubtitle> = withContext(Dispatchers.IO) {
        val address = "$BASE/subtitles/search/old?sK=" + URLEncoder.encode(query, "UTF-8")
        val xml = request(address).inputStream.use { it.readBytes().decodeToString() }

        Regex("<subtitle>(.*?)</subtitle>", RegexOption.DOT_MATCHES_ALL)
            .findAll(xml)
            .mapNotNull { match ->
                val block = match.groupValues[1]
                val path = value(block, "url") ?: return@mapNotNull null
                FoundSubtitle(
                    title = value(block, "title") ?: query,
                    language = value(block, "language").orEmpty(),
                    url = if (path.startsWith("http")) path else BASE + path
                )
            }
            .take(40)
            .toList()
    }

    suspend fun download(found: FoundSubtitle): File = withContext(Dispatchers.IO) {
        val bytes = request(found.url).inputStream.use { it.readBytes() }
        val folder = File(AppPaths.dataDir, "subtitles").also { it.mkdirs() }
        val base = found.title
            .replace(Regex("[\\\\/:*?\"<>|]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(60)
            .ifBlank { "subtitle" }

        val zipped = bytes.size > 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()

        if (!zipped) {
            return@withContext File(folder, "$base.srt").also { it.writeBytes(bytes) }
        }

        var unpacked: File? = null
        ZipInputStream(bytes.inputStream()).use { stream ->
            var entry = stream.nextEntry
            while (entry != null && entry.isDirectory) entry = stream.nextEntry
            if (entry != null) {
                val name = entry.name.substringAfterLast('/').ifBlank { "$base.srt" }
                unpacked = File(folder, name).also { target -> target.outputStream().use { stream.copyTo(it) } }
            }
        }

        unpacked ?: File(folder, "$base.srt").also { it.writeBytes(bytes) }
    }

    private fun request(address: String): HttpURLConnection =
        (URI.create(address).toURL().openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("User-Agent", AGENT)
            if (responseCode !in 200..299) error("The subtitle site answered $responseCode.")
        }

    private fun value(block: String, tag: String): String? =
        Regex("<$tag>(?:<!\\[CDATA\\[)?(.*?)(?:\\]\\]>)?</$tag>", RegexOption.DOT_MATCHES_ALL)
            .find(block)
            ?.groupValues
            ?.get(1)
            ?.trim()
            ?.takeIf { it.isNotBlank() }
}
