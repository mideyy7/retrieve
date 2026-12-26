package com.mideyy7.retrieve.speech

/**
 * Turns interleaved 16-bit audio into the 16 kHz mono the speech model expects, as it is decoded.
 * Each output sample is the average of the input it covers, which also removes most of what is too
 * high-pitched for 16 kHz to hold.
 */
internal class Resampler(private val inputRate: Int, private val channels: Int, capacity: Int) {
    private var out = FloatArray(capacity.coerceAtLeast(16))
    private var size = 0
    private var frame = 0L // input frames seen
    private var sum = 0f
    private var count = 0
    private var last = 0f

    fun add(samples: ShortArray, length: Int) {
        var i = 0
        while (i + channels <= length) {
            var mixed = 0f
            for (c in 0 until channels) mixed += samples[i + c]
            i += channels
            add(mixed / channels / 32_768f)
        }
    }

    private fun add(value: Float) {
        sum += value
        count++
        last = value
        frame++
        // Emit every output sample whose span ends by this input frame (several, if upsampling).
        while ((size + 1L) * inputRate <= frame * OUTPUT_RATE) {
            if (size == out.size) out = out.copyOf(size * 2)
            out[size++] = if (count > 0) sum / count else last
            sum = 0f
            count = 0
        }
    }

    fun result(): FloatArray = out.copyOf(size)

    companion object {
        const val OUTPUT_RATE = 16_000
    }
}
