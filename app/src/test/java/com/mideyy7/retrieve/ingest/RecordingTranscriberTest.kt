package com.mideyy7.retrieve.ingest

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.mideyy7.retrieve.data.Chunk
import com.mideyy7.retrieve.data.DocStatus
import com.mideyy7.retrieve.data.DocType
import com.mideyy7.retrieve.data.Document
import com.mideyy7.retrieve.data.RetrieveDatabase
import com.mideyy7.retrieve.data.WordTimes
import com.mideyy7.retrieve.data.transcript
import io.github.mideyy7.recite.Word
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RecordingTranscriberTest {
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), RetrieveDatabase::class.java).build()

    /** Two minutes of speech, a word every 450 ms, so words land on every window boundary. */
    private val truth = List(260) { Word("word$it", it * 450L, it * 450L + 400) }
    private val read = ArrayList<Long>()

    @After fun close() = db.close()

    /** "Samples" that just say which stretch they are; [hear] turns them into the words in it. */
    private val audio = object : AudioSource {
        override val durationMs = 120_000L
        override fun read(startMs: Long, endMs: Long) = floatArrayOf(startMs.toFloat(), endMs.toFloat()).also { read += startMs }
        override fun close() = Unit
    }

    private fun hear(samples: FloatArray): List<Word> {
        val start = samples[0].toLong()
        val end = samples[1].toLong()
        return truth.filter { it.endMs > start && it.startMs < end }.map { w ->
            val cut = w.startMs < start || w.endMs > end
            Word(if (cut) "~" else w.text, (w.startMs - start).coerceAtLeast(0), minOf(w.endMs, end) - start)
        }
    }

    private suspend fun addRecording(audioUri: String? = "content://a", source: String = "content://a", status: DocStatus = DocStatus.PENDING) =
        db.documents().insert(
            Document(sha256 = "0123456789abcdef", name = "l.m4a", module = "COMP26120", week = 3, type = DocType.AUDIO, sourceUri = source, importedAt = 0, audioUri = audioUri, status = status),
        )

    private suspend fun texts(id: Long) = db.chunks().forDoc(id).sortedBy { it.startMs }.transcript().words.map { it.text }

    @Test fun everyWordIsKeptOnceInOrder() = runTest {
        val id = addRecording()
        RecordingTranscriber(db, { audio }, ::hear).run(id)
        assertEquals(truth, db.chunks().forDoc(id).sortedBy { it.startMs }.transcript().words)
        assertEquals(DocStatus.READY, db.documents().byId(id)!!.status)
        assertEquals(listOf(0L, 28_000L, 56_000L, 84_000L, 112_000L), db.chunks().forDoc(id).map { it.startMs }.sortedBy { it })
    }

    @Test fun theResultIsTheSameWhateverOrderSeekingCauses() = runTest {
        val id = addRecording()
        val positions = ArrayDeque(listOf(60_000L, 0L, 115_000L, 30_000L, 0L, 0L))
        RecordingTranscriber(db, { audio }, ::hear, positionOf = { positions.removeFirst() }).run(id)
        assertEquals(listOf(56_000L, 0L, 112_000L, 28_000L, 84_000L), read)
        assertEquals(truth, db.chunks().forDoc(id).sortedBy { it.startMs }.transcript().words)
    }

    @Test fun finishedSectionsAreSearchableBeforeTheRest() = runTest {
        val id = addRecording()
        var checked = false
        RecordingTranscriber(db, { audio }, ::hear, onSection = {
            if (!checked) {
                checked = true
                assertEquals(DocStatus.INDEXING, db.documents().byId(id)!!.status)
                assertEquals(listOf(0L), db.chunks().searchable().map { it.startMs })
                assertEquals(1, db.chunks().missingEmbeddings(10).size)
                assertEquals(emptyList<Chunk>(), db.chunks().allReady()) // exports still wait for the whole recording
            }
        }).run(id)
        assertTrue(checked)
    }

    @Test fun carriesOnAfterBeingStoppedHalfway() = runTest {
        val id = addRecording()
        var calls = 0
        runCatching { RecordingTranscriber(db, { audio }, { if (++calls == 3) error("process killed") else hear(it) }).run(id) }
        assertEquals(2, db.transcripts().doneWindows(id).size)
        read.clear()
        RecordingTranscriber(db, { audio }, ::hear).run(id)
        assertEquals(listOf(56_000L, 84_000L, 112_000L), read)
        assertEquals(truth, db.chunks().forDoc(id).sortedBy { it.startMs }.transcript().words)
    }

    @Test fun aNeighbourArrivingKeepsTheEmbeddingOfUnchangedText() = runTest {
        val id = addRecording()
        var sections = 0
        RecordingTranscriber(db, { audio }, ::hear, onSection = {
            if (++sections == 3) db.chunks().forDoc(id).forEach { db.chunks().setEmbedding(it.id, byteArrayOf(1)) }
        }).run(id)
        val embedded = db.chunks().forDoc(id).filter { it.embedding != null }.map { it.startMs }
        assertTrue(embedded.containsAll(listOf(0L, 28_000L)))
    }

    @Test fun deletingTheRecordingStopsTheWork() = runTest {
        val id = addRecording()
        val outcome = RecordingTranscriber(db, { audio }, { db.documents().delete(id); hear(it) }).run(id)
        assertEquals(IndexOutcome.DocumentGone, outcome)
        assertEquals(0, db.chunks().countForDoc(id))
        assertEquals(1, read.size)
    }

    @Test fun addingAudioToCaptionsChangesOnlyTheirTimes() = runTest {
        val id = addRecording(audioUri = "content://a", source = "content://captions.vtt", status = DocStatus.READY)
        val captions = truth.take(60).map { it.copy(text = it.text.replaceFirstChar(Char::uppercase) + ",") }
        val text = WordTimes.textOf(captions)
        db.chunks().insertAll(
            listOf(
                Chunk(
                    stableKey = "k", docId = id, module = "COMP26120", week = 3, page = null, startMs = 0, text = text, embedding = byteArrayOf(9),
                    wordTimes = WordTimes.encode(WordTimes.estimate(text, 0, 27_000)), wordTimesEstimated = true,
                ),
            ),
        )
        RecordingTranscriber(db, { audio }, {
            assertEquals(DocStatus.READY, db.documents().byId(id)!!.status) // still readable meanwhile
            hear(it)
        }).run(id)
        val chunk = db.chunks().forDoc(id).single()
        assertEquals(text, chunk.text)
        assertArrayEquals(byteArrayOf(9), chunk.embedding)
        assertFalse(chunk.wordTimesEstimated)
        assertEquals(captions, listOf(chunk).transcript().words)
    }

    @Test fun unreadableAudioFailsARecordingButNotCaptions() = runTest {
        val broken: (Document) -> AudioSource = { throw PermanentImportError("gone") }
        val id = addRecording()
        RecordingTranscriber(db, broken, ::hear).run(id)
        assertEquals("gone", db.documents().byId(id)!!.error)
        db.documents().delete(id)
        val captions = addRecording(source = "content://c.vtt", status = DocStatus.READY)
        RecordingTranscriber(db, broken, ::hear).run(captions)
        assertEquals(DocStatus.READY, db.documents().byId(captions)!!.status)
        assertNull(db.documents().byId(captions)!!.error)
    }
}
