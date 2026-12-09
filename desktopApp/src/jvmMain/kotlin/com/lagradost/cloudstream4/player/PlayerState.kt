package com.lagradost.cloudstream4.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lagradost.cloudstream4.details.PlayRequest
import com.sun.jna.Pointer
import java.awt.Canvas
import java.awt.event.ComponentAdapter
import java.awt.event.ComponentEvent
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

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

    private var handle: Pointer? = null
    private var started = false
    private var timer: ScheduledExecutorService? = null

    /**
     * Called once the canvas that holds the video is on screen; before that there is
     * no window handle for the engine to draw into.
     */
    fun attach(canvas: Canvas) {
        if (started) return
        if (canvas.isShowing) {
            start(canvas)
        } else {
            canvas.addComponentListener(object : ComponentAdapter() {
                override fun componentShown(event: ComponentEvent) {
                    start(canvas)
                }
            })
        }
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

    fun changeVolume(value: Int) {
        val bounded = value.coerceIn(0, 100)
        volume = bounded
        command("set volume $bounded")
    }

    fun release() {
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

        val link = request.link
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

        val headers = link.headers.entries.joinToString(",") { "${it.key}: ${it.value}" }
        if (headers.isNotBlank()) {
            library.mpv_set_option_string(engine, "http-header-fields", headers)
        }
        if (link.referer.isNotBlank()) {
            library.mpv_set_option_string(engine, "referrer", link.referer)
        }

        if (library.mpv_initialize(engine) < 0) {
            runCatching { library.mpv_terminate_destroy(engine) }
            status = "The player engine refused to start."
            return
        }

        handle = engine
        running = true
        command("loadfile ${quote(link.url)}")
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
            }
        }, 400, 400, TimeUnit.MILLISECONDS)

        // A subtitle cannot be attached before the stream is actually open.
        scheduler.schedule({
            val engine = handle ?: return@schedule
            request.subtitles.take(3).forEachIndexed { index, file ->
                val mode = if (index == 0) "select" else "auto"
                runCatching { MpvCore.lib?.mpv_command_string(engine, "sub-add ${quote(file.url)} $mode") }
            }
        }, 1500, TimeUnit.MILLISECONDS)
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
