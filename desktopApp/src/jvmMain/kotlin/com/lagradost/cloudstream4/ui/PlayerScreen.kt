package com.lagradost.cloudstream4.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.SwingPanel
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import com.lagradost.cloudstream3.SubtitleFile
import org.jetbrains.compose.resources.DrawableResource
import com.lagradost.cloudstream4.generated.resources.Res
import com.lagradost.cloudstream4.generated.resources.ic_back
import com.lagradost.cloudstream4.generated.resources.ic_audio
import com.lagradost.cloudstream4.generated.resources.ic_pause
import com.lagradost.cloudstream4.generated.resources.ic_subtitles
import com.lagradost.cloudstream4.generated.resources.ic_play
import com.lagradost.cloudstream4.generated.resources.ic_volume
import com.lagradost.cloudstream4.player.PlayRequest
import com.lagradost.cloudstream4.player.MediaTrack
import com.lagradost.cloudstream4.player.PlayerState
import java.awt.Canvas
import org.jetbrains.compose.resources.painterResource

private val BarColor = Color(0xFF101014)

/**
 * Plays a stream inside the app window. The engine paints into a canvas that takes the
 * top of the window; the bar underneath is the whole player interface.
 *
 * The canvas is a real window of its own inside ours, so nothing can be drawn over it:
 * everything the player needs to show sits under it, in the bar.
 */
@Composable
fun PlayerScreen(request: PlayRequest, onClose: () -> Unit) {
    val state = remember(request) { PlayerState(request) }
    val focus = remember { FocusRequester() }

    DisposableEffect(state) {
        onDispose { state.release() }
    }

    LaunchedEffect(state) {
        state.changeVolume(state.volume)
        focus.requestFocus()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focus)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Spacebar -> {
                        state.togglePause(); true
                    }

                    Key.DirectionLeft -> {
                        state.seekBy(-10.0); true
                    }

                    Key.DirectionRight -> {
                        state.seekBy(10.0); true
                    }

                    Key.DirectionUp -> {
                        state.changeVolume(state.volume + 5); true
                    }

                    Key.DirectionDown -> {
                        state.changeVolume(state.volume - 5); true
                    }

                    Key.Escape -> {
                        onClose(); true
                    }

                    else -> false
                }
            }
    ) {
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            SwingPanel(
                background = Color.Black,
                modifier = Modifier.fillMaxSize(),
                factory = {
                    Canvas().also { canvas ->
                        canvas.background = java.awt.Color.BLACK
                        // Keys stay with our bar; the engine keeps its own bindings off.
                        canvas.isFocusable = false
                    }
                },
                update = { canvas -> state.attach(canvas) }
            )
        }

        state.status?.let { message ->
            Text(
                text = message,
                color = Color.White,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(BarColor)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            )
        }

        PlayerBar(state, request, onClose)
    }
}

@Composable
private fun PlayerBar(state: PlayerState, request: PlayRequest, onClose: () -> Unit) {
    var scrubbing by remember { mutableStateOf<Float?>(null) }
    var subtitles by remember { mutableStateOf(false) }
    val length = state.duration.coerceAtLeast(0.0)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(BarColor)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        IconButton(onClick = onClose) {
            Icon(
                painter = painterResource(Res.drawable.ic_back),
                contentDescription = "Close player",
                tint = Color.White
            )
        }

        if (state.audioTracks.size > 1) {
            TrackMenu(
                icon = Res.drawable.ic_audio,
                description = "Audio",
                tracks = state.audioTracks,
                current = state.currentAudio,
                onPick = { state.selectAudio(it) }
            )
        }

        if (state.subtitleTracks.isNotEmpty() || request.subtitles.isNotEmpty()) {
            TrackMenu(
                icon = Res.drawable.ic_subtitles,
                description = "Subtitles",
                tracks = state.subtitleTracks,
                current = state.currentSubtitle,
                onPick = { state.selectSubtitle(it) },
                extras = request.subtitles,
                onExtra = { state.chooseSubtitle(it.url) }
            )
        }

        IconButton(onClick = { state.togglePause() }, enabled = state.running) {
            Icon(
                painter = painterResource(
                    if (state.paused) Res.drawable.ic_play else Res.drawable.ic_pause
                ),
                contentDescription = if (state.paused) "Play" else "Pause",
                tint = Color.White
            )
        }

        Text(
            text = clock(scrubbing?.toDouble() ?: state.position),
            color = Color.White,
            style = MaterialTheme.typography.labelMedium
        )

        Slider(
            value = (scrubbing ?: state.position.toFloat()).coerceIn(0f, length.toFloat().coerceAtLeast(0.1f)),
            onValueChange = { scrubbing = it },
            onValueChangeFinished = {
                scrubbing?.let { state.seekTo(it.toDouble()) }
                scrubbing = null
            },
            valueRange = 0f..(length.toFloat().coerceAtLeast(0.1f)),
            enabled = length > 0,
            modifier = Modifier.weight(1f)
        )

        Text(
            text = clock(length),
            color = Color.White,
            style = MaterialTheme.typography.labelMedium
        )

        Icon(
            painter = painterResource(Res.drawable.ic_volume),
            contentDescription = "Volume",
            tint = Color.White,
            modifier = Modifier.size(20.dp)
        )

        Slider(
            value = state.volume.toFloat(),
            onValueChange = { state.changeVolume(it.toInt()) },
            valueRange = 0f..100f,
            modifier = Modifier.width(110.dp)
        )
    }
}

/** A bar icon that opens the tracks the engine reports, with any extra files beside them. */
@Composable
private fun TrackMenu(
    icon: DrawableResource,
    description: String,
    tracks: List<MediaTrack>,
    current: String?,
    onPick: (MediaTrack) -> Unit,
    extras: List<SubtitleFile> = emptyList(),
    onExtra: (SubtitleFile) -> Unit = {},
) {
    var open by remember { mutableStateOf(false) }

    Box {
        IconButton(onClick = { open = true }) {
            Icon(
                painter = painterResource(icon),
                contentDescription = description,
                tint = if (current != null && current != "no") Color.White else Color.White.copy(alpha = 0.6f)
            )
        }

        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            tracks.forEach { track ->
                DropdownMenuItem(
                    text = { Text(if (track.id == current) "• ${track.label}" else track.label) },
                    onClick = {
                        open = false
                        onPick(track)
                    }
                )
            }

            if (extras.isNotEmpty()) {
                extras.forEach { file ->
                    DropdownMenuItem(
                        text = { Text(file.lang.ifBlank { "Extra subtitle" }) },
                        onClick = {
                            open = false
                            onExtra(file)
                        }
                    )
                }
            }
        }
    }
}

internal fun clock(seconds: Double): String {
    if (seconds.isNaN() || seconds <= 0) return "00:00"
    val total = seconds.toLong()
    val hours = total / 3600
    val minutes = (total % 3600) / 60
    val rest = total % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, rest)
    else "%02d:%02d".format(minutes, rest)
}
