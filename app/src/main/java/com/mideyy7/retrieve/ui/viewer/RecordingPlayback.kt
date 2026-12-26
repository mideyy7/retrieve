package com.mideyy7.retrieve.ui.viewer

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.mideyy7.retrieve.R
import com.mideyy7.retrieve.ui.components.timestamp
import com.mideyy7.retrieve.ui.theme.Mono
import com.mideyy7.retrieve.ui.theme.moduleColor
import io.github.mideyy7.recite.Transcript
import io.github.mideyy7.recite.Word
import io.github.mideyy7.recite.compose.ReciteStyle
import io.github.mideyy7.recite.compose.ReciteTranscript
import io.github.mideyy7.recite.compose.rememberReciteState
import kotlinx.coroutines.delay

private const val SKIP_MS = 10_000L
private val SPEEDS = listOf(1f, 1.25f, 1.5f, 2f, 0.75f)
private val WORD = Regex("[\\p{L}\\p{N}]+")

/** What the viewer knows about a recording that can be played; grows while it is transcribed. */
data class RecordingState(
    val transcript: Transcript = Transcript.Empty,
    /** Percent transcribed, or null when finished. */
    val transcribing: Int? = null,
    /** Some word times are worked out from caption lines, not measured from the audio. */
    val estimated: Boolean = false,
)

fun recordingPlayer(context: Context, audio: Uri, startMs: Long, play: Boolean): Player =
    ExoPlayer.Builder(context)
        .setSeekBackIncrementMs(SKIP_MS)
        .setSeekForwardIncrementMs(SKIP_MS)
        // Pauses for calls and other apps, and when headphones are pulled out.
        .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(), true)
        .setHandleAudioBecomingNoisy(true)
        .build()
        .apply {
            setMediaItem(MediaItem.fromUri(audio), startMs)
            playWhenReady = play
            prepare()
        }

/** A recording being played: its transcript, following the audio, above the player controls. */
@Composable
fun RecordingPlayback(player: Player, recording: RecordingState, module: String, terms: Set<String>, modifier: Modifier = Modifier) {
    val accent = moduleColor(module)
    val state = rememberReciteState(player, recording.transcript)
    val text = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface)
    val style = remember(accent, text) {
        ReciteStyle(textStyle = text.copy(lineHeight = text.fontSize * 1.65f), currentWordBackground = accent.accent, markedWordBackground = accent.container)
    }
    val isMarked = remember(terms) {
        { word: Word -> terms.isNotEmpty() && WORD.findAll(word.text.lowercase()).any { it.value in terms } }
    }
    Column(modifier.fillMaxSize()) {
        ReciteTranscript(state, Modifier.weight(1f).fillMaxWidth(), style = style, contentPadding = PaddingValues(20.dp), isMarked = isMarked)
        val note = when {
            recording.transcribing != null && recording.transcript.words.isEmpty() -> "Writing captions. The first will appear shortly, and you can listen meanwhile."
            recording.transcribing != null -> "Writing captions, ${recording.transcribing}%"
            recording.estimated -> "Word timing is approximate"
            else -> null
        }
        if (note != null) {
            Text(
                note, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            )
        }
        PlayerBar(player)
    }
}

@Composable
private fun PlayerBar(player: Player) {
    var playing by remember(player) { mutableStateOf(player.playWhenReady) }
    var speed by remember(player) { mutableFloatStateOf(player.playbackParameters.speed) }
    var duration by remember(player) { mutableLongStateOf(0L) }
    var error by remember(player) { mutableStateOf<String?>(null) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                playing = player.playWhenReady && player.playbackState != Player.STATE_ENDED
                speed = player.playbackParameters.speed
                duration = player.duration.coerceAtLeast(0) // unknown is negative
            }

            override fun onPlayerErrorChanged(e: PlaybackException?) {
                error = e?.let { "This recording can't be played. The file may have been moved or deleted." }
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    val position by produceState(player.currentPosition, player) {
        while (true) {
            value = player.currentPosition
            delay(250)
        }
    }
    var dragged by remember { mutableStateOf<Float?>(null) }

    Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 2.dp) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            val shown = dragged?.toLong() ?: position
            Slider(
                value = shown.toFloat().coerceIn(0f, maxOf(duration, 1).toFloat()),
                onValueChange = { dragged = it },
                onValueChangeFinished = {
                    dragged?.let { player.seekTo(it.toLong()) }
                    dragged = null
                },
                valueRange = 0f..maxOf(duration, 1).toFloat(),
                enabled = duration > 0,
                modifier = Modifier.semantics {
                    contentDescription = "Position in the recording"
                    stateDescription = timestamp(shown)
                },
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${timestamp(shown)} / ${timestamp(duration)}", style = MaterialTheme.typography.labelMedium.copy(fontFamily = Mono))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = player::seekBack, modifier = Modifier.semantics { contentDescription = "Back 10 seconds" }) { Text("−10") }
                    FilledIconButton(onClick = {
                        if (playing) {
                            player.pause()
                        } else {
                            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
                            player.prepare() // retries after an error; otherwise does nothing
                            player.play()
                        }
                    }) {
                        if (playing) Icon(painterResource(R.drawable.ic_pause), "Pause") else Icon(Icons.Filled.PlayArrow, "Play")
                    }
                    TextButton(onClick = player::seekForward, modifier = Modifier.semantics { contentDescription = "Forward 10 seconds" }) { Text("+10") }
                }
                TextButton(
                    onClick = { player.setPlaybackSpeed(SPEEDS[(SPEEDS.indexOf(speed) + 1) % SPEEDS.size]) },
                    modifier = Modifier.semantics { contentDescription = "Playback speed" },
                ) { Text("${speed.toString().removeSuffix(".0")}×") }
            }
        }
    }
}
