package io.github.mideyy7.recite

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class TranscriptTest {
    private val transcript = Transcript(listOf(Word("one", 100, 300), Word("two", 300, 500), Word("three", 900, 1_200)))

    @Test fun `finds the word being spoken`() {
        assertEquals(0, transcript.indexAt(100))
        assertEquals(0, transcript.indexAt(299))
        assertEquals(1, transcript.indexAt(300))
        assertEquals(2, transcript.indexAt(1_000))
    }

    @Test fun `there is no word before the first or after the last`() {
        assertEquals(-1, transcript.indexAt(0))
        assertEquals(-1, transcript.indexAt(99))
        assertEquals(-1, transcript.indexAt(1_200))
        assertEquals(-1, transcript.indexAt(Long.MAX_VALUE / 2))
    }

    @Test fun `a gap has no word unless the previous one is held`() {
        assertEquals(-1, transcript.indexAt(700))
        assertEquals(1, transcript.indexAt(700, holdMs = 250))
        assertEquals(-1, transcript.indexAt(760, holdMs = 250))
        assertEquals(2, transcript.indexAt(900, holdMs = 5_000))
    }

    @Test fun `an empty transcript has no words`() {
        assertEquals(-1, Transcript.Empty.indexAt(0, holdMs = 1_000))
    }

    @Test fun `words given out of order are sorted`() {
        assertEquals(transcript, Transcript(transcript.words.reversed()))
    }

    @Test fun `a transcript grows at the end and in the middle`() {
        val grown = transcript + listOf(Word("four", 1_300, 1_500)) + listOf(Word("between", 550, 800))
        assertEquals(listOf("one", "two", "between", "three", "four"), grown.words.map { it.text })
        assertEquals("between", grown.words[grown.indexAt(600)].text)
        assertEquals(3, transcript.words.size)
    }

    @Test fun `matches a linear search at every position of a long transcript`() {
        val long = Transcript(List(9_000) { Word("w$it", it * 400L, it * 400L + 250) })
        for (ms in 0L until 40_000L step 7) {
            assertEquals(long.words.indexOfLast { ms in it.startMs until it.endMs }, long.indexAt(ms))
        }
        assertEquals(8_999, long.indexAt(8_999 * 400L))
    }

    @Test fun `rejects impossible times`() {
        assertFailsWith<IllegalArgumentException> { Word("x", -1, 5) }
        assertFailsWith<IllegalArgumentException> { Word("x", 10, 5) }
    }
}
