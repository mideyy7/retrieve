package com.mideyy7.retrieve.ingest

import com.mideyy7.retrieve.data.WordTimes
import io.github.mideyy7.recite.Word
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WordAlignerTest {
    private fun heard(vararg w: Pair<String, Long>) = w.map { Word(it.first, it.second, it.second + 200) }

    @Test fun takesTimesFromTheAudioAndKeepsTheCaptionText() {
        val captions = WordTimes.estimate("The B-tree, is balanced.", 0, 4_000)
        val out = WordAligner.align(captions, heard("the" to 1_000, "btree" to 1_300, "is" to 1_900, "balanced" to 2_100))!!
        assertEquals(listOf("The", "B-tree,", "is", "balanced."), out.map { it.text })
        assertEquals(listOf(1_000L, 1_300L, 1_900L, 2_100L), out.map { it.startMs })
    }

    @Test fun wordsHeardWronglyAreFittedBetweenTheirNeighbours() {
        val captions = WordTimes.estimate("run Dijkstra's algorithm now", 0, 3_000)
        val out = WordAligner.align(captions, heard("run" to 500, "dykes" to 800, "tras" to 1_000, "algorithm" to 1_400, "now" to 2_000))!!
        assertEquals(700, out[1].startMs)
        assertEquals(1_400, out[1].endMs)
        assertEquals(1_400, out[2].startMs)
    }

    @Test fun unmatchedWordsAtTheEndsStayInOrder() {
        val captions = WordTimes.estimate("um so graphs are fun yeah", 10_000, 13_000)
        val out = WordAligner.align(captions, heard("graphs" to 11_000, "are" to 11_300, "fun" to 11_600))!!
        assertEquals(6, out.size)
        out.zipWithNext { a, b -> assertTrue(a.endMs <= b.startMs) }
        assertEquals(11_000, out[1].endMs)
    }

    @Test fun audioOfAnotherRecordingIsRejected() {
        val captions = WordTimes.estimate("binary search trees are sorted", 0, 3_000)
        assertNull(WordAligner.align(captions, heard("the" to 0, "french" to 500, "revolution" to 900, "are" to 1_500)))
        assertNull(WordAligner.align(captions, emptyList()))
    }
}
