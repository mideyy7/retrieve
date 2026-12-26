package io.github.mideyy7.recite

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals

class TranscriptChunkTest {
    private fun words(vararg w: Pair<String, Long>, length: Long = 300) = w.map { Word(it.first, it.second, it.second + length) }
    private fun texts(vararg chunks: TranscriptChunk) = TranscriptChunk.join(chunks.toList()).words.joinToString(" ") { it.text }

    @Test fun `keeps each word once when both chunks heard the overlap`() {
        val a = TranscriptChunk(0, 10_000, words("a" to 7_000, "binary" to 8_200, "search" to 8_900, "tr" to 9_800, length = 200))
        val b = TranscriptChunk(8_000, 18_000, words("nary" to 8_000, "search" to 8_930, "tree" to 9_810, "is" to 10_400))
        assertEquals("a binary search tree is", texts(a, b))
    }

    @Test fun `ignores case and punctuation when matching`() {
        val a = TranscriptChunk(0, 10_000, words("the" to 8_500, "heap" to 9_000))
        val b = TranscriptChunk(8_000, 18_000, words("The" to 8_520, "Heap." to 9_050, "Next" to 9_900))
        assertEquals("the heap Next", texts(a, b))
    }

    @Test fun `switches by time when the chunks heard different words`() {
        val a = TranscriptChunk(0, 10_000, words("left" to 8_100, "wrong" to 9_600))
        val b = TranscriptChunk(8_000, 18_000, words("bad" to 8_100, "right" to 9_500))
        assertEquals("left right", texts(a, b))
    }

    @Test fun `a word placed either side of the switch is kept once`() {
        val a = TranscriptChunk(0, 10_000, listOf(Word("cash", 8_700, 9_200)))
        val b = TranscriptChunk(8_000, 18_000, listOf(Word("cache", 8_800, 9_300), Word("miss", 9_400, 9_800)))
        assertEquals("cash miss", texts(a, b))
    }

    @Test fun `repeated words are not collapsed`() {
        val a = TranscriptChunk(0, 10_000, words("very" to 8_600, "very" to 9_000, "good" to 9_400))
        val b = TranscriptChunk(8_000, 18_000, words("very" to 8_600, "very" to 9_000, "good" to 9_400, "yes" to 10_500))
        assertEquals("very very good yes", texts(a, b))
    }

    @Test fun `accepts chunks in any order with some missing`() {
        val a = TranscriptChunk(0, 10_000, words("one" to 1_000))
        val b = TranscriptChunk(8_000, 18_000, words("two" to 12_000))
        val d = TranscriptChunk(24_000, 34_000, words("four" to 30_000))
        assertEquals("one two four", texts(d, a, b))
    }

    @Test fun `no chunks and silent chunks give an empty transcript`() {
        assertEquals(Transcript.Empty, TranscriptChunk.join(emptyList()))
        assertEquals(Transcript.Empty, TranscriptChunk.join(listOf(TranscriptChunk(0, 10, emptyList()), TranscriptChunk(5, 15, emptyList()))))
    }

    /** Cuts known speech into overlapping chunks the way a model would hear it, and checks nothing changes. */
    @Test fun `random speech survives being cut up and joined`() {
        repeat(200) { seed ->
            val random = Random(seed)
            val vocabulary = listOf("the", "a", "tree", "node", "is", "left", "right", "of")
            var t = 0L
            val truth = List(400) {
                t += random.nextLong(20, 400)
                Word(vocabulary.random(random), t, t + random.nextLong(80, 500)).also { w -> t = w.endMs }
            }
            val chunks = (0..(t / 28_000)).map { k ->
                val start = k * 28_000
                val end = start + 30_000
                val heard = truth.filter { it.endMs > start && it.startMs < end }.map { w ->
                    val cut = w.startMs < start || w.endMs > end
                    val shift = random.nextLong(-15, 16)
                    val s = (w.startMs + shift).coerceAtLeast(start)
                    Word(if (cut) "~" + w.text.take(1) else w.text, s, (w.endMs + shift).coerceIn(s, maxOf(s, end)))
                }
                TranscriptChunk(start, end, heard)
            }
            assertEquals(truth.map { it.text }, TranscriptChunk.join(chunks.shuffled(random)).words.map { it.text }, "seed $seed")
        }
    }
}
