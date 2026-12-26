package com.mideyy7.retrieve.ui.viewer

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import androidx.navigation.toRoute
import com.mideyy7.retrieve.RetrieveApp
import com.mideyy7.retrieve.data.Chunk
import com.mideyy7.retrieve.data.DocStatus
import com.mideyy7.retrieve.data.DocType
import com.mideyy7.retrieve.data.Document
import com.mideyy7.retrieve.data.transcript
import com.mideyy7.retrieve.ingest.CaptionExport
import com.mideyy7.retrieve.ingest.TranscriptionPlan
import com.mideyy7.retrieve.retrieveApp
import com.mideyy7.retrieve.ui.ViewerRoute
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One place in a file: a slide/page (with [page]) or a stretch of a recording (with [startMs]). */
data class ViewerPage(val page: Int?, val startMs: Long?, val text: String)

data class ViewerState(val doc: Document, val pages: List<ViewerPage>, val initialIndex: Int)

/**
 * A page's text put back together from its chunks. Long pages were split into windows that share
 * [overlap] words with the previous one (see Chunker), so each later window adds only its tail.
 */
fun joinPageChunks(parts: List<String>, overlap: Int = 40): String =
    parts.withIndex().joinToString(" ") { (i, text) ->
        if (i == 0) text else text.split(' ').drop(overlap).joinToString(" ")
    }.trim()

/**
 * Every page of a PDF in order (1..[pageCount], empty text where nothing was indexed, e.g. a picture
 * slide), or every timed stretch of a recording.
 */
fun viewerPages(type: DocType, chunks: List<Chunk>, pageCount: Int?): List<ViewerPage> {
    if (type == DocType.AUDIO) {
        return chunks.filter { it.startMs != null }.sortedBy { it.startMs }.map { ViewerPage(null, it.startMs, it.text) }
    }
    val byPage = chunks.filter { it.page != null }.groupBy { it.page!! }
    val count = maxOf(pageCount ?: 0, byPage.keys.maxOrNull() ?: 0)
    return (1..count).map { p -> ViewerPage(p, null, joinPageChunks(byPage[p].orEmpty().sortedBy { it.id }.map { it.text })) }
}

class ViewerViewModel(app: Application, saved: SavedStateHandle) : AndroidViewModel(app) {
    val route: ViewerRoute = saved.toRoute<ViewerRoute>()

    private val _state = MutableStateFlow<ViewerState?>(null)
    val state: StateFlow<ViewerState?> = _state.asStateFlow()

    private val _missing = MutableStateFlow(false)
    /** The document was deleted while this screen was in the back stack. */
    val missing: StateFlow<Boolean> = _missing.asStateFlow()

    /** The recording's transcript, filling in while it is transcribed. */
    private val _recording = MutableStateFlow(RecordingState())
    val recording: StateFlow<RecordingState> = _recording.asStateFlow()

    /** Set once a recording with audio is open. Lives here so playback continues through a rotation. */
    private val _player = MutableStateFlow<Player?>(null)
    val player: StateFlow<Player?> = _player.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    init {
        viewModelScope.launch { followRecording(app.retrieveApp) }
        viewModelScope.launch {
            val a = app.retrieveApp
            val doc = a.database.documents().byId(route.docId)
            if (doc == null) {
                _missing.value = true
                return@launch
            }
            val chunks = a.database.chunks().forDoc(doc.id)
            val count = if (doc.type == DocType.AUDIO) null else a.slides.pageCount(doc.id)
            val pages = viewerPages(doc.type, chunks, count)
            val start = pages.indexOfFirst {
                if (route.startMs >= 0) it.startMs == route.startMs else it.page == route.page
            }.coerceAtLeast(0)
            _state.value = ViewerState(doc, pages, start)
        }
    }

    private suspend fun followRecording(app: RetrieveApp) {
        val db = app.database
        if (db.documents().byId(route.docId)?.type != DocType.AUDIO) return
        combine(
            db.documents().observeById(route.docId),
            db.chunks().observeForDoc(route.docId),
            db.transcripts().observeWindowCount(route.docId),
        ) { doc, chunks, done -> Triple(doc, chunks, done) }.collect { (doc, chunks, done) ->
            if (doc == null) return@collect
            doc.audioUri?.let { audio -> if (_player.value == null) open(audio) }
            val total = _player.value?.duration?.takeIf { it > 0 }?.let { TranscriptionPlan(it).starts.size }
            val busy = doc.status == DocStatus.INDEXING || doc.status == DocStatus.PENDING
            val next = withContext(Dispatchers.Default) {
                RecordingState(
                    transcript = chunks.transcript(),
                    transcribing = if (busy) total?.let { (done * 100 / it).coerceAtMost(99) } ?: 0 else null,
                    estimated = chunks.any { it.wordTimesEstimated },
                )
            }
            _recording.value = next
        }
    }

    private fun open(audio: String) {
        val from = if (route.playMs >= 0) route.playMs else route.startMs.coerceAtLeast(0)
        val player = recordingPlayer(getApplication(), Uri.parse(audio), from, play = route.playMs >= 0)
        _player.value = player
        val positions = getApplication<Application>().retrieveApp.playback
        // Tells the transcriber where to work. Read often enough that a seek is seen at its next window.
        viewModelScope.launch {
            while (true) {
                positions.set(route.docId, player.currentPosition)
                delay(500)
            }
        }
    }

    fun addAudio(uri: Uri) = reporting {
        getApplication<Application>().retrieveApp.imports.addAudio(route.docId, uri)
    }

    /** Writes the transcript to a file the student just created, as SRT or WebVTT. */
    fun export(uri: Uri, srt: Boolean) = reporting("Captions saved") {
        val words = _recording.value.transcript.words
        withContext(Dispatchers.IO) {
            val text = if (srt) CaptionExport.srt(words) else CaptionExport.webVtt(words)
            val out = getApplication<Application>().contentResolver.openOutputStream(uri, "wt") ?: throw IOException("Can't write that file")
            out.use { it.write(text.toByteArray()) }
        }
    }

    fun messageShown() {
        _message.value = null
    }

    private fun reporting(success: String? = null, block: suspend () -> Unit) {
        viewModelScope.launch {
            _message.value = try {
                block()
                success
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.message ?: "Something went wrong"
            }
        }
    }

    override fun onCleared() {
        _player.value?.release()
        getApplication<Application>().retrieveApp.playback.clear(route.docId)
    }
}
