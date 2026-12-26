package io.github.mideyy7.recite

import kotlin.math.abs

/**
 * The words a speech model heard in one stretch of a recording.
 *
 * Speech models work on short stretches, and a word on the edge of one is cut in half. Overlap
 * neighbouring stretches by a second or two and [join] them: each word in the overlap is then kept
 * once, from the stretch that heard all of it.
 *
 * @property startMs where the stretch of audio starts, in milliseconds from the start of the recording
 * @property endMs where the stretch of audio ends
 * @property words what was heard, timed from the start of the recording (not of the stretch)
 */
public class TranscriptChunk(public val startMs: Long, public val endMs: Long, words: List<Word>) {
    init {
        require(endMs >= startMs) { "endMs ($endMs) must not be before startMs ($startMs)" }
    }

    /** The words heard in this stretch, sorted by start time. */
    public val words: List<Word> = words.sortedBy { it.startMs }

    public companion object {
        /**
         * Joins [chunks] into one transcript, removing words heard twice where chunks overlap.
         *
         * The chunks can be in any order and some may still be missing, so this can be called again
         * each time another chunk is ready.
         */
        public fun join(chunks: List<TranscriptChunk>): Transcript {
            val out = ArrayList<Word>(chunks.sumOf { it.words.size })
            var previousEnd = Long.MIN_VALUE
            for (chunk in chunks.sortedBy { it.startMs }) {
                if (chunk.startMs < previousEnd) {
                    out.splice(chunk, overlapEnd = minOf(previousEnd, chunk.endMs))
                } else {
                    out.addAll(chunk.words)
                }
                previousEnd = maxOf(previousEnd, chunk.endMs)
            }
            return Transcript(out)
        }
    }
}

/** How far apart two chunks may place the same word and still agree that it is the same one. */
private const val SAME_WORD_MS = 500L

/**
 * Adds [next] to the words so far, which run on until [overlapEnd].
 *
 * Both sides heard the overlap. The best place to switch from one to the other is a word they agree
 * on, as close as possible to the middle, where neither side is near its cut edge. Without one, the
 * switch is made in the middle by time.
 */
private fun ArrayList<Word>.splice(next: TranscriptChunk, overlapEnd: Long) {
    val middle = (next.startMs + overlapEnd) / 2
    var from = size
    while (from > 0 && this[from - 1].endMs > next.startMs) from--

    var bestLeft = -1
    var bestRight = -1
    var bestDistance = Long.MAX_VALUE
    for (left in from until size) {
        val a = this[left]
        for ((right, b) in next.words.withIndex()) {
            if (b.startMs >= overlapEnd) break
            if (abs(a.startMs - b.startMs) > SAME_WORD_MS || a.key() != b.key() || a.key().isEmpty()) continue
            // Distance from the middle, then how well the times agree: "the" may occur twice.
            val distance = abs(a.middle() - middle) + abs(a.startMs - b.startMs)
            if (distance < bestDistance) {
                bestDistance = distance
                bestLeft = left
                bestRight = right
            }
        }
    }

    if (bestLeft >= 0) {
        truncate(bestLeft + 1)
        addAll(next.words.subList(bestRight + 1, next.words.size))
        return
    }
    while (size > from && last().middle() >= middle) removeAt(size - 1)
    val kept = next.words.dropWhile { it.middle() < middle }.toMutableList()
    // The two sides can place one word on different sides of the middle. Keep it once.
    val a = lastOrNull()
    val b = kept.firstOrNull()
    if (a != null && b != null && (a.key() == b.key() && abs(a.startMs - b.startMs) <= SAME_WORD_MS || a.covers(b))) {
        kept.removeAt(0)
    }
    addAll(kept)
}

private fun Word.middle() = (startMs + endMs) / 2

/** The word without case or punctuation, so "Heap," and "heap" count as the same. */
private fun Word.key() = text.lowercase().filter { it.isLetterOrDigit() }

/** Whether more than half of the shorter word is said during the other. */
private fun Word.covers(other: Word): Boolean {
    val shared = minOf(endMs, other.endMs) - maxOf(startMs, other.startMs)
    return shared * 2 > minOf(endMs - startMs, other.endMs - other.startMs)
}

private fun ArrayList<Word>.truncate(newSize: Int) {
    while (size > newSize) removeAt(size - 1)
}
