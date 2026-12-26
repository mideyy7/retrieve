package com.mideyy7.retrieve.speech

import io.github.mideyy7.recite.Word
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class SpeechTest {
    private fun tone(rate: Int, channels: Int, hz: Double = 440.0, seconds: Int = 2) =
        ShortArray(rate * channels * seconds) { (sin(2 * PI * hz * (it / channels) / rate) * 16_000).toInt().toShort() }

    @Test fun everyRateBecomes16kHzMonoOfTheSameLengthAndPitch() {
        for (rate in listOf(8_000, 16_000, 22_050, 44_100, 48_000)) for (channels in 1..2) {
            val out = Resampler(rate, channels, 100).also { r -> tone(rate, channels).let { r.add(it, it.size) } }.result()
            assertEquals("$rate Hz", 32_000, out.size)
            val crossings = (1 until out.size).count { out[it - 1] < 0 && out[it] >= 0 }
            assertTrue("$rate Hz: $crossings", abs(crossings - 880) <= 2)
        }
    }

    @Test fun decodedPiecesJoinWithoutASeam() {
        val input = tone(44_100, 2)
        val whole = Resampler(44_100, 2, 100).also { it.add(input, input.size) }.result()
        val pieces = Resampler(44_100, 2, 100)
        input.toList().chunked(1_152 * 2).forEach { p -> pieces.add(p.toShortArray(), p.size) }
        assertTrue(whole.contentEquals(pieces.result()))
    }

    @Test fun readsWordsFromTheNativeSide() {
        val words = SpeechModel.parse("0\t300\tDon’t\n300\t640\tpanic.\n".toByteArray())
        assertEquals(listOf(Word("Don’t", 0, 300), Word("panic.", 300, 640)), words)
        assertEquals(emptyList<Word>(), SpeechModel.parse(ByteArray(0)))
    }
}
