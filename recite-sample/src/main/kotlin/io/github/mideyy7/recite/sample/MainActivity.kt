package io.github.mideyy7.recite.sample

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import io.github.mideyy7.recite.Transcript
import io.github.mideyy7.recite.Word
import io.github.mideyy7.recite.compose.ReciteStyle
import io.github.mideyy7.recite.compose.ReciteTranscript
import io.github.mideyy7.recite.compose.rememberReciteState
import kotlinx.coroutines.delay

/** Plays the Gettysburg Address, a public domain LibriVox recording, with a synced transcript. */
class MainActivity : ComponentActivity() {
    private lateinit var player: ExoPlayer

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        player = ExoPlayer.Builder(this).build().apply {
            setMediaItem(MediaItem.fromUri("asset:///gettysburg.ogg"))
            prepare()
        }
        val words = loadWords(this)
        setContent { MaterialTheme { SampleScreen(player, words) } }
    }

    override fun onStop() {
        super.onStop()
        player.pause()
    }

    override fun onDestroy() {
        player.release()
        super.onDestroy()
    }
}

@Composable
private fun SampleScreen(player: Player, words: List<Word>) {
    var live by remember { mutableStateOf(false) }
    var transcript by remember { mutableStateOf(Transcript(words)) }
    val state = rememberReciteState(player, transcript)

    // Stands in for a speech model: captions arrive a few seconds of speech at a time.
    LaunchedEffect(live) {
        if (!live) {
            transcript = Transcript(words)
            return@LaunchedEffect
        }
        transcript = Transcript.Empty
        for (part in words.groupBy { it.startMs / 10_000 }.values) {
            delay(1_000)
            transcript += part
        }
    }

    Scaffold(bottomBar = { Controls(player, live, onLive = { live = it }) }) { padding ->
        ReciteTranscript(
            state = state,
            modifier = Modifier.padding(padding),
            style = ReciteStyle(
                textStyle = MaterialTheme.typography.titleLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                currentWordColor = MaterialTheme.colorScheme.onPrimary,
                currentWordBackground = MaterialTheme.colorScheme.primary,
            ),
        )
    }
}

@Composable
private fun Controls(player: Player, live: Boolean, onLive: (Boolean) -> Unit) {
    var playing by remember { mutableStateOf(player.isPlaying) }
    var speed by remember { mutableStateOf(player.playbackParameters.speed) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(20.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            FilledIconButton(onClick = {
                if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
                if (playing) player.pause() else player.play()
            }) {
                Icon(painterResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play), if (playing) "Pause" else "Play")
            }
            FilterChip(speed == 2f, onClick = { speed = if (speed == 2f) 1f else 2f; player.setPlaybackSpeed(speed) }, label = { Text("2×") })
            FilterChip(live, onClick = { onLive(!live) }, label = { Text("Live captions") })
        }
        Text("Tap a word to jump to it.", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium)
    }
}

/** One word per line: start and end in milliseconds, then the word. */
private fun loadWords(context: Context): List<Word> =
    context.assets.open("gettysburg.tsv").bufferedReader().readLines().map { line ->
        val (start, end, text) = line.split('\t')
        Word(text, start.toLong(), end.toLong())
    }
