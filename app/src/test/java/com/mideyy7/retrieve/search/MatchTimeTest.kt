package com.mideyy7.retrieve.search

import com.mideyy7.retrieve.data.Chunk
import com.mideyy7.retrieve.data.WordTimes
import io.github.mideyy7.recite.Word
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MatchTimeTest {
    private fun chunk(text: String, timed: Boolean = true) = Chunk(
        stableKey = "k", docId = 1, module = "M", week = 1, page = null, startMs = 60_000, text = text,
        wordTimes = if (timed) WordTimes.encode(text.split(' ').mapIndexed { i, w -> Word(w, 60_000 + i * 1_000L, 60_500 + i * 1_000L) }) else null,
    )

    @Test fun landsOnTheMatchingWord() = assertEquals(63_000L, MatchTime.of(chunk("so now a Heap, is a tree"), "what is a heap"))

    @Test fun prefersWhereTheWordsComeTogether() {
        val filler = List(15) { "x" }.joinToString(" ")
        assertEquals(76_000L, MatchTime.of(chunk("tree $filler binary search tree"), "binary search tree"))
    }

    @Test fun ignoresFiltersAndExcludedWords() =
        assertEquals(62_000L, MatchTime.of(chunk("tutorial week heap"), "module:COMP26120 week:4 heap NOT tutorial"))

    @Test fun fallsBackToTheChunk() {
        assertEquals(60_000L, MatchTime.of(chunk("a priority queue"), "heap"))
        assertEquals(60_000L, MatchTime.of(chunk("so a heap", timed = false), "heap"))
    }

    @Test fun slidesHaveNoTime() = assertNull(MatchTime.of(chunk("heap").copy(startMs = null), "heap"))
}
