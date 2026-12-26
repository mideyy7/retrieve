package io.github.mideyy7.recite.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.media3.common.Player
import io.github.mideyy7.recite.Transcript
import io.github.mideyy7.recite.media3.ReciteState

/**
 * Remembers a [ReciteState] that follows [player], and releases it when it leaves the composition.
 *
 * Passing a longer [transcript] later keeps the same state, so captions can grow while they are shown.
 *
 * @param player the player to follow; you still release it yourself
 * @param transcript the words of the recording
 * @param mediaId the media item the transcript belongs to, needed only with a playlist; see [ReciteState]
 */
@Composable
public fun rememberReciteState(player: Player, transcript: Transcript, mediaId: String? = null): ReciteState {
    val state = remember(player, mediaId) { ReciteState(player, transcript, mediaId) }
    LaunchedEffect(state, transcript) { state.setTranscript(transcript) }
    DisposableEffect(state) { onDispose { state.release() } }
    return state
}
