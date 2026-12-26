package com.mideyy7.retrieve.speech

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.io.Closeable
import java.io.IOException
import java.nio.ByteOrder

/** Reads any stretch of an audio file with the phone's own decoders. Not thread-safe. */
class AudioFile(context: Context, uri: Uri) : Closeable {
    private val extractor = MediaExtractor()
    private val format: MediaFormat
    val durationMs: Long

    init {
        try {
            extractor.setDataSource(context, uri, null)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/")
            } ?: throw IOException("This file has no audio")
            format = extractor.getTrackFormat(track)
            extractor.selectTrack(track)
            if (!format.containsKey(MediaFormat.KEY_DURATION)) throw IOException("This file doesn't say how long it is")
            durationMs = format.getLong(MediaFormat.KEY_DURATION) / 1_000
        } catch (e: Exception) {
            extractor.release()
            throw e
        }
    }

    /** 16 kHz mono samples from [startMs] to [endMs], or fewer if the file ends first. */
    fun read(startMs: Long, endMs: Long): FloatArray {
        val startUs = startMs * 1_000
        val endUs = endMs * 1_000
        extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        val codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
        try {
            codec.configure(format, null, null, 0)
            codec.start()
            return decode(codec, startUs, endUs)
        } finally {
            codec.release()
        }
    }

    private fun decode(codec: MediaCodec, startUs: Long, endUs: Long): FloatArray {
        val capacity = ((endUs - startUs) * Resampler.OUTPUT_RATE / 1_000_000).toInt() + 16
        val info = MediaCodec.BufferInfo()
        var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        var resampler: Resampler? = null
        var inputDone = false
        var idle = 0
        while (true) {
            if (!inputDone) {
                val index = codec.dequeueInputBuffer(TIMEOUT_US)
                if (index >= 0) {
                    val size = extractor.readSampleData(codec.getInputBuffer(index)!!, 0)
                    if (size < 0 || extractor.sampleTime >= endUs) {
                        codec.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        codec.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
            }
            val index = codec.dequeueOutputBuffer(info, TIMEOUT_US)
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                rate = codec.outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                channels = codec.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                val encoding = codec.outputFormat.getInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                if (encoding != AudioFormat.ENCODING_PCM_16BIT) throw IOException("Unsupported audio encoding")
            }
            if (index < 0) {
                if (++idle > MAX_IDLE) throw IOException("The audio decoder stopped responding")
                continue
            }
            idle = 0
            if (info.size > 0) {
                val shorts = codec.getOutputBuffer(index)!!.order(ByteOrder.nativeOrder()).asShortBuffer()
                val samples = ShortArray(info.size / 2)
                shorts.get(samples)
                // Decoding starts at a sync point before the stretch and may run past it: keep only what's asked for.
                fun offset(us: Long) = (us * rate / 1_000_000 * channels).coerceIn(0, samples.size.toLong()).toInt()
                val from = offset(startUs - info.presentationTimeUs)
                val to = offset(endUs - info.presentationTimeUs)
                if (to > from) {
                    val target = resampler ?: Resampler(rate, channels, capacity).also { resampler = it }
                    val part = samples.copyOfRange(from, to)
                    target.add(part, part.size)
                }
            }
            val finished = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0 || info.presentationTimeUs >= endUs
            codec.releaseOutputBuffer(index, false)
            if (finished) return resampler?.result() ?: FloatArray(0)
        }
    }

    override fun close() = extractor.release()

    private companion object {
        const val TIMEOUT_US = 10_000L
        const val MAX_IDLE = 500
    }
}
