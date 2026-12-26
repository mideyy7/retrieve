package io.github.mideyy7.recite

/**
 * The words of a recording in the order they are spoken.
 *
 * A transcript never changes once made, so it is safe to share between threads. To show captions
 * while they are still being produced, make a longer transcript with [plus] and hand that over.
 *
 * @param words the words, in any order; they are sorted by start time
 */
public class Transcript(words: List<Word>) {
    /** The words, sorted by start time. */
    public val words: List<Word> = if (words.isSorted()) words.toList() else words.sortedBy { it.startMs }

    /**
     * The index in [words] of the word at [positionMs], or -1 if there is none.
     *
     * Speech has short gaps between words. During a gap the word before it still counts for
     * [holdMs] milliseconds, so a highlight doesn't flicker off between words. Pass 0 to get a word
     * only while it is being spoken. If two words overlap, the later one wins.
     *
     * This is a binary search, so it is cheap to call often on a long transcript.
     */
    public fun indexAt(positionMs: Long, holdMs: Long = 0): Int {
        val index = lastStartedBy(positionMs)
        if (index < 0) return -1
        return if (positionMs < words[index].endMs + holdMs) index else -1
    }

    /** A transcript with [more] words added. They may belong anywhere, not only at the end. */
    public operator fun plus(more: List<Word>): Transcript = if (more.isEmpty()) this else Transcript(words + more)

    /** Index of the last word that starts at or before [positionMs], or -1. */
    private fun lastStartedBy(positionMs: Long): Int {
        var low = 0
        var high = words.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (words[mid].startMs <= positionMs) low = mid + 1 else high = mid
        }
        return low - 1
    }

    override fun equals(other: Any?): Boolean = other is Transcript && words == other.words

    override fun hashCode(): Int = words.hashCode()

    override fun toString(): String = "Transcript(${words.size} words)"

    public companion object {
        /** A transcript with no words, for a recording that hasn't been transcribed yet. */
        public val Empty: Transcript = Transcript(emptyList())
    }
}

private fun List<Word>.isSorted(): Boolean {
    for (i in 1 until size) if (this[i - 1].startMs > this[i].startMs) return false
    return true
}
