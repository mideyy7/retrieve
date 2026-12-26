package com.mideyy7.retrieve.ingest

import com.mideyy7.retrieve.data.Document
import com.mideyy7.retrieve.data.RetrieveDatabase
import com.mideyy7.retrieve.data.WordTimes

/**
 * Gives recordings imported before word times existed (schema v3 and older) estimated ones. They
 * were imported as captions with no audio, so there is nothing to measure from until the student
 * adds it. Text, keys and embeddings stay as they are, and the old transcript works throughout.
 */
class WordTimeUpgrade(private val db: RetrieveDatabase, private val readCaptions: (Document) -> String) {
    /** Returns how many recordings were upgraded. */
    suspend fun run(): Int {
        val docs = db.documents().withoutWordTimes()
        for (doc in docs) {
            // The caption file has a time for every line, which is far better than one per chunk.
            val fromFile = try {
                TimedChunker.merge(WebVtt.parse(readCaptions(doc))).associateBy { it.startMs }
            } catch (_: PermanentImportError) {
                emptyMap()
            }
            val chunks = db.chunks().forDoc(doc.id).filter { it.startMs != null }.sortedBy { it.startMs }
            chunks.forEachIndexed { i, chunk ->
                if (chunk.wordTimes != null) return@forEachIndexed
                val start = chunk.startMs!!
                val words = fromFile[start]?.takeIf { it.text == chunk.text }?.words ?: run {
                    val longest = start + chunk.text.split(' ').size * SLOWEST_WORD_MS
                    WordTimes.estimate(chunk.text, start, minOf(chunks.getOrNull(i + 1)?.startMs ?: longest, longest))
                }
                db.chunks().setWordTimes(chunk.id, WordTimes.encode(words), estimated = true)
            }
        }
        return docs.size
    }

    private companion object {
        const val SLOWEST_WORD_MS = 600L
    }
}
