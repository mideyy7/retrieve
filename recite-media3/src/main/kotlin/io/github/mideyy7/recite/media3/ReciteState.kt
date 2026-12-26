package io.github.mideyy7.recite.media3

import android.os.Handler
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import io.github.mideyy7.recite.Transcript
import io.github.mideyy7.recite.Word
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Follows a [Player] and says which word of a transcript is being spoken.
 *
 * It works with any Media3 `Player` and never changes it except in [seekTo]. The player stays yours
 * to prepare and release. Call [release] when you stop showing the transcript.
 *
 * Create it and call its functions on the player's application thread, which is normally the main
 * thread. The flows can be read from any thread.
 *
 * @param player the player to follow
 * @param transcript the words to start with; use [setTranscript] to add more later
 * @param mediaId the [androidx.media3.common.MediaItem.mediaId] this transcript belongs to. Give it
 *   when the player has a playlist, so no word is current while another item plays. Null means the
 *   transcript belongs to whatever is playing.
 */
public class ReciteState(
    private val player: Player,
    transcript: Transcript = Transcript.Empty,
    private val mediaId: String? = null,
) {
    private val _transcript = MutableStateFlow(transcript)
    private val _currentIndex = MutableStateFlow(-1)
    private val handler = Handler(player.applicationLooper)
    private val tick = Runnable { update() }
    private var released = false

    /** The words being followed. */
    public val transcript: StateFlow<Transcript> = _transcript.asStateFlow()

    /**
     * The index in [transcript] of the word being spoken, or -1 when there is none. It changes only
     * when the word does, not each time the position is checked.
     */
    public val currentIndex: StateFlow<Int> = _currentIndex.asStateFlow()

    /** The word being spoken, or null when there is none. */
    public val currentWord: Word?
        get() = _transcript.value.words.getOrNull(_currentIndex.value)

    private val listener = object : Player.Listener {
        // Called once after any group of changes: play, pause, seek, speed, buffering, item.
        override fun onEvents(player: Player, events: Player.Events) = update()
    }

    init {
        player.addListener(listener)
        update()
    }

    /** Replaces the transcript, for example with a longer one as captions arrive. */
    public fun setTranscript(transcript: Transcript) {
        if (transcript === _transcript.value) return
        // Clear first: the old index must never be read against the new words.
        _currentIndex.value = -1
        _transcript.value = transcript
        update()
    }

    /** Moves playback to the start of [word]. The player keeps playing, or stays paused. */
    public fun seekTo(word: Word) {
        if (released) return
        val item = itemIndex()
        if (item != C.INDEX_UNSET) player.seekTo(item, word.startMs)
    }

    /** Stops following the player. The player itself is left as it is. */
    public fun release() {
        released = true
        handler.removeCallbacks(tick)
        player.removeListener(listener)
    }

    private fun update() {
        handler.removeCallbacks(tick)
        if (released) return
        if (!ownsCurrentItem()) {
            _currentIndex.value = -1
            return
        }
        val position = player.currentPosition
        val transcript = _transcript.value
        val index = transcript.indexAt(position, HOLD_MS)
        _currentIndex.value = index
        if (player.isPlaying) handler.postDelayed(tick, delayToNextChange(transcript, index, position))
    }

    /** Sleeps until the word is due to change, but never so long that the clock could drift. */
    private fun delayToNextChange(transcript: Transcript, index: Int, position: Long): Long {
        val next = if (index >= 0) {
            val started = transcript.words.getOrNull(index + 1)?.startMs ?: Long.MAX_VALUE
            minOf(started, transcript.words[index].endMs + HOLD_MS)
        } else {
            position + MAX_DELAY_MS
        }
        val speed = player.playbackParameters.speed.coerceAtLeast(0.1f)
        return ((next - position) / speed).toLong().coerceIn(MIN_DELAY_MS, MAX_DELAY_MS)
    }

    private fun ownsCurrentItem() = mediaId == null || player.currentMediaItem?.mediaId == mediaId

    private fun itemIndex(): Int {
        if (ownsCurrentItem()) return player.currentMediaItemIndex
        val timeline = player.currentTimeline
        val window = Timeline.Window()
        for (i in 0 until timeline.windowCount) {
            if (timeline.getWindow(i, window).mediaItem.mediaId == mediaId) return i
        }
        return C.INDEX_UNSET
    }

    private companion object {
        /** A word stays current this long into a pause, so the highlight doesn't blink between words. */
        const val HOLD_MS = 1_500L
        const val MIN_DELAY_MS = 8L
        const val MAX_DELAY_MS = 100L
    }
}
