package io.github.mideyy7.recite.compose

import androidx.compose.runtime.Immutable
import io.github.mideyy7.recite.Transcript
import io.github.mideyy7.recite.Word

/**
 * A run of words shown as one block of text. The list is lazy by paragraph, so only the few on
 * screen are laid out however long the recording is.
 */
@Immutable
internal class Paragraph(val firstIndex: Int, val words: List<Word>) {
    val text: String
    private val starts = IntArray(words.size)

    init {
        val builder = StringBuilder()
        words.forEachIndexed { i, word ->
            if (i > 0) builder.append(' ')
            starts[i] = builder.length
            builder.append(word.text)
        }
        text = builder.toString()
    }

    val lastIndex get() = firstIndex + words.size - 1

    fun startOf(index: Int) = starts[index - firstIndex]

    fun endOf(index: Int) = startOf(index) + words[index - firstIndex].text.length

    /** The transcript index of the word at a character [offset]; a space belongs to the word before it. */
    fun indexAt(offset: Int): Int {
        val found = starts.binarySearch(offset)
        return firstIndex + (if (found >= 0) found else -found - 2).coerceIn(0, words.lastIndex)
    }

    // Unchanged paragraphs compare equal when captions grow, so they are not composed again.
    override fun equals(other: Any?) = other is Paragraph && firstIndex == other.firstIndex && words == other.words

    override fun hashCode() = 31 * firstIndex + words.hashCode()
}

/** Splits at long pauses, and at the end of a sentence once a paragraph is long enough. */
internal fun paragraphsOf(transcript: Transcript): List<Paragraph> {
    val words = transcript.words
    val out = ArrayList<Paragraph>()
    var first = 0
    for (i in words.indices) {
        val length = i - first + 1
        val next = words.getOrNull(i + 1)
        val ends = next == null ||
            next.startMs - words[i].endMs >= PAUSE_MS ||
            length >= MAX_WORDS ||
            (length >= MIN_WORDS && words[i].text.trimEnd('"', '\'', ')').lastOrNull() in SENTENCE_ENDS)
        if (ends) {
            out += Paragraph(first, words.subList(first, i + 1))
            first = i + 1
        }
    }
    return out
}

/** The position in the list of the paragraph holding word [index], or -1. */
internal fun List<Paragraph>.positionOf(index: Int): Int {
    if (index < 0) return -1
    val found = binarySearch { p -> if (p.lastIndex < index) -1 else if (p.firstIndex > index) 1 else 0 }
    return if (found >= 0) found else -1
}

private const val PAUSE_MS = 2_500L
private const val MIN_WORDS = 25
private const val MAX_WORDS = 70
private val SENTENCE_ENDS = setOf('.', '?', '!', '…')
