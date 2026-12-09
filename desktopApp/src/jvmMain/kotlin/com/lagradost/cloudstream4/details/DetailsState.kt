package com.lagradost.cloudstream4.details

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lagradost.cloudstream3.AnimeLoadResponse
import com.lagradost.cloudstream3.Episode
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MovieLoadResponse
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvSeriesLoadResponse
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream4.download.DownloadRequest
import com.lagradost.cloudstream4.metadata.AniList
import com.lagradost.cloudstream4.metadata.MediaInfo
import com.lagradost.cloudstream4.player.PlayRequest
import com.lagradost.cloudstream4.progress.ProgressEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One thing that can be handed to a player: a movie, an episode, an OVA. */
data class Playable(val label: String, val data: String)

class DetailsState {
    var response by mutableStateOf<LoadResponse?>(null)
        private set

    var entries by mutableStateOf<List<Playable>>(emptyList())
        private set

    var links by mutableStateOf<List<ExtractorLink>>(emptyList())
        private set

    var subtitles by mutableStateOf<List<SubtitleFile>>(emptyList())
        private set

    var media by mutableStateOf<MediaInfo?>(null)
        private set

    /** Set when a saved place could be picked up again; the screen plays it once. */
    var resume by mutableStateOf<PlayRequest?>(null)
        private set

    var loading by mutableStateOf(false)
        private set

    var collecting by mutableStateOf(false)
        private set

    var status by mutableStateOf<String?>(null)
        private set

    private var provider: MainAPI? = null
    private var titleUrl: String = ""
    private var posterUrl: String? = null
    private var chosen: Playable? = null

    suspend fun open(api: MainAPI, url: String, saved: ProgressEntry? = null) {
        provider = api
        titleUrl = url
        posterUrl = saved?.posterUrl
        loading = true
        status = null
        links = emptyList()
        subtitles = emptyList()
        media = null
        chosen = null

        try {
            val loaded = api.load(url)
            if (loaded == null) {
                status = "${api.name} could not load this title."
                return
            }

            response = loaded
            posterUrl = loaded.posterUrl ?: posterUrl
            entries = playableOf(loaded)
            if (entries.isEmpty()) status = "This provider returned nothing to play."

            // Metadata is decoration: a provider that already knows its title works without it.
            media = withContext(Dispatchers.IO) {
                runCatching { AniList.find(loaded.name) }.getOrNull()
            }

            if (saved != null) resumeAt(saved)
        } catch (t: Throwable) {
            status = "${api.name}: ${t.message ?: t::class.simpleName}"
        } finally {
            loading = false
        }
    }

    suspend fun collectLinks(entry: Playable) {
        val api = provider ?: return
        chosen = entry
        collecting = true
        status = null
        links = emptyList()
        subtitles = emptyList()

        try {
            val found = mutableListOf<ExtractorLink>()
            val files = mutableListOf<SubtitleFile>()

            api.loadLinks(entry.data, false, { files += it }, { found += it })

            links = found.sortedByDescending { it.quality }
            subtitles = files
            if (links.isEmpty()) status = "No playable link was returned."
        } catch (t: Throwable) {
            status = "${api.name}: ${t.message ?: t::class.simpleName}"
        } finally {
            collecting = false
        }
    }

    fun request(link: ExtractorLink): PlayRequest {
        val entry = chosen
        val built = PlayRequest(
            title = response?.name ?: link.name,
            url = link.url,
            referer = link.referer,
            headers = link.headers,
            subtitles = subtitles,
            provider = provider?.name.orEmpty(),
            titleUrl = titleUrl,
            posterUrl = posterUrl,
            episodeData = entry?.data ?: titleUrl,
            episodeLabel = entry?.label.orEmpty(),
        )

        return built.copy(next = { nextAfter(built) })
    }

    /**
     * Loads the links for the episode that follows, so the player can carry on without a trip
     * back to the title page. The end of the list returns nothing.
     */
    private suspend fun nextAfter(current: PlayRequest): PlayRequest? {
        val index = entries.indexOfFirst { it.data == current.episodeData }
        if (index < 0 || index + 1 >= entries.size) return null

        collectLinks(entries[index + 1])
        val link = links.firstOrNull() ?: return null
        return request(link)
    }

    fun downloadRequest(link: ExtractorLink): DownloadRequest = DownloadRequest(
        provider = provider?.name.orEmpty(),
        titleUrl = titleUrl,
        title = response?.name ?: link.name,
        posterUrl = posterUrl,
        episodeLabel = chosen?.label.orEmpty(),
        url = link.url,
        referer = link.referer,
        headers = link.headers,
        quality = link.quality,
    )

    fun clearResume() {
        resume = null
    }

    /** Opens the saved episode again and asks for the same place in it. */
    private suspend fun resumeAt(saved: ProgressEntry) {
        val entry = entries.firstOrNull { it.data == saved.episodeData } ?: return
        collectLinks(entry)
        val link = links.firstOrNull() ?: return
        resume = request(link).copy(startSeconds = saved.position)
    }

    private fun playableOf(loaded: LoadResponse): List<Playable> = when (loaded) {
        is TvSeriesLoadResponse -> loaded.episodes.map { Playable(labelOf(it), it.data) }
        is AnimeLoadResponse -> loaded.episodes.flatMap { (dub, episodes) ->
            episodes.map { Playable("${dub.name} • ${labelOf(it)}", it.data) }
        }

        is MovieLoadResponse -> listOf(Playable("Play movie", loaded.dataUrl))
        else -> emptyList()
    }

    private fun labelOf(episode: Episode): String {
        val number = buildString {
            episode.season?.let { append("S$it") }
            episode.episode?.let { append("E$it") }
        }
        val title = episode.name.orEmpty()
        return when {
            number.isNotBlank() && title.isNotBlank() -> "$number • $title"
            number.isNotBlank() -> number
            title.isNotBlank() -> title
            else -> episode.data
        }
    }
}
