package com.mideyy7.retrieve.ingest

import io.github.mideyy7.recite.Word
import kotlin.math.abs

/**
 * Gives captions measured word times. The captions keep their own words, which a lecturer or the
 * portal has usually corrected; the speech model only says when each was spoken.
 */
object WordAligner {
    /** How far an estimated caption time may be from where the word was heard. */
    private const val REACH_MS = 6_000L

    /** Fewer matches than this and the audio probably isn't this recording's. */
    private const val MIN_MATCHED = 0.4

    /**
     * [captions] with times taken from [heard], or null if too few words match to trust it.
     * Words the model heard differently are spread between their matched neighbours.
     */
    fun align(captions: List<Word>, heard: List<Word>): List<Word>? {
        if (captions.isEmpty()) return null
        val from = captions.first().startMs - REACH_MS
        val to = captions.last().endMs + REACH_MS
        val near = heard.filter { it.startMs in from..to }
        val match = longestCommonMatch(captions, near)
        val matched = match.count { it >= 0 }
        if (matched == 0 || matched < captions.size * MIN_MATCHED) return null

        val out = ArrayList<Word>(captions.size)
        var i = 0
        while (i < captions.size) {
            if (match[i] >= 0) {
                out += near[match[i]].copy(text = captions[i].text)
                i++
                continue
            }
            var end = i
            while (end < captions.size && match[end] < 0) end++
            val run = captions.subList(i, end)
            // With nothing matched on one side, keep the captions' own length for that stretch.
            val length = run.last().endMs - run.first().startMs
            val before = out.lastOrNull()?.endMs
            val after = if (end < captions.size) near[match[end]].startMs else null
            val start = before ?: (after!! - length).coerceAtLeast(0)
            out += spread(run, start, (after ?: (start + length)).coerceAtLeast(start))
            i = end
        }
        return out
    }

    private fun spread(words: List<Word>, startMs: Long, endMs: Long): List<Word> {
        val total = words.sumOf { it.text.length + 2 }
        var before = 0
        return words.map { w ->
            val start = startMs + (endMs - startMs) * before / total
            before += w.text.length + 2
            Word(w.text, start, startMs + (endMs - startMs) * before / total)
        }
    }

    /** For each caption word, the index of the heard word it matches, or -1; order is kept. */
    private fun longestCommonMatch(captions: List<Word>, heard: List<Word>): IntArray {
        val a = captions.map(::key)
        val b = heard.map(::key)
        fun same(i: Int, j: Int) = a[i].isNotEmpty() && a[i] == b[j] && abs(captions[i].startMs - heard[j].startMs) <= REACH_MS
        val best = Array(a.size + 1) { IntArray(b.size + 1) }
        for (i in a.indices.reversed()) for (j in b.indices.reversed()) {
            best[i][j] = if (same(i, j)) best[i + 1][j + 1] + 1 else maxOf(best[i + 1][j], best[i][j + 1])
        }
        val out = IntArray(a.size) { -1 }
        var i = 0
        var j = 0
        while (i < a.size && j < b.size) {
            when {
                same(i, j) -> out[i++] = j++
                best[i + 1][j] >= best[i][j + 1] -> i++
                else -> j++
            }
        }
        return out
    }

    private fun key(word: Word) = word.text.lowercase().filter { it.isLetterOrDigit() }
}
