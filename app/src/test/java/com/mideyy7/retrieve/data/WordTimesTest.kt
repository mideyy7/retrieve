package com.mideyy7.retrieve.data

import io.github.mideyy7.recite.Word
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WordTimesTest {
    private val words = listOf(Word("Heaps", 100, 400), Word("are", 400, 500), Word("trees.", 700, 3_600_000))

    @Test fun roundTrips() {
        assertEquals(words, WordTimes.decode(WordTimes.textOf(words), WordTimes.encode(words)))
        assertEquals(emptyList<Word>(), WordTimes.decode("", WordTimes.encode(emptyList())))
    }

    @Test fun timesForAnotherTextAreIgnored() {
        assertNull(WordTimes.decode("Heaps are", WordTimes.encode(words)))
        assertNull(WordTimes.decode("Heaps are trees.", null))
    }

    @Test fun estimatesFillTheCueInOrderAndGiveLongWordsMoreTime() {
        val e = WordTimes.estimate("a binary search", 10_000, 13_000)
        assertEquals(10_000, e.first().startMs)
        assertEquals(13_000, e.last().endMs)
        e.zipWithNext { a, b -> assertEquals(a.endMs, b.startMs) }
        assertTrue(e[1].endMs - e[1].startMs > e[0].endMs - e[0].startMs)
    }
}
