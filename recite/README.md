# Recite

Synced transcripts for [Media3](https://developer.android.com/media/media3). Recite highlights each
word as it's spoken, scrolls along, and jumps when a word is tapped.

- Works with any Media3 `Player`, including ExoPlayer and `MediaController`.
- Works with any source of timed words. It contains no speech model.
- Accepts a transcript that is still growing, so you can play a recording while it is transcribed.
- Smooth on long recordings: a new word redraws one or two paragraphs and recomposes nothing.
- Has a ready-made Compose transcript. The parts underneath work without Compose.

## Add it

```kotlin
dependencies {
    implementation("io.github.mideyy7:recite-compose:0.1.0")
    implementation("androidx.media3:media3-exoplayer:1.11.2") // or any other Player
}
```

> Not on Maven Central yet. Until 0.1.0 is released, run `./gradlew publishToMavenLocal` in this
> repository and add `mavenLocal()` to your app's repositories.

| Module | Use it for | Needs |
| --- | --- | --- |
| `recite-compose` | The ready-made transcript | Compose, Android 6 (API 23), `compileSdk` 37 |
| `recite-media3` | Your own UI, with or without Compose | Media3, Android 6 (API 23), `compileSdk` 37 |
| `recite-core` | Words and transcripts only | Any Kotlin/JVM project, Java 11 |

Each module includes the ones below it.

## Show a transcript

```kotlin
val words = listOf(
    Word("Four", startMs = 17_900, endMs = 18_300),
    Word("score", startMs = 18_300, endMs = 18_700),
    // ...
)

@Composable
fun Recording(player: Player, words: List<Word>) {
    val transcript = remember(words) { Transcript(words) }
    val state = rememberReciteState(player, transcript)
    ReciteTranscript(state)
}
```

Tapping a word seeks to it. Recite never prepares, plays, pauses or releases your player.

The imports are `io.github.mideyy7.recite.*`, `io.github.mideyy7.recite.compose.*` and
`androidx.media3.common.Player`.

## Change how it looks and what a tap does

```kotlin
ReciteTranscript(
    state = state,
    onWordClick = { word -> state.seekTo(word); player.play() },
    style = ReciteStyle(
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
        currentWordColor = MaterialTheme.colorScheme.onPrimary,
        currentWordBackground = MaterialTheme.colorScheme.primary,
    ),
    isMarked = { word -> word.text.contains("nation", ignoreCase = true) }, // e.g. search matches
)
```

The default text is black. In a dark theme, pass a `textStyle` with your own colour, as above.

## Captions that arrive while playing

Pass a longer transcript whenever you have one. The highlight and scroll position stay put.

```kotlin
var transcript by remember { mutableStateOf(Transcript.Empty) }
val state = rememberReciteState(player, transcript)

LaunchedEffect(Unit) {
    newWords.collect { words -> transcript += words } // your Flow<List<Word>>
}
```

Speech models hear a stretch at a time, and a word on the edge gets cut in half. Overlap the stretches
by a second or two and let Recite join them, so no word is lost or shown twice:

```kotlin
val chunks = listOf(
    TranscriptChunk(startMs = 0, endMs = 30_000, words = first),
    TranscriptChunk(startMs = 28_000, endMs = 58_000, words = second),
)
val transcript = TranscriptChunk.join(chunks)
```

Word times always count from the start of the recording, not of the chunk. Chunks can arrive in any
order, so you can transcribe the part being played first.

## Without Compose

```kotlin
val state = ReciteState(player, Transcript(words))

lifecycleScope.launch {
    state.currentIndex.collect { index ->
        textView.text = state.transcript.value.words.getOrNull(index)?.text.orEmpty()
    }
}

// When the screen goes away:
state.release()
```

Create a `ReciteState` on the player's thread, normally the main thread.

## Playlists

Say which item the transcript belongs to. No word is current while another item plays, and tapping a
word goes back to the right item.

```kotlin
val item = MediaItem.Builder().setUri(uri).setMediaId("lecture-3").build()
val state = rememberReciteState(player, transcript, mediaId = "lecture-3")
```

## Good to know

- Words need times. If your captions only have times per line, spread the words over the line.
- During a short pause the last word stays highlighted for up to 1.5 seconds.
- If the reader scrolls, the transcript leaves them there and starts following again 4 seconds later.
- With a screen reader each paragraph is read as text, and activating it jumps to its first word.

## Sample

[`recite-sample`](../recite-sample) plays the Gettysburg Address with a synced transcript and has a
switch that makes captions arrive live. Run it with `./gradlew :recite-sample:installDebug`. The audio is
John Greenman's reading for [LibriVox](https://librivox.org), in the public domain.

## Working on it

```sh
./gradlew :recite-core:check :recite-media3:check :recite-compose:check   # tests, lint and API check
./gradlew apiDump                                                         # accept a public API change
```

`check` fails if the public API no longer matches the files in each module's `api/` folder.

To release: update `VERSION_NAME` in `gradle.properties` and the [changelog](CHANGELOG.md), then run
`./gradlew publishToMavenCentral -PsignAllPublications=true` with your Central Portal token and signing key set as the
[plugin's docs](https://vanniktech.github.io/gradle-maven-publish-plugin/central/#secrets) describe.
Never commit them.

## Licence

[Apache 2.0](LICENSE). See the [changelog](CHANGELOG.md).
