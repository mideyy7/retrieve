package com.mideyy7.retrieve.ingest

import com.mideyy7.retrieve.data.DocStatus
import com.mideyy7.retrieve.data.Document
import com.mideyy7.retrieve.data.RetrieveDatabase
import com.mideyy7.retrieve.data.TranscriptWindow
import com.mideyy7.retrieve.data.WordTimes
import com.mideyy7.retrieve.data.words
import io.github.mideyy7.recite.Transcript
import io.github.mideyy7.recite.TranscriptChunk
import io.github.mideyy7.recite.Word
import java.io.Closeable

/** A recording's sound, decoded separately from playback so transcribing can't disturb it. */
interface AudioSource : Closeable {
    val durationMs: Long

    /** 16 kHz mono samples for a stretch of the recording. */
    fun read(startMs: Long, endMs: Long): FloatArray
}

/**
 * Transcribes a recording window by window, starting from where it is being played.
 *
 * Imported audio gets its chunks this way: each finished section is saved and searchable at once.
 * For imported captions with audio added later, the captions stay exactly as they are until every
 * window is done, and then only their word times change.
 *
 * Safe to stop at any point and run again: finished windows are kept and not repeated.
 */
class RecordingTranscriber(
    private val db: RetrieveDatabase,
    private val openAudio: (Document) -> AudioSource,
    /** Words timed from the start of the samples. */
    private val transcribe: suspend (FloatArray) -> List<Word>,
    /** Where this recording is being played, or 0. */
    private val positionOf: (docId: Long) -> Long = { 0 },
    private val onProgress: suspend (done: Int, total: Int) -> Unit = { _, _ -> },
    /** A section can now be searched. */
    private val onSection: suspend () -> Unit = {},
) {
    suspend fun run(docId: Long): IndexOutcome {
        val doc = db.documents().byId(docId) ?: return IndexOutcome.DocumentGone
        if (!doc.isCaptions) db.documents().setStatus(docId, DocStatus.INDEXING)
        try {
            openAudio(doc).use { audio ->
                val plan = TranscriptionPlan(audio.durationMs)
                val done = db.transcripts().doneWindows(docId).toHashSet()
                while (true) {
                    onProgress(done.size, plan.starts.size)
                    val start = plan.next(done, positionOf(docId)) ?: break
                    val end = plan.endOf(start)
                    val words = transcribe(audio.read(start, end)).map { it.copy(startMs = it.startMs + start, endMs = it.endMs + start) }
                    val window = TranscriptWindow(docId, start, end, WordTimes.textOf(words), WordTimes.encode(words))
                    val sections = if (doc.isCaptions) emptyMap() else sectionsAround(window)
                    if (!db.transcripts().commitWindow(window, sections)) return IndexOutcome.DocumentGone
                    done += start
                    if (!doc.isCaptions) onSection()
                }
            }
        } catch (e: PermanentImportError) {
            // Captions are complete without the audio, so losing it doesn't make them fail.
            if (!doc.isCaptions) db.documents().setStatus(docId, DocStatus.FAILED, e.message)
            return IndexOutcome.Failed(e.message ?: "transcription failed")
        }
        if (doc.isCaptions) timeCaptions(docId) else db.documents().setStatus(docId, DocStatus.READY)
        return IndexOutcome.Indexed(pages = 0, ocrPages = 0, chunks = db.chunks().countForDoc(docId))
    }

    /** The section a new window starts, and its neighbours, whose boundary words it can settle. */
    private suspend fun sectionsAround(window: TranscriptWindow): Map<Long, List<Word>> {
        val step = TranscriptionPlan.STEP_MS
        val near = db.transcripts().windows(window.docId)
            .filter { it.startMs != window.startMs && it.startMs in (window.startMs - 2 * step)..(window.startMs + 2 * step) } + window
        val bySection = near.join().words.groupBy { TranscriptionPlan.sectionOf(it.startMs) }
        val present = near.map { it.startMs }.toSet()
        return listOf(window.startMs - step, window.startMs, window.startMs + step)
            .filter { it in present }
            .associateWith { section ->
                // The last window reaches past its section; if nothing follows, those words are its own.
                bySection[section].orEmpty() + if (section + step in present) emptyList() else bySection[section + step].orEmpty()
            }
    }

    private suspend fun timeCaptions(docId: Long) {
        val heard = db.transcripts().windows(docId).join().words
        for (chunk in db.chunks().forDoc(docId)) {
            val aligned = WordAligner.align(chunk.words() ?: continue, heard) ?: continue
            db.chunks().setWordTimes(chunk.id, WordTimes.encode(aligned), estimated = false)
        }
    }

    private fun List<TranscriptWindow>.join(): Transcript =
        TranscriptChunk.join(map { TranscriptChunk(it.startMs, it.endMs, WordTimes.decode(it.text, it.wordTimes).orEmpty()) })
}
