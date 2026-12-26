package com.mideyy7.retrieve.ingest

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.mideyy7.retrieve.data.Chunk
import com.mideyy7.retrieve.data.DocStatus
import com.mideyy7.retrieve.data.DocType
import com.mideyy7.retrieve.data.Document
import com.mideyy7.retrieve.data.RetrieveDatabase
import com.mideyy7.retrieve.data.words
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WordTimeUpgradeTest {
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), RetrieveDatabase::class.java).build()

    @After fun close() = db.close()

    private suspend fun oldRecording(vararg texts: Pair<Long, String>): Long {
        val id = db.documents().insert(
            Document(sha256 = "s", name = "l.vtt", module = "M", week = 1, type = DocType.AUDIO, status = DocStatus.READY, sourceUri = "content://v", importedAt = 0),
        )
        db.chunks().insertAll(
            texts.map { (t, s) -> Chunk(stableKey = "s:t$t", docId = id, module = "M", week = 1, page = null, startMs = t, text = s, embedding = byteArrayOf(7)) },
        )
        return id
    }

    @Test fun usesTheCaptionFilesOwnLineTimes() = runTest {
        val id = oldRecording(1_000L to "hello there everyone")
        val vtt = "WEBVTT\n\n00:01.000 --> 00:02.000\nhello there\n\n00:09.000 --> 00:10.000\neveryone\n"
        assertEquals(1, WordTimeUpgrade(db) { vtt }.run())
        val chunk = db.chunks().forDoc(id).single()
        assertEquals(9_000L, chunk.words()!!.last().startMs)
        assertTrue(chunk.wordTimesEstimated)
        assertEquals("hello there everyone", chunk.text)
        assertArrayEquals(byteArrayOf(7), chunk.embedding)
        assertEquals(0, WordTimeUpgrade(db) { error("nothing left to do") }.run())
    }

    @Test fun worksWhenTheCaptionFileIsGone() = runTest {
        val id = oldRecording(0L to "one two three", 1_200L to "four five")
        WordTimeUpgrade(db) { throw PermanentImportError("gone") }.run()
        val words = db.chunks().forDoc(id).flatMap { it.words()!! }
        assertEquals(5, words.size)
        assertEquals(1_200L, words[2].endMs) // fills the time until the next chunk
        words.zipWithNext { a, b -> assertTrue(a.endMs <= b.startMs) }
        assertTrue(words.last().endMs <= 2_400)
    }
}
