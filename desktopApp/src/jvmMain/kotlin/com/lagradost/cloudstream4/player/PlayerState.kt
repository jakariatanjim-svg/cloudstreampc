package com.lagradost.cloudstream4.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lagradost.cloudstream4.progress.ProgressEntry
import com.lagradost.cloudstream4.progress.WatchProgress
import com.sun.jna.Pointer
import java.awt.Canvas
import java.awt.event.ComponentAdapter
import java.awt.event.ComponentEvent
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

/** One stream inside the file: a language, a commentary, a subtitle set. */
data class MediaTrack(val id: String, val label: String)

/**
 * One playback session. The engine draws into a canvas that sits inside the app
 * window, so the stream never leaves the app and the controls below are our own.
 */
class PlayerState(private val request: PlayRequest) {
    var status by mutableStateOf<String?>(null)
        private set

    var position by mutableStateOf(0.0)
        private set

    var duration by mutableStateOf(0.0)
        private set

    var volume by mutableStateOf(100)
        private set

    var paused by mutableStateOf(false)
        private set

    var running by mutableStateOf(false)
        private set

    /** Set once the engine reaches the end, so the next episode can be fetched. */
    var ended by mutableStateOf(false)
        private set

    var audioTracks by mutableStateOf<List<MediaTrack>>(emptyList())
        private set

    var subtitleTracks by mutableStateOf<List<MediaTrack>>(emptyList())
        private set

    var currentAudio by mutableStateOf<String?>(null)
        private set

    var currentSubtitle by mutableStateOf<String?>(null)
        private set

    /** How far the subtitles and the sound sit from the picture, in seconds. */
    var subtitleDelay by mutableStateOf(0.0)
        private set

    var audioDelay by mutableStateOf(0.0)
        private set

    var speed by mutableStateOf(1.0)
        private set

    private var knownTracks = -1

    private var handle: Pointer? = null
    private var started = false
    private var timer: ScheduledExecutorService? = null
    private var lastSaved = 0L
    private var waiting = false

    /**
     * Called once the canvas that holds the video is on screen; before that there is
     * no window handle for the engine to draw into.
     */
    fun attach(canvas: Canvas) {
        if (started) return
        if (canvas.isShowing) {
            start(canvas)
            return
        }

        // The panel is updated on every recomposition, so the listener goes in once.
        if (waiting) return
        waiting = true
        canvas.addComponentListener(object : ComponentAdapter() {
            override fun componentShown(event: ComponentEvent) {
                waiting = false
                start(canvas)
            }
        })
    }

    fun togglePause() {
        if (handle == null) return
        command("cycle pause")
        paused = !paused
    }

    fun seekTo(seconds: Double) {
        if (handle == null) return
        command("seek ${"%.2f".format(seconds)} absolute")
        position = seconds
    }

    fun seekBy(seconds: Double) {
        if (handle == null) return
        command("seek ${"%.2f".format(seconds)} relative")
    }

    /** Adds an extra subtitle file and selects it. */
    fun chooseSubtitle(url: String) {
        command("sub-add ${quote(url)} select")
    }

    fun selectAudio(track: MediaTrack) {
        command("set aid ${track.id}")
        currentAudio = track.id
    }

    fun selectSubtitle(track: MediaTrack) {
        command("set sid ${track.id}")
        currentSubtitle = track.id
    }

    /** Shifts the subtitles against the picture; a release that is a little off needs this. */
    fun shiftSubtitle(by: Double) {
        subtitleDelay = (subtitleDelay + by).coerceIn(-60.0, 60.0)
        command("set sub-delay ${"%.2f".format(subtitleDelay)}")
    }

    fun shiftAudio(by: Double) {
        audioDelay = (audioDelay + by).coerceIn(-60.0, 60.0)
        command("set audio-delay ${"%.2f".format(audioDelay)}")
    }

    fun changeSpeed(value: Double) {
        speed = value.coerceIn(0.25, 4.0)
        command("set speed ${"%.2f".format(speed)}")
    }

    fun largerSubtitle() {
        command("set sub-font-size ${PlayerPrefs.stepSize(4)}")
    }

    fun smallerSubtitle() {
        command("set sub-font-size ${PlayerPrefs.stepSize(-4)}")
    }

    fun raiseSubtitle() {
        command("set sub-pos ${PlayerPrefs.stepPosition(-5)}")
    }

    fun lowerSubtitle() {
        command("set sub-pos ${PlayerPrefs.stepPosition(5)}")
    }

    fun nextSubtitleStyle() {
        command("set sub-border-style ${PlayerPrefs.nextBorder()}")
    }

    fun toggleSubtitleBold() {
        command("set sub-bold ${if (PlayerPrefs.toggleBold()) "yes" else "no"}")
    }

    /** A subtitle that was downloaded lives on disk, and is added like any extra file. */
    fun addSubtitleFile(path: String) {
        command("sub-add ${quote(path)} select")
    }

    /**
     * The engine keeps its own track list, which is the only place the real language
     * names are. The list is read again whenever its count changes, and the selected
     * track is read on every tick so a change made by mpv itself still shows.
     */
    private fun readTracks(engine: Pointer) {
        val count = MpvCore.getString(engine, "track-list/count")?.toIntOrNull() ?: 0

        if (count != knownTracks) {
            knownTracks = count
            val audio = mutableListOf<MediaTrack>()
            val subs = mutableListOf<MediaTrack>()

            for (index in 0 until count) {
                val type = MpvCore.getString(engine, "track-list/$index/type") ?: continue
                val id = MpvCore.getString(engine, "track-list/$index/id") ?: continue
                val title = MpvCore.getString(engine, "track-list/$index/title")?.takeIf { it.isNotBlank() }
                val lang = MpvCore.getString(engine, "track-list/$index/lang")?.takeIf { it.isNotBlank() }

                val label = when {
                    title != null && lang != null -> "$title ($lang)"
                    title != null -> title
                    lang != null -> lang.uppercase()
                    else -> "Track $id"
                }

                when (type) {
                    "audio" -> audio += MediaTrack(id, label)
                    "sub" -> subs += MediaTrack(id, label)
                }
            }

            audioTracks = audio
            subtitleTracks = subs
        }

        currentAudio = MpvCore.getString(engine, "aid")
        currentSubtitle = MpvCore.getString(engine, "sid")
    }

    fun changeVolume(value: Int) {
        val bounded = value.coerceIn(0, 100)
        volume = bounded
        command("set volume $bounded")
    }

    fun release() {
        storePlace()
        timer?.shutdownNow()
        timer = null
        val current = handle
        handle = null
        started = false
        running = false
        if (current != null) {
            runCatching { MpvCore.lib?.mpv_terminate_destroy(current) }
        }
    }

    private fun start(canvas: Canvas) {
        if (started) return
        started = true

        val library = MpvCore.lib
        if (library == null) {
            status = "The player engine is missing. Put libmpv-2.dll in the mpv folder of the install."
            return
        }

        val window = windowOf(canvas)
        if (window == 0L) {
            status = "Could not get a window for the video."
            return
        }

        val engine = library.mpv_create()
        if (engine == null) {
            status = "The player engine could not start."
            return
        }

        library.mpv_set_option_string(engine, "config", "no")
        library.mpv_set_option_string(engine, "vo", "gpu")
        library.mpv_set_option_string(engine, "hwdec", "auto-safe")
        library.mpv_set_option_string(engine, "wid", window.toString())
        library.mpv_set_option_string(engine, "keep-open", "no")
        library.mpv_set_option_string(engine, "bg-color", "#000000")
        // The bars and keys are ours, so the engine keeps its own ones out of the way.
        library.mpv_set_option_string(engine, "osc", "no")
        library.mpv_set_option_string(engine, "input-default-bindings", "no")
        library.mpv_set_option_string(engine, "input-vo-keyboard", "no")
        library.mpv_set_option_string(engine, "volume", volume.toString())
        // The subtitle look is ours to keep, so it is handed over before the engine reads a file.
        library.mpv_set_option_string(engine, "sub-font-size", PlayerPrefs.size.toString())
        library.mpv_set_option_string(engine, "sub-pos", PlayerPrefs.position.toString())
        library.mpv_set_option_string(engine, "sub-border-style", PlayerPrefs.border)
        library.mpv_set_option_string(engine, "sub-bold", if (PlayerPrefs.bold) "yes" else "no")

        val headers = request.headers.entries.joinToString(",") { "${it.key}: ${it.value}" }
        if (headers.isNotBlank()) {
            library.mpv_set_option_string(engine, "http-header-fields", headers)
        }
        if (request.referer.isNotBlank()) {
            library.mpv_set_option_string(engine, "referrer", request.referer)
        }

        if (library.mpv_initialize(engine) < 0) {
            runCatching { library.mpv_terminate_destroy(engine) }
            status = "The player engine refused to start."
            return
        }

        handle = engine
        running = true
        command("loadfile ${quote(request.url)}")
        startTimer()
    }

    private fun startTimer() {
        val scheduler = Executors.newSingleThreadScheduledExecutor { runnable ->
            Thread(runnable, "mpv-state").also { it.isDaemon = true }
        }
        timer = scheduler

        scheduler.scheduleAtFixedRate({
            val engine = handle ?: return@scheduleAtFixedRate
            runCatching {
                MpvCore.getDouble(engine, "time-pos")?.let { position = it }
                MpvCore.getDouble(engine, "duration")?.let { if (it > 0) duration = it }
                paused = MpvCore.getString(engine, "pause") == "yes"
                if (!ended && MpvCore.getString(engine, "eof-reached") == "yes") ended = true

                readTracks(engine)

                val now = System.currentTimeMillis()
                if (now - lastSaved > 5000) {
                    lastSaved = now
                    storePlace()
                }
            }
        }, 400, 400, TimeUnit.MILLISECONDS)

        if (request.startSeconds > 1.0) {
            scheduler.schedule({ seekTo(request.startSeconds) }, 1200, TimeUnit.MILLISECONDS)
        }

        // A subtitle cannot be attached before the stream is actually open.
        scheduler.schedule({
            val engine = handle ?: return@schedule
            request.subtitles.take(3).forEachIndexed { index, file ->
                val mode = if (index == 0) "select" else "auto"
                runCatching { MpvCore.lib?.mpv_command_string(engine, "sub-add ${quote(file.url)} $mode") }
            }
        }, 1500, TimeUnit.MILLISECONDS)
    }

    /**
     * Writes the current place so the title shows up under continue watching. Nothing
     * leaves the machine; the file sits in the data folder.
     */
    private fun storePlace() {
        if (request.provider.isBlank() || request.titleUrl.isBlank()) return
        if (position <= 1.0) return

        WatchProgress.record(
            ProgressEntry(
                provider = request.provider,
                titleUrl = request.titleUrl,
                title = request.title,
                posterUrl = request.posterUrl,
                episodeData = request.episodeData,
                episodeLabel = request.episodeLabel,
                position = position,
                duration = duration,
            )
        )
    }

    private fun command(text: String) {
        val engine = handle ?: return
        runCatching { MpvCore.lib?.mpv_command_string(engine, text) }
    }

    /**
     * The window handle of an AWT canvas, which is where the engine paints. Both steps
     * are reflective because the peer and its package are closed to us otherwise.
     */
    private fun windowOf(canvas: Canvas): Long = runCatching {
        val peer = Canvas::class.java.getMethod("getPeer").invoke(canvas) ?: return 0L
        val handle = peer.javaClass.getMethod("getHWnd")
        handle.isAccessible = true
        (handle.invoke(peer) as Number).toLong()
    }.getOrDefault(0L)

    private fun quote(value: String): String =
        "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
}
