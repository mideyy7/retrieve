package com.mideyy7.retrieve.recordings

import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Debug
import android.os.SystemClock
import androidx.media3.common.Player
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mideyy7.retrieve.data.DocStatus
import com.mideyy7.retrieve.data.DocType
import com.mideyy7.retrieve.data.transcript
import com.mideyy7.retrieve.ingest.ImportResult
import com.mideyy7.retrieve.ingest.sha256Hex
import com.mideyy7.retrieve.retrieveApp
import com.mideyy7.retrieve.ui.viewer.recordingPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Times each recording in the app's files/recordings folder. Run by scripts/recording_bench.sh, which
 * copies them there and turns the output into docs/results/recordings_device.csv.
 */
@RunWith(AndroidJUnit4::class)
class RecordingBenchTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.retrieveApp
    private val dir = File(app.filesDir, "recordings")

    @Test
    fun measure(): Unit = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("recordingBench") == "true")
        val listen = InstrumentationRegistry.getArguments().getString("listen") != "false"
        val out = File(dir, "results.jsonl").apply { delete() }
        for (audio in dir.listFiles { f -> f.extension in listOf("ogg", "opus", "mp3", "m4a", "wav") }!!.sorted()) {
            val lengthMs = MediaMetadataRetriever().run {
                setDataSource(audio.path)
                extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong().also { release() }
            }
            val row = JSONObject().put("device", Build.MODEL).put("android", Build.VERSION.RELEASE)
                .put("recording", audio.name).put("audio_s", lengthMs / 1000.0)
            transcribe(audio, row, lengthMs)
            if (listen) listenWhileTranscribing(audio, row)
            out.appendText("$row\n")
        }
    }

    /** How long the whole import takes with nothing else going on, and how fast playback jumps after. */
    private suspend fun transcribe(audio: File, row: JSONObject, lengthMs: Long) {
        val started = SystemClock.elapsedRealtime()
        val id = import(audio)
        var peakKb = 0L
        while (status(id) == DocStatus.INDEXING || status(id) == DocStatus.PENDING) {
            peakKb = maxOf(peakKb, Debug.getPss())
            delay(250)
        }
        val took = SystemClock.elapsedRealtime() - started
        check(status(id) == DocStatus.READY) { "${audio.name} ended as ${status(id)}" }
        val words = app.database.chunks().forDoc(id).sortedBy { it.startMs }.transcript().words
        File(dir, "${audio.name}.words.tsv").writeText(words.joinToString("") { "${it.startMs}\t${it.endMs}\t${it.text}\n" })
        row.put("transcribe_s", took / 1000.0).put("times_real_time", lengthMs.toDouble() / took).put("peak_pss_mb", peakKb / 1024)

        val player = player(audio, play = true)
        val jumps = List(JUMPS) { i -> jump(player, words[(i + 1) * (words.size - 1) / (JUMPS + 1)].startMs) }.sorted()
        withContext(Dispatchers.Main) { player.release() }
        row.put("jump_median_ms", jumps[JUMPS / 2]).put("jump_max_ms", jumps.last())
        app.library.delete(id)
    }

    /** From asking for a word until the player's clock runs on from it. Excludes the speaker's own delay. */
    private suspend fun jump(player: Player, toMs: Long): Long = withContext(Dispatchers.Main) {
        val asked = SystemClock.elapsedRealtime()
        player.seekTo(toMs)
        while (!player.isPlaying || player.currentPosition <= toMs) delay(1)
        SystemClock.elapsedRealtime() - asked
    }

    /** Import again and press play at once: when do captions first show, and do they stay ahead? */
    private suspend fun listenWhileTranscribing(audio: File, row: JSONObject) {
        val started = SystemClock.elapsedRealtime()
        val id = import(audio)
        val player = player(audio, play = true)
        var first = -1L
        val leads = ArrayList<Long>()
        while (status(id) == DocStatus.INDEXING || status(id) == DocStatus.PENDING) {
            // Captions are ready without a gap from the start of the recording up to here.
            var readyTo = 0L
            for (w in app.database.transcripts().windows(id)) if (w.startMs <= readyTo) readyTo = maxOf(readyTo, w.endMs)
            if (readyTo > 0) {
                if (first < 0) first = SystemClock.elapsedRealtime() - started
                leads += readyTo - withContext(Dispatchers.Main) { player.currentPosition }
            }
            delay(100)
        }
        withContext(Dispatchers.Main) { player.release() }
        app.library.delete(id)
        leads.sort()
        row.put("first_caption_s", first / 1000.0)
        if (leads.isNotEmpty()) row.put("lead_min_s", leads.first() / 1000.0).put("lead_median_s", leads[leads.size / 2] / 1000.0)
    }

    private suspend fun import(audio: File): Long {
        app.database.documents().bySha(audio.inputStream().use(::sha256Hex))?.let { app.library.delete(it.id) }
        return (app.imports.import(Uri.fromFile(audio), audio.name, "BENCH10101", 1, DocType.AUDIO) as ImportResult.Queued).docId
    }

    private suspend fun status(id: Long) = app.database.documents().byId(id)!!.status

    private suspend fun player(audio: File, play: Boolean): Player = withContext(Dispatchers.Main) {
        recordingPlayer(app, Uri.fromFile(audio), 0, play).also { while (!it.isPlaying) delay(5) }
    }

    private companion object {
        const val JUMPS = 21
    }
}
