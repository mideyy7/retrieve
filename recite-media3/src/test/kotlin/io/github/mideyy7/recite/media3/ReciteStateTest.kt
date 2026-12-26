package io.github.mideyy7.recite.media3

import android.os.Looper
import io.github.mideyy7.recite.Transcript
import io.github.mideyy7.recite.Word
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReciteStateTest {
    /** Word n starts at n * 500 ms and lasts 400 ms. */
    private val transcript = Transcript(List(200) { Word("w$it", it * 500L, it * 500L + 400) })
    private val player = FakePlayer("a", "b")

    private fun advance(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    @Test fun `follows playback`() {
        val state = ReciteState(player, transcript)
        assertEquals(0, state.currentIndex.value)
        player.play()
        advance(1_010)
        assertEquals("w2", state.currentWord?.text)
        advance(5_000)
        assertEquals("w12", state.currentWord?.text)
    }

    @Test fun `changes within 10 ms of each word starting, at any speed`() {
        for (speed in listOf(0.5f, 1f, 2f)) {
            player.pause()
            player.seekTo(0, 0)
            val state = ReciteState(player, transcript)
            player.setPlaybackSpeed(speed)
            player.play()
            repeat(20) { n ->
                advance((500 / speed).toLong())
                advance(10)
                assertEquals("speed $speed", n + 1, state.currentIndex.value)
                player.seekTo((n + 1) * 500L)
            }
            state.release()
        }
    }

    @Test fun `stays still while paused`() {
        val state = ReciteState(player, transcript)
        player.play()
        advance(1_100)
        player.pause()
        advance(60_000)
        assertEquals(2, state.currentIndex.value)
        player.play()
        advance(500)
        assertEquals(3, state.currentIndex.value)
    }

    @Test fun `jumps with a seek, playing or paused`() {
        val state = ReciteState(player, transcript)
        player.seekTo(50_100)
        advance(0)
        assertEquals(100, state.currentIndex.value)
        player.play()
        player.seekTo(10_100)
        advance(0)
        assertEquals(20, state.currentIndex.value)
    }

    @Test fun `seeking to a word makes it current`() {
        val state = ReciteState(player, transcript)
        state.seekTo(transcript.words[42])
        advance(0)
        assertEquals(42, state.currentIndex.value)
        assertEquals(21_000L, player.currentPosition)
    }

    @Test fun `reports each word once however often the position is checked`() {
        val state = ReciteState(player, transcript)
        val seen = ArrayList<Int>()
        val scope = CoroutineScope(Dispatchers.Unconfined)
        scope.launch { state.currentIndex.collect { seen += it } }
        player.play()
        advance(5_010)
        scope.cancel()
        assertEquals((0..10).toList(), seen)
    }

    @Test fun `no word is current while another item plays`() {
        val state = ReciteState(player, transcript, mediaId = "a")
        player.play()
        advance(600)
        assertEquals(1, state.currentIndex.value)
        player.seekTo(1, 600)
        advance(0)
        assertEquals(-1, state.currentIndex.value)
        assertNull(state.currentWord)
    }

    @Test fun `seeking to a word goes back to the item it belongs to`() {
        val state = ReciteState(player, transcript, mediaId = "a")
        player.seekTo(1, 0)
        state.seekTo(transcript.words[4])
        advance(0)
        assertEquals(0, player.currentMediaItemIndex)
        assertEquals(4, state.currentIndex.value)
    }

    @Test fun `words that arrive during playback are picked up`() {
        val state = ReciteState(player)
        player.play()
        advance(1_100)
        assertEquals(-1, state.currentIndex.value)
        state.setTranscript(transcript)
        assertEquals(2, state.currentIndex.value)
    }

    @Test fun `a long silence has no word, and the next word still arrives on time`() {
        val state = ReciteState(player, Transcript(listOf(Word("a", 0, 300), Word("b", 20_000, 20_300))))
        player.play()
        advance(1_000)
        assertEquals(0, state.currentIndex.value)
        advance(5_000)
        assertEquals(-1, state.currentIndex.value)
        advance(14_110)
        assertEquals(1, state.currentIndex.value)
    }

    @Test fun `does nothing after release and leaves the player alone`() {
        val state = ReciteState(player, transcript)
        player.play()
        advance(600)
        state.release()
        advance(5_000)
        assertEquals(1, state.currentIndex.value)
        state.seekTo(transcript.words[0])
        assertEquals(0, player.seeks)
        assertTrue(player.isPlaying)
    }
}
