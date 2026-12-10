package com.lagradost.cloudstream4.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.SwingPanel
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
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
import com.lagradost.cloudstream4.player.FoundSubtitle
import com.lagradost.cloudstream4.player.PlayRequest
import com.lagradost.cloudstream4.player.MediaTrack
import com.lagradost.cloudstream4.player.PlayerPrefs
import com.lagradost.cloudstream4.player.PlayerState
import com.lagradost.cloudstream4.player.SubtitleSearch
import java.awt.Canvas
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource

private val BarColor = Color(0xFF0B0B0F)

/**
 * Plays a stream inside the app window. The engine paints into a canvas that takes the
 * top of the window; the bar underneath is the whole player interface.
 *
 * The canvas is a real window of its own inside ours, so nothing can be drawn over it:
 * everything the player needs to show sits under it, in the bar.
 */
@Composable
fun PlayerScreen(request: PlayRequest, onClose: () -> Unit, onEnded: () -> Unit = {}) {
    val state = remember(request) { PlayerState(request) }
    val focus = remember { FocusRequester() }

    DisposableEffect(state) {
        onDispose { state.release() }
    }

    LaunchedEffect(state) {
        state.changeVolume(state.volume)
        focus.requestFocus()
    }

    LaunchedEffect(state.ended) {
        if (state.ended) onEnded()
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

        PlayerBar(state, request, onClose)
    }
}

/**
 * The whole player interface. The engine paints into its own window, so nothing can be
 * drawn on top of the picture; the controls live in a panel underneath it instead, laid
 * out the way a desktop player is: a timeline, then the controls and the title.
 */
@Composable
private fun PlayerBar(state: PlayerState, request: PlayRequest, onClose: () -> Unit) {
    var scrubbing by remember { mutableStateOf<Float?>(null) }
    var finding by remember { mutableStateOf(false) }
    val length = state.duration.coerceAtLeast(0.0)
    val shown = scrubbing?.toDouble() ?: state.position
    val remaining = length - shown

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(BarColor)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        state.status?.let { message ->
            Text(
                text = message,
                color = Color(0xFFFFB86B),
                style = MaterialTheme.typography.bodySmall
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = clock(shown),
                color = Color.White.copy(alpha = 0.78f),
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.width(58.dp)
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
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Color.White.copy(alpha = 0.9f),
                    inactiveTrackColor = Color.White.copy(alpha = 0.22f),
                    disabledThumbColor = Color.White.copy(alpha = 0.4f),
                    disabledActiveTrackColor = Color.White.copy(alpha = 0.3f),
                    disabledInactiveTrackColor = Color.White.copy(alpha = 0.15f)
                ),
                modifier = Modifier.weight(1f)
            )

            Text(
                text = if (remaining > 0) "-${clock(remaining)}" else clock(length),
                color = Color.White.copy(alpha = 0.78f),
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.width(58.dp)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            IconButton(onClick = onClose) {
                Icon(
                    painter = painterResource(Res.drawable.ic_back),
                    contentDescription = "Close player",
                    tint = Color.White
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = request.title,
                    color = Color.White,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (request.episodeLabel.isNotBlank()) {
                    Text(
                        text = request.episodeLabel,
                        color = Color.White.copy(alpha = 0.6f),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            SeekButton(-10) { state.seekBy(-10.0) }

            PlayButton(paused = state.paused, enabled = state.running) { state.togglePause() }

            SeekButton(10) { state.seekBy(10.0) }

            Icon(
                painter = painterResource(Res.drawable.ic_volume),
                contentDescription = "Volume",
                tint = Color.White.copy(alpha = 0.8f),
                modifier = Modifier.size(20.dp)
            )

            Slider(
                value = state.volume.toFloat(),
                onValueChange = { state.changeVolume(it.toInt()) },
                valueRange = 0f..100f,
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Color.White.copy(alpha = 0.75f),
                    inactiveTrackColor = Color.White.copy(alpha = 0.22f)
                ),
                modifier = Modifier.width(96.dp)
            )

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

            TextButton(onClick = { state.changeSpeed(nextSpeed(state.speed)) }) {
                Text(
                    text = "${trimSpeed(state.speed)}x",
                    color = Color.White,
                    style = MaterialTheme.typography.labelLarge
                )
            }

            OptionsMenu(
                state = state,
                onFindSubtitles = { finding = true },
                onSubtitleFile = {
                    val file = FileDialogs.openSubtitle()
                    if (file != null) state.addSubtitleFile(file.absolutePath)
                }
            )
        }
    }

    if (finding) {
        SubtitleFinder(
            initial = request.title,
            onPick = { path -> state.addSubtitleFile(path) },
            onClose = { finding = false }
        )
    }
}

/** The round control in the middle of the bar, white on the dark panel. */
@Composable
private fun PlayButton(paused: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(if (enabled) Color.White else Color.White.copy(alpha = 0.35f))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(if (paused) Res.drawable.ic_play else Res.drawable.ic_pause),
            contentDescription = if (paused) "Play" else "Pause",
            tint = Color(0xFF101014),
            modifier = Modifier.size(24.dp)
        )
    }
}

/** A quiet text button for the two ten second jumps. */
@Composable
private fun SeekButton(seconds: Int, onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Text(
            text = if (seconds < 0) "-${-seconds}s" else "+${seconds}s",
            color = Color.White.copy(alpha = 0.85f),
            style = MaterialTheme.typography.labelLarge
        )
    }
}

private val SPEEDS = listOf(0.5, 0.75, 1.0, 1.25, 1.5, 2.0)

private fun nextSpeed(current: Double): Double {
    val index = SPEEDS.indexOfFirst { it > current + 0.001 }
    return if (index >= 0) SPEEDS[index] else SPEEDS.first()
}

private fun trimSpeed(value: Double): String =
    if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()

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

/** Speed, and the two delays that fix a release which is out of step. */
@Composable
private fun OptionsMenu(
    state: PlayerState,
    onFindSubtitles: () -> Unit,
    onSubtitleFile: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }

    Box {
        TextButton(onClick = { open = true }) {
            Text(text = "More", color = Color.White)
        }

        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text("Subtitle delay ${"%+.1f".format(state.subtitleDelay)}s") },
                onClick = {},
                enabled = false
            )
            DropdownMenuItem(
                text = { Text("Subtitles later by 0.5s") },
                onClick = { state.shiftSubtitle(0.5) }
            )
            DropdownMenuItem(
                text = { Text("Subtitles earlier by 0.5s") },
                onClick = { state.shiftSubtitle(-0.5) }
            )

            DropdownMenuItem(
                text = { Text("Sound delay ${"%+.1f".format(state.audioDelay)}s") },
                onClick = {},
                enabled = false
            )
            DropdownMenuItem(
                text = { Text("Sound later by 0.5s") },
                onClick = { state.shiftAudio(0.5) }
            )
            DropdownMenuItem(
                text = { Text("Sound earlier by 0.5s") },
                onClick = { state.shiftAudio(-0.5) }
            )

            DropdownMenuItem(
                text = { Text("Subtitles bigger") },
                onClick = { state.largerSubtitle() }
            )
            DropdownMenuItem(
                text = { Text("Subtitles smaller") },
                onClick = { state.smallerSubtitle() }
            )
            DropdownMenuItem(
                text = { Text("Subtitles higher") },
                onClick = { state.raiseSubtitle() }
            )
            DropdownMenuItem(
                text = { Text("Subtitles lower") },
                onClick = { state.lowerSubtitle() }
            )
            DropdownMenuItem(
                text = { Text("Subtitle style: ${PlayerPrefs.border}") },
                onClick = { state.nextSubtitleStyle() }
            )
            DropdownMenuItem(
                text = { Text(if (PlayerPrefs.bold) "Bold subtitles: on" else "Bold subtitles: off") },
                onClick = { state.toggleSubtitleBold() }
            )

            DropdownMenuItem(
                text = { Text("Find subtitles...") },
                onClick = {
                    open = false
                    onFindSubtitles()
                }
            )
            DropdownMenuItem(
                text = { Text("Subtitle file from the disk...") },
                onClick = {
                    open = false
                    onSubtitleFile()
                }
            )
        }
    }
}

/** Searches a subtitle site and hands the chosen file to the player. */
@Composable
private fun SubtitleFinder(initial: String, onPick: (String) -> Unit, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf(initial) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var found by remember { mutableStateOf<List<FoundSubtitle>>(emptyList()) }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Find subtitles") },
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        singleLine = true,
                        label = { Text("Title") },
                        modifier = Modifier.width(260.dp)
                    )
                    TextButton(
                        enabled = !busy && text.isNotBlank(),
                        onClick = {
                            busy = true
                            message = null
                            scope.launch {
                                val list = runCatching { SubtitleSearch.search(text) }
                                    .onFailure { message = it.message ?: "The search failed." }
                                    .getOrDefault(emptyList())
                                found = list
                                busy = false
                                if (list.isEmpty() && message == null) message = "Nothing found."
                            }
                        }
                    ) { Text(if (busy) "Working..." else "Search") }
                }

                message?.let { line ->
                    Text(
                        text = line,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                LazyColumn(modifier = Modifier.heightIn(max = 300.dp)) {
                    items(found) { item ->
                        TextButton(
                            enabled = !busy,
                            onClick = {
                                busy = true
                                scope.launch {
                                    val file = runCatching { SubtitleSearch.download(item) }
                                        .onFailure { message = it.message ?: "The download failed." }
                                        .getOrNull()
                                    busy = false
                                    if (file != null) {
                                        onPick(file.absolutePath)
                                        onClose()
                                    }
                                }
                            }
                        ) { Text("${item.title} · ${item.language}") }
                    }
                }
            }
        }
    )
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
