package com.mideyy7.retrieve.search

import com.mideyy7.retrieve.data.Chunk
import com.mideyy7.retrieve.data.words

/** Finds the moment in a recording that a search result is really about. */
object MatchTime {
    private val WORD = Regex("[\\p{L}\\p{N}]+")
    private const val NEARBY_WORDS = 12

    /**
     * When the words of [query] are said in [chunk]: at the first matching word of the place where
     * most of them come together. Falls back to the start of the chunk when it has no word times, or
     * was found by meaning and shares no words with the query. Null if it isn't from a recording.
     */
    fun of(chunk: Chunk, query: String): Long? = of(chunk, Snippets.queryTerms(query))

    /** As above, for a query already split into its [terms]. */
    fun of(chunk: Chunk, terms: Set<String>): Long? {
        val start = chunk.startMs ?: return null
        val words = chunk.words() ?: return start
        val matches = words.map { w -> WORD.findAll(w.text.lowercase()).map { it.value }.filter { it in terms }.toSet() }
        val best = matches.indices.filter { matches[it].isNotEmpty() }
            .maxByOrNull { i -> matches.subList(i, minOf(i + NEARBY_WORDS, matches.size)).flatten().toSet().size }
        return best?.let { words[it].startMs } ?: start
    }
}
