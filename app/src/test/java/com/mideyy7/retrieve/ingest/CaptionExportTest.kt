package com.mideyy7.retrieve.ingest

import io.github.mideyy7.recite.Word
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptionExportTest {
    private val words = List(9_000) { Word(if (it % 13 == 12) "end." else "word$it", it * 400L, it * 400L + 350) }

    @Test fun webVttLooksRight() {
        val short = listOf(Word("if", 3_599_500, 3_599_700), Word("a<b", 3_599_800, 3_600_250))
        assertEquals("WEBVTT\n\n00:59:59.500 --> 01:00:00.250\nif a&lt;b\n", CaptionExport.webVtt(short))
    }

    @Test fun srtLooksRight() {
        val short = listOf(Word("one", 0, 400), Word("two", 5_000, 5_400))
        assertEquals("1\n00:00:00,000 --> 00:00:00,400\none\n\n2\n00:00:05,000 --> 00:00:05,400\ntwo\n", CaptionExport.srt(short))
    }

    @Test fun anHourExportsEveryWordInOrderWithValidTimes() {
        val cues = WebVtt.parse(CaptionExport.webVtt(words)) // the app's own importer reads it back
        assertEquals(words.map { it.text }, cues.flatMap { it.text.split(' ') })
        for (c in cues) assertTrue(c.endMs > c.startMs && c.endMs - c.startMs <= 6_000 && c.text.length <= 84)
        cues.zipWithNext { a, b -> assertTrue(a.endMs <= b.startMs) }
    }

    @Test fun emptyTranscriptIsStillAValidFile() {
        assertEquals("WEBVTT\n", CaptionExport.webVtt(emptyList()))
        assertEquals("", CaptionExport.srt(emptyList()))
    }
}
