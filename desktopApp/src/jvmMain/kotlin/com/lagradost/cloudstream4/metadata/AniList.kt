package com.lagradost.cloudstream4.metadata

import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** What a title looks like on AniList. Only used to fill in a details page. */
data class MediaInfo(
    val title: String?,
    val altTitles: List<String>,
    val description: String?,
    val cover: String?,
    val banner: String?,
    val year: Int?,
    val score: Int?,
    val episodes: Int?,
    val format: String?,
    val status: String?,
    val genres: List<String>,
    val studios: List<String>,
)

/**
 * AniList answers without an account and without a key, which is why it is the one
 * metadata source here. It only decorates a title; nothing is written back to it.
 */
object AniList {
    private const val ENDPOINT = "https://graphql.anilist.co"

    private val client: HttpClient by lazy {
        HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()
    }

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val lock = Any()
    private val cache = mutableMapOf<String, MediaInfo>()

    private val query = """
        query (${'$'}search: String) {
          Media(search: ${'$'}search, type: ANIME) {
            title { romaji english native }
            description(asHtml: false)
            coverImage { extraLarge large }
            bannerImage
            seasonYear
            averageScore
            episodes
            format
            status
            genres
            studios(isMain: true) { nodes { name } }
          }
        }
    """.trimIndent()

    suspend fun find(title: String): MediaInfo? = withContext(Dispatchers.IO) {
        val key = title.trim().lowercase()
        if (key.isEmpty()) return@withContext null

        synchronized(lock) { cache[key] }?.let { return@withContext it }

        val found = request(title.trim()) ?: return@withContext null
        synchronized(lock) { cache[key] = found }
        found
    }

    private fun request(title: String): MediaInfo? = runCatching {
        val body = buildJsonObject {
            put("query", query)
            putJsonObject("variables") { put("search", title) }
        }.toString()

        val request = HttpRequest.newBuilder(URI.create(ENDPOINT))
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .timeout(Duration.ofSeconds(15))
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build()

        val response = client.send(request, HttpResponse.BodyHandlers.ofString())
        if (response.statusCode() != 200) return null

        parse(json.parseToJsonElement(response.body()).jsonObject)
    }.getOrNull()

    private fun parse(root: JsonObject): MediaInfo? {
        val media = root["data"]?.jsonObject?.get("Media")?.jsonObject ?: return null

        fun text(key: String): String? = media[key]?.jsonPrimitive?.contentOrNull
        fun number(key: String): Int? = text(key)?.toIntOrNull()

        val titles = media["title"]?.jsonObject
        val names = listOfNotNull(
            titles?.get("romaji")?.jsonPrimitive?.contentOrNull,
            titles?.get("english")?.jsonPrimitive?.contentOrNull,
            titles?.get("native")?.jsonPrimitive?.contentOrNull,
        )

        val cover = media["coverImage"]?.jsonObject?.let { image ->
            image["extraLarge"]?.jsonPrimitive?.contentOrNull
                ?: image["large"]?.jsonPrimitive?.contentOrNull
        }

        val genres = media["genres"]?.jsonArray
            ?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()

        val studios = media["studios"]?.jsonObject?.get("nodes")?.jsonArray
            ?.mapNotNull { it.jsonObject["name"]?.jsonPrimitive?.contentOrNull }.orEmpty()

        return MediaInfo(
            title = names.firstOrNull(),
            altTitles = names.drop(1),
            description = plain(text("description")),
            cover = cover,
            banner = text("bannerImage"),
            year = number("seasonYear"),
            score = number("averageScore"),
            episodes = number("episodes"),
            format = text("format"),
            status = text("status"),
            genres = genres,
            studios = studios,
        )
    }

    /** Descriptions arrive with markup in them; the page shows plain text. */
    private fun plain(text: String?): String? = text
        ?.replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
        ?.replace(Regex("<[^>]+>"), "")
        ?.replace("&quot;", "\"")
        ?.replace("&#039;", "'")
        ?.replace("&amp;", "&")
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
}
