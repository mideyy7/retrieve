package io.github.mideyy7.recite.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import io.github.mideyy7.recite.Transcript
import io.github.mideyy7.recite.Word
import io.github.mideyy7.recite.media3.FakePlayer
import io.github.mideyy7.recite.media3.ReciteState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReciteTranscriptTest {
    @get:Rule val compose = createComposeRule()

    private val player = FakePlayer("lecture")
    private lateinit var state: ReciteState

    /** An hour of speech: 9,000 words, 25 to a sentence. */
    private val hour = Transcript(List(9_000) { Word(if (it % 25 == 24) "stop$it." else "word$it", it * 400L, it * 400L + 350) })

    @After fun release() = player.release()

    private fun show(transcript: Transcript, onWordClick: ((Word) -> Unit)? = null) = compose.setContent {
        state = rememberReciteState(player, transcript)
        val modifier = Modifier.size(320.dp, 600.dp).background(Color.White).testTag("transcript")
        if (onWordClick == null) ReciteTranscript(state, modifier) else ReciteTranscript(state, modifier, onWordClick)
    }

    private fun tapWord(index: Int) {
        val paragraph = paragraphsOf(state.transcript.value).let { it[it.positionOf(index)] }
        val layouts = ArrayList<TextLayoutResult>()
        val node = compose.onNodeWithText(paragraph.text)
        node.fetchSemanticsNode().config.getOrNull(SemanticsActions.GetTextLayoutResult)!!.action!!(layouts)
        val box = layouts.single().getBoundingBox(paragraph.startOf(index) + 1)
        node.performTouchInput { click(Offset(box.center.x, box.center.y)) }
    }

    @Test fun `tapping a word moves playback to it`() {
        show(hour)
        tapWord(13)
        compose.runOnIdle { assertEquals(hour.words[13].startMs, player.currentPosition) }
    }

    @Test fun `a custom click is used instead of seeking`() {
        val clicked = ArrayList<Word>()
        show(hour) { clicked += it }
        tapWord(7)
        compose.runOnIdle {
            assertEquals(listOf(hour.words[7]), clicked)
            assertEquals(0L, player.currentPosition)
        }
    }

    @Test fun `a screen reader can play from a paragraph`() {
        show(hour)
        val second = paragraphsOf(hour)[1]
        compose.onNodeWithText(second.text).performSemanticsAction(SemanticsActions.OnClick)
        compose.runOnIdle { assertEquals(second.words.first().startMs, player.currentPosition) }
    }

    @Test fun `scrolls to the current word anywhere in an hour long transcript`() {
        show(hour)
        for (index in listOf(8_900, 4_500, 10)) {
            compose.runOnIdle { state.seekTo(hour.words[index]) }
            compose.waitForIdle()
            val paragraph = paragraphsOf(hour).let { it[it.positionOf(index)] }
            compose.onNodeWithText(paragraph.text).fetchSemanticsNode()
        }
    }

    @Test fun `only the current word is drawn in the highlight colour`() {
        val transcript = Transcript(listOf(Word("alpha", 0, 400), Word("beta", 500, 900), Word("gamma", 1_000, 1_400)))
        show(transcript)
        val highlight = ReciteStyle().currentWordBackground
        // Where the highlight is, left to right, while each word is spoken.
        val centres = listOf(100L, 600L, 1_100L).map { position ->
            compose.runOnIdle { player.seekTo(position) }
            compose.waitForIdle()
            val pixels = compose.onNodeWithTag("transcript").captureToImage().toPixelMap()
            val columns = (0 until pixels.width).filter { x -> (0 until pixels.height / 4).any { y -> pixels[x, y].isCloseTo(highlight) } }
            assertTrue("nothing highlighted at $position ms", columns.isNotEmpty())
            columns.average()
        }
        assertEquals(centres.sorted(), centres)
        assertTrue(centres[1] - centres[0] > 20 && centres[2] - centres[1] > 20)
    }

    private fun Color.isCloseTo(other: Color) =
        abs(red - other.red) < 0.03f && abs(green - other.green) < 0.03f && abs(blue - other.blue) < 0.03f

    @Test fun `a new word redraws without composing anything again`() {
        var compositions = 0
        compose.setContent {
            state = rememberReciteState(player, hour)
            // isMarked is called when a paragraph is composed, never when it is only redrawn.
            ReciteTranscript(state, Modifier.size(320.dp, 600.dp), isMarked = remember { { compositions++; false } })
            SideEffect { compositions++ }
        }
        compose.waitForIdle()
        val before = compositions
        for (index in 1..20) {
            compose.runOnIdle { player.seekTo(hour.words[index].startMs) }
            compose.waitForIdle()
            assertEquals(index, state.currentIndex.value)
        }
        assertEquals(before, compositions)
    }

    @Test fun `captions can grow while they are shown`() {
        var transcript by mutableStateOf(Transcript.Empty)
        compose.setContent {
            state = rememberReciteState(player, transcript)
            ReciteTranscript(state, Modifier.size(320.dp, 600.dp))
        }
        val first = state
        transcript = transcript + listOf(Word("hello", 0, 400))
        compose.onNodeWithText("hello").performClick()
        transcript = transcript + listOf(Word("world", 500, 900))
        compose.onNodeWithText("hello world").fetchSemanticsNode()
        assertEquals(first, state)
        assertEquals("hello", state.currentWord?.text)
    }

    @Test fun `does not pull a reader back while they scroll`() {
        show(hour)
        compose.runOnIdle { state.seekTo(hour.words[3_000]) }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("transcript").performTouchInput { swipeDown() }
        compose.mainClock.advanceTimeBy(1_000)
        compose.runOnUiThread { player.seekTo(hour.words[3_100].startMs) }
        compose.mainClock.advanceTimeBy(1_000)
        val paragraph = paragraphsOf(hour).let { it[it.positionOf(3_100)] }
        assertEquals(0, compose.onAllNodesWithTextCount(paragraph.text))
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTextCount(text: String) =
        onAllNodes(androidx.compose.ui.test.hasText(text)).fetchSemanticsNodes().size
}
