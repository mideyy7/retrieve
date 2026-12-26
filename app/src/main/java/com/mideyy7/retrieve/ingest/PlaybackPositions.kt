package com.mideyy7.retrieve.ingest

import java.util.concurrent.ConcurrentHashMap

/** Where each open recording is being played, so transcription can work just ahead of it. */
class PlaybackPositions {
    private val positions = ConcurrentHashMap<Long, Long>()

    fun set(docId: Long, positionMs: Long) {
        positions[docId] = positionMs
    }

    fun clear(docId: Long) {
        positions.remove(docId)
    }

    operator fun get(docId: Long): Long = positions[docId] ?: 0
}
