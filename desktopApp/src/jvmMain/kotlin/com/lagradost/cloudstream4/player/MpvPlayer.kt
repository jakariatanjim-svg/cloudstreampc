package com.lagradost.cloudstream4.player

import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream4.AppPaths
import java.io.File

/**
 * Hands a resolved stream to mpv. The bundled copy is looked for first so an
 * install carries its own player, and a system mpv is only used as a fallback.
 */
object MpvPlayer {
    private const val EXE = "mpv.exe"

    fun locate(): File? {
        val bundled = listOf(
            File(AppPaths.installDir, "mpv/$EXE"),
            File(AppPaths.dataDir, "players/$EXE"),
        )
        bundled.firstOrNull { it.isFile }?.let { return it }

        return System.getenv("PATH")
            .orEmpty()
            .split(File.pathSeparator)
            .filter { it.isNotBlank() }
            .map { File(it, EXE) }
            .firstOrNull { it.isFile }
    }

    fun play(link: ExtractorLink, subtitles: List<SubtitleFile>, title: String): String {
        val mpv = locate()
            ?: return "mpv was not found. Put mpv.exe in data/players, or install mpv on this PC."

        val command = mutableListOf(
            mpv.absolutePath,
            "--no-config",
            "--hwdec=auto-safe",
            "--force-window=yes",
            "--force-media-title=$title",
        )

        if (link.referer.isNotBlank()) command += "--referrer=${link.referer}"
        if (link.headers.isNotEmpty()) {
            val headers = link.headers.entries.joinToString(",") { "${it.key}: ${it.value}" }
            command += "--http-header-fields=$headers"
        }
        subtitles.take(5).forEach { file -> command += "--sub-file=${file.url}" }
        command += link.url

        return runCatching {
            ProcessBuilder(command).start()
            "Playing in mpv."
        }.getOrElse { "Could not start mpv: ${it.message}" }
    }
}
