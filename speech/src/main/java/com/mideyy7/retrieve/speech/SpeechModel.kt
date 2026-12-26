package com.mideyy7.retrieve.speech

import android.content.res.AssetManager
import io.github.mideyy7.recite.Word
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.IOException

/**
 * Whisper tiny.en running on the device (whisper.cpp, CPU). Hears up to 30 s at a time and returns
 * each word with when it was said. The model file comes from scripts/install_speech_model.sh.
 */
class SpeechModel private constructor(private var handle: Long) : Closeable {
    private val lock = Mutex()

    /** The words in 16 kHz mono [samples], timed from the first sample. Cancelling the caller stops the model. */
    suspend fun transcribe(samples: FloatArray): List<Word> = lock.withLock {
        withContext(Dispatchers.Default) {
            check(handle != 0L) { "SpeechModel is closed" }
            val model = handle
            coroutineScope {
                // The native call blocks this thread, so cancellation has to reach it from another one.
                val watcher = launch(start = CoroutineStart.UNDISPATCHED) {
                    try {
                        awaitCancellation()
                    } finally {
                        nativeCancel(model)
                    }
                }
                val bytes = try {
                    nativeTranscribe(model, samples)
                } finally {
                    watcher.cancel()
                }
                ensureActive() // null because we were cancelled is not a failure
                parse(bytes ?: throw IOException("The speech model failed"))
            }
        }
    }

    /** Frees the model. Don't call while a transcription is running. */
    override fun close() {
        if (handle != 0L) nativeFree(handle)
        handle = 0
    }

    private external fun nativeTranscribe(handle: Long, samples: FloatArray): ByteArray?
    private external fun nativeCancel(handle: Long)
    private external fun nativeFree(handle: Long)
    private external fun nativeLoad(assets: AssetManager, name: String, threads: Int): Long

    companion object {
        private const val ASSET = "speech/ggml-tiny.en-q5_1.bin"

        /** False in a build made without the model file. */
        fun isAvailable(assets: AssetManager): Boolean = assets.list("speech").orEmpty().any { ASSET.endsWith("/$it") }

        fun load(assets: AssetManager, threads: Int): SpeechModel {
            System.loadLibrary("retrieve_speech")
            val model = SpeechModel(0)
            model.handle = model.nativeLoad(assets, ASSET, threads)
            if (model.handle == 0L) throw IOException("Can't load the speech model")
            return model
        }

        internal fun parse(bytes: ByteArray): List<Word> = bytes.toString(Charsets.UTF_8).lineSequence()
            .filter { it.isNotEmpty() }
            .map { line -> line.split('\t', limit = 3).let { Word(it[2].filterNot(Char::isWhitespace), it[0].toLong(), it[1].toLong()) } }
            .filter { it.text.isNotEmpty() }
            .toList()
    }
}
