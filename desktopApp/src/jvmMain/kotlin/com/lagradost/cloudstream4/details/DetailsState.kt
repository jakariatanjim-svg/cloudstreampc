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

/**
 * A stream chosen for playback, handed to the in-app player together with what it
 * needs to open it.
 */
data class PlayRequest(
    val title: String,
    val link: ExtractorLink,
    val subtitles: List<SubtitleFile>,
)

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

    var loading by mutableStateOf(false)
        private set

    var collecting by mutableStateOf(false)
        private set

    var status by mutableStateOf<String?>(null)
        private set

    private var provider: MainAPI? = null

    suspend fun open(api: MainAPI, url: String) {
        provider = api
        loading = true
        status = null
        links = emptyList()
        subtitles = emptyList()
        try {
            val loaded = api.load(url)
            if (loaded == null) {
                status = "${api.name} could not load this title."
                return
            }
            response = loaded
            entries = playableOf(loaded)
            if (entries.isEmpty()) status = "This provider returned nothing to play."
        } catch (t: Throwable) {
            status = "${api.name}: ${t.message ?: t::class.simpleName}"
        } finally {
            loading = false
        }
    }

    suspend fun collectLinks(entry: Playable) {
        val api = provider ?: return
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
        val title = response?.name ?: link.name
        return PlayRequest(title, link, subtitles)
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
