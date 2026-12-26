package com.mideyy7.retrieve.data

import io.github.mideyy7.recite.Transcript
import io.github.mideyy7.recite.Word
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Word times as stored next to a text: two little-endian int32s (start and end, in ms) for each
 * space-separated word. The text itself stays the only copy of the words, so search, snippets and
 * embeddings are unaffected by whether a chunk has times.
 */
object WordTimes {
    fun textOf(words: List<Word>): String = words.joinToString(" ") { it.text }

    fun encode(words: List<Word>): ByteArray {
        val buffer = ByteBuffer.allocate(words.size * BYTES).order(ByteOrder.LITTLE_ENDIAN)
        for (w in words) buffer.putInt(w.startMs.toInt()).putInt(w.endMs.toInt())
        return buffer.array()
    }

    /** Null if there are no times, or they don't belong to this [text]. */
    fun decode(text: String, times: ByteArray?): List<Word>? {
        if (times == null) return null
        val texts = if (text.isEmpty()) emptyList() else text.split(' ')
        if (times.size != texts.size * BYTES) return null
        val buffer = ByteBuffer.wrap(times).order(ByteOrder.LITTLE_ENDIAN)
        return texts.map { Word(it, buffer.getInt().toLong(), buffer.getInt().toLong()) }
    }

    /**
     * Guesses word times inside a stretch of speech whose start and end are known, giving longer
     * words more time. Only for captions with no audio to measure from; always stored as estimated.
     */
    fun estimate(text: String, startMs: Long, endMs: Long): List<Word> {
        val texts = text.split(' ').filter { it.isNotEmpty() }
        // Every word also costs a little time however short it is.
        val total = texts.sumOf { it.length + 2 }
        var before = 0
        return texts.map { t ->
            val start = startMs + (endMs - startMs) * before / total
            before += t.length + 2
            Word(t, start, startMs + (endMs - startMs) * before / total)
        }
    }

    private const val BYTES = 8
}

/** This chunk's words with their times, or null if it has none yet. */
fun Chunk.words(): List<Word>? = WordTimes.decode(text, wordTimes)

/** Every timed word of a recording. Chunks still without times are left out. */
fun List<Chunk>.transcript(): Transcript = Transcript(flatMap { it.words().orEmpty() })
