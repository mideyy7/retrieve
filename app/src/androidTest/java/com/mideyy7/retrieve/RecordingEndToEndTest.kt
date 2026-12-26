package com.mideyy7.retrieve

import android.net.Uri
import androidx.media3.common.Player
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mideyy7.retrieve.data.DocStatus
import com.mideyy7.retrieve.data.DocType
import com.mideyy7.retrieve.data.transcript
import com.mideyy7.retrieve.ingest.ImportResult
import com.mideyy7.retrieve.ingest.sha256Hex
import com.mideyy7.retrieve.search.MatchTime
import com.mideyy7.retrieve.search.SearchOutcome
import com.mideyy7.retrieve.search.SearchRepository
import com.mideyy7.retrieve.speech.SpeechModel
import com.mideyy7.retrieve.ui.viewer.recordingPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/**
 * Imports a 2:37 public domain recording, plays it while it is transcribed, skips ahead, then
 * searches for a word and lands on it. Uses the real speech model, decoder, database and player.
 * Needs scripts/install_speech_model.sh. Run it in airplane mode to check nothing needs a network.
 */
@RunWith(AndroidJUnit4::class)
class RecordingEndToEndTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.retrieveApp

    @Test
    fun importPlaySeekAndSearch(): Unit = runBlocking {
        assumeTrue("speech model not installed", SpeechModel.isAvailable(app.assets))
        val file = File(app.filesDir, "gettysburg.ogg")
        instrumentation.context.assets.open("gettysburg.ogg").use { input -> file.outputStream().use { input.copyTo(it) } }
        val uri = Uri.fromFile(file)
        app.database.documents().bySha(file.inputStream().use(::sha256Hex))?.let { app.library.delete(it.id) }

        val id = (app.imports.import(uri, "gettysburg.ogg", "HIST10101", 1, DocType.AUDIO) as ImportResult.Queued).docId
        lateinit var player: Player
        try {
            // Skip to the last minute before anything is transcribed.
            app.playback.set(id, SKIP_TO)
            withContext(Dispatchers.Main) { player = recordingPlayer(app, uri, SKIP_TO, play = true) }
            withTimeout(60_000) { while (withContext(Dispatchers.Main) { !player.isPlaying }) delay(20) }

            withTimeout(TIMEOUT) { while (app.database.chunks().countForDoc(id) == 0) delay(50) }
            val first = app.database.chunks().forDoc(id).first()
            assertTrue("started at ${first.startMs}", SKIP_TO in first.startMs!!..(first.startMs!! + 30_000))
            assertEquals("the rest is still being transcribed", DocStatus.INDEXING, app.database.documents().byId(id)!!.status)

            // A finished section can be searched already.
            val early = first.text.split(' ').map { w -> w.filter(Char::isLetter) }.first { it.length > 6 }
            withTimeout(TIMEOUT) { while (search(id, "$early type:audio") == null) delay(100) }

            withTimeout(TIMEOUT) { while (app.database.documents().byId(id)!!.status == DocStatus.INDEXING) delay(200) }
            assertEquals(DocStatus.READY, app.database.documents().byId(id)!!.status)
            val words = app.database.chunks().forDoc(id).sortedBy { it.startMs }.transcript().words
            assertTrue("${words.size} words", words.size in 280..340)
            words.zipWithNext { a, b -> assertTrue("$a then $b", a.startMs <= b.startMs) }

            // The rebuild after the last section finishes a moment after READY.
            withTimeout(TIMEOUT) { while (search(id, "consecrate type:audio") == null) delay(100) }
            val at = MatchTime.of(search(id, "consecrate type:audio")!!, "consecrate")!!
            assertTrue("landed at $at", abs(at - CONSECRATE_AT) < 400)
            withContext(Dispatchers.Main) {
                player.seekTo(at)
                assertEquals(at, player.currentPosition)
            }
        } finally {
            withContext(Dispatchers.Main) { player.release() }
            app.playback.clear(id)
            app.library.delete(id)
            file.delete()
        }
    }

    /** The best match in this test's own recording: the device may have others with the same words. */
    private suspend fun search(id: Long, query: String) =
        (SearchRepository(app.database, app.keywordIndex).search(query) as SearchOutcome.Results).results
            .map { it.hit.chunk }.firstOrNull { it.docId == id }

    private companion object {
        const val SKIP_TO = 100_000L
        const val TIMEOUT = 300_000L

        /** From the same audio transcribed on a laptop (recite-core's gettysburg_chunks.tsv). */
        const val CONSECRATE_AT = 76_380L
    }
}
