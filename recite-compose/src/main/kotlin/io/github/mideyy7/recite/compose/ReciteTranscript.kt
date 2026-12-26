package io.github.mideyy7.recite.compose

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import io.github.mideyy7.recite.Word
import io.github.mideyy7.recite.media3.ReciteState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first

/**
 * A transcript that highlights each word as it is spoken, scrolls along, and can be tapped.
 *
 * It scrolls by itself while the recording plays. If the reader scrolls it, it leaves them where
 * they are and starts following again a few seconds after they stop.
 *
 * With a screen reader each paragraph is read as text, and activating one calls [onWordClick] with
 * its first word.
 *
 * @param state the state to show, from [rememberReciteState]
 * @param modifier applied to the scrolling list
 * @param onWordClick called with the word that was tapped; by default playback jumps to it
 * @param style colours, text style and spacing
 * @param contentPadding space around the text, inside the scrolling area
 * @param isMarked picks out words to give a different background, such as search matches
 */
@Composable
public fun ReciteTranscript(
    state: ReciteState,
    modifier: Modifier = Modifier,
    onWordClick: (Word) -> Unit = { word -> state.seekTo(word) },
    style: ReciteStyle = ReciteStyle(),
    contentPadding: PaddingValues = PaddingValues(16.dp),
    isMarked: ((Word) -> Boolean)? = null,
) {
    val transcript by state.transcript.collectAsState()
    // Read only while drawing and in the scroll effect: a new word redraws one or two paragraphs
    // and composes nothing.
    val currentIndex = state.currentIndex.collectAsState()
    val paragraphs = remember(transcript) { paragraphsOf(transcript) }
    val list = rememberLazyListState()

    FollowCurrentWord(list, paragraphs, currentIndex)

    LazyColumn(
        modifier = modifier,
        state = list,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(style.paragraphSpacing),
    ) {
        items(paragraphs, key = { it.firstIndex }) { paragraph ->
            ParagraphText(paragraph, currentIndex, style, isMarked, onWordClick)
        }
    }
}

@Composable
private fun ParagraphText(
    paragraph: Paragraph,
    currentIndex: State<Int>,
    style: ReciteStyle,
    isMarked: ((Word) -> Boolean)?,
    onWordClick: (Word) -> Unit,
) {
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val currentOnClick by rememberUpdatedState(onWordClick)
    val marked = remember(paragraph, isMarked) {
        if (isMarked == null) emptyList() else paragraph.words.indices.filter { isMarked(paragraph.words[it]) }.map { it + paragraph.firstIndex }
    }
    BasicText(
        text = paragraph.text,
        style = style.textStyle,
        onTextLayout = { layout = it },
        modifier = Modifier
            .fillMaxWidth()
            .semantics { onClick { currentOnClick(paragraph.words.first()); true } }
            .pointerInput(paragraph) {
                detectTapGestures { at ->
                    val result = layout ?: return@detectTapGestures
                    currentOnClick(paragraph.words[paragraph.indexAt(result.getOffsetForPosition(at)) - paragraph.firstIndex])
                }
            }
            .drawWithContent {
                // The layout can belong to the previous text for a moment while captions grow.
                val result = layout?.takeIf { it.layoutInput.text.length == paragraph.text.length }
                if (result == null) {
                    drawContent()
                } else {
                    val current = currentIndex.value.takeIf { it in paragraph.firstIndex..paragraph.lastIndex }
                    for (index in marked) if (index != current) drawWordBackground(result, paragraph, index, style.markedWordBackground)
                    drawParagraph(result, paragraph, current, style)
                }
            },
    )
}

private fun ContentDrawScope.drawParagraph(result: TextLayoutResult, paragraph: Paragraph, current: Int?, style: ReciteStyle) {
    if (current == null) {
        drawContent()
        return
    }
    drawWordBackground(result, paragraph, current, style.currentWordBackground)
    drawContent()
    // Draws the same laid-out text again in the other colour, clipped to the word.
    for (box in wordBoxes(result, paragraph, current)) {
        clipRect(box.left, box.top, box.right, box.bottom) { drawText(result, color = style.currentWordColor) }
    }
}

private fun DrawScope.drawWordBackground(result: TextLayoutResult, paragraph: Paragraph, index: Int, color: Color) {
    val padding = 3.dp.toPx()
    for (box in wordBoxes(result, paragraph, index)) {
        val padded = Rect(box.left - padding, box.top, box.right + padding, box.bottom)
        drawRoundRect(color, padded.topLeft, padded.size, CornerRadius(6.dp.toPx()))
    }
}

/** One box per line the word is on: a very long word can wrap. */
private fun wordBoxes(result: TextLayoutResult, paragraph: Paragraph, index: Int): List<Rect> {
    val start = paragraph.startOf(index)
    val end = paragraph.endOf(index)
    if (start == end) return emptyList()
    val boxes = ArrayList<Rect>(1)
    for (offset in start until end) {
        val box = result.getBoundingBox(offset)
        val last = boxes.lastOrNull()
        if (last != null && last.top == box.top) {
            boxes[boxes.lastIndex] = Rect(minOf(last.left, box.left), last.top, maxOf(last.right, box.right), last.bottom)
        } else {
            boxes += box
        }
    }
    return boxes
}

/** Keeps the paragraph being spoken in view, unless the reader has just scrolled. */
@Composable
private fun FollowCurrentWord(list: LazyListState, paragraphs: List<Paragraph>, currentIndex: State<Int>) {
    var reading by remember { mutableStateOf(false) }
    LaunchedEffect(list) {
        list.interactionSource.interactions.collectLatest { interaction ->
            when (interaction) {
                is DragInteraction.Start -> reading = true
                is DragInteraction.Stop, is DragInteraction.Cancel -> {
                    delay(RESUME_FOLLOWING_MS)
                    reading = false
                }
            }
        }
    }
    LaunchedEffect(list, paragraphs) {
        snapshotFlow { if (reading) -1 else paragraphs.positionOf(currentIndex.value) }
            .collectLatest { position -> if (position >= 0) list.follow(position) }
    }
}

private suspend fun LazyListState.follow(position: Int) {
    // Wait for the first layout, or there is nothing to measure against.
    snapshotFlow { layoutInfo.viewportSize.height }.first { it > 0 }
    val viewport = layoutInfo.viewportSize.height
    val offset = -viewport / 4
    val visible = layoutInfo.visibleItemsInfo
    val near = visible.isNotEmpty() && position in (visible.first().index - NEAR)..(visible.last().index + NEAR)
    // After a jump across the recording, animating past every paragraph would take seconds.
    if (near) animateScrollToItem(position, offset) else scrollToItem(position, offset)
}

private const val RESUME_FOLLOWING_MS = 4_000L
private const val NEAR = 6
