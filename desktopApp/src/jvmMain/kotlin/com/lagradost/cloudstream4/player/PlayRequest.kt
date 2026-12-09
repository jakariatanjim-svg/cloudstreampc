package com.lagradost.cloudstream4.player

import com.lagradost.cloudstream3.SubtitleFile

/**
 * Everything the player needs, in its own terms: a stream from a provider, or a file
 * that is already on disk. The player never sees provider classes.
 */
data class PlayRequest(
    val title: String,
    val url: String,
    val referer: String = "",
    val headers: Map<String, String> = emptyMap(),
    val subtitles: List<SubtitleFile> = emptyList(),
    val provider: String = "",
    val titleUrl: String = "",
    val posterUrl: String? = null,
    val episodeData: String = "",
    val episodeLabel: String = "",
    val startSeconds: Double = 0.0,
    /** The episode that follows this one, worked out only when this one ends. */
    val next: (suspend () -> PlayRequest?)? = null,
) {
    /** A file that is already downloaded is played as it sits, with no headers at all. */
    val isLocal: Boolean
        get() = !url.startsWith("http", ignoreCase = true)
}
