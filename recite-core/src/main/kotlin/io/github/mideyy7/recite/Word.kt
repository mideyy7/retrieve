package io.github.mideyy7.recite

/**
 * One spoken word and when it is said.
 *
 * @property text the word as it should be shown, with its punctuation and without surrounding spaces
 * @property startMs when the word starts, in milliseconds from the start of the recording
 * @property endMs when the word ends, in milliseconds; never before [startMs]
 */
public data class Word(val text: String, val startMs: Long, val endMs: Long) {
    init {
        require(startMs >= 0) { "startMs must not be negative, was $startMs" }
        require(endMs >= startMs) { "endMs ($endMs) must not be before startMs ($startMs)" }
    }
}
