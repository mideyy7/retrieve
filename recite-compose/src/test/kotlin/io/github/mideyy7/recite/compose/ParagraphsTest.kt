package io.github.mideyy7.recite.compose

import io.github.mideyy7.recite.Transcript
import io.github.mideyy7.recite.Word
import org.junit.Assert.assertEquals
import org.junit.Test

class ParagraphsTest {
    private fun transcript(texts: List<String>) = Transcript(texts.mapIndexed { i, t -> Word(t, i * 400L, i * 400L + 300) })

    @Test fun `every word is in exactly one paragraph, in order`() {
        val transcript = transcript(List(1_000) { if (it % 9 == 8) "end." else "word$it" })
        val paragraphs = paragraphsOf(transcript)
        assertEquals(transcript.words, paragraphs.flatMap { it.words })
        for (i in transcript.words.indices) {
            val p = paragraphs[paragraphs.positionOf(i)]
            assertEquals(transcript.words[i].text, p.text.substring(p.startOf(i), p.endOf(i)))
        }
        assertEquals(-1, paragraphs.positionOf(-1))
        assertEquals(-1, paragraphs.positionOf(1_000))
    }

    @Test fun `any character of a word, and the space after it, finds the word`() {
        val p = paragraphsOf(transcript(listOf("a", "binary", "tree"))).single()
        assertEquals("a binary tree", p.text)
        assertEquals(listOf(0, 0, 1, 1, 1, 1, 1, 1, 1, 2, 2, 2, 2, 2), (0..p.text.length).map(p::indexAt))
    }

    @Test fun `a long pause starts a new paragraph`() {
        val words = listOf(Word("one", 0, 300), Word("two", 400, 700), Word("three", 5_000, 5_300))
        assertEquals(listOf("one two", "three"), paragraphsOf(Transcript(words)).map { it.text })
    }

    @Test fun `an empty transcript has no paragraphs`() {
        assertEquals(emptyList<Paragraph>(), paragraphsOf(Transcript.Empty))
    }
}
