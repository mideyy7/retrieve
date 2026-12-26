package com.mideyy7.retrieve.ingest

import android.content.Context
import com.mideyy7.retrieve.speech.SpeechModel
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The app's one speech model: loaded when the first recording needs it and freed after the last, as
 * it takes well over 100 MB while in use. Recordings transcribed at the same time take turns.
 */
class SpeechService(private val context: Context) {
    private val lock = Mutex()
    private var users = 0
    private var model: SpeechModel? = null

    suspend fun <T> use(block: suspend (SpeechModel) -> T): T {
        val m = lock.withLock {
            if (!SpeechModel.isAvailable(context.assets)) throw PermanentImportError("This build has no speech model, so it can't read audio")
            (model ?: SpeechModel.load(context.assets, threads()).also { model = it }).also { users++ }
        }
        try {
            return block(m)
        } finally {
            withContext(NonCancellable) {
                lock.withLock {
                    if (--users == 0) {
                        model?.close()
                        model = null
                    }
                }
            }
        }
    }

    /** Phones pair a few fast cores with slow ones; using the slow ones too makes everything wait for them. */
    private fun threads() = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(2, 4)
}
