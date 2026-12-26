package com.mideyy7.retrieve.ingest

/**
 * How a recording is cut up for the speech model, and which piece to do next.
 *
 * Each window is up to 30 s, the most the model hears at once, and starts 28 s after the one before.
 * The 2 s both hear is where they are joined, so no word is lost on a cut. The 28 s from one start to
 * the next is a section: the words it ends up with become one search chunk.
 */
class TranscriptionPlan(val durationMs: Long) {
    /** Start of every window. A last piece already inside the previous window's overlap isn't its own. */
    val starts: List<Long> =
        generateSequence(0L) { it + STEP_MS }.takeWhile { it == 0L || it + OVERLAP_MS < durationMs }.toList()

    fun endOf(startMs: Long): Long = minOf(startMs + STEP_MS + OVERLAP_MS, durationMs)

    /**
     * The next window to transcribe: the one being played, then those after it in order, then
     * whatever was skipped from the start. Asked again after each window, so a seek takes effect at
     * the next one. Null when all are [done].
     */
    fun next(done: Set<Long>, positionMs: Long): Long? {
        val playing = (positionMs.coerceAtLeast(0) / STEP_MS * STEP_MS).coerceAtMost(starts.last())
        return starts.firstOrNull { it >= playing && it !in done } ?: starts.firstOrNull { it !in done }
    }

    companion object {
        const val STEP_MS = 28_000L
        const val OVERLAP_MS = 2_000L

        fun sectionOf(timeMs: Long) = timeMs / STEP_MS * STEP_MS
    }
}
