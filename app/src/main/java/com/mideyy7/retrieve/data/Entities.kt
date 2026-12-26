package com.mideyy7.retrieve.data

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

enum class DocType { SLIDES, PDF, AUDIO }

/**
 * Lifecycle of an import. Chunks are only committed together with the switch to READY (in one
 * transaction), so a document that isn't READY never has a partial set of chunks.
 */
enum class DocStatus { PENDING, INDEXING, READY, FAILED }

@Entity(
    tableName = "documents",
    indices = [Index(value = ["sha256"], unique = true), Index(value = ["module", "week"])],
)
data class Document(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** SHA-256 of the file bytes, hex. Same file imported twice = same document. */
    val sha256: String,
    val name: String,
    val module: String,
    /** 1 to 52, or 0 for material that covers the whole module (e.g. a textbook); see [Weeks]. */
    val week: Int,
    val type: DocType,
    val status: DocStatus = DocStatus.PENDING,
    /** content:// URI the file was imported from (SAF). */
    val sourceUri: String,
    val importedAt: Long,
    val error: String? = null,
    /**
     * The recording's audio (added in schema v4). Equal to [sourceUri] when the audio itself was
     * imported; set later when a student adds the audio to imported captions; null for captions alone.
     */
    val audioUri: String? = null,
) {
    /** Imported as a caption file, so its text is the lecturer's own captions, not a transcription. */
    val isCaptions get() = type == DocType.AUDIO && audioUri != sourceUri
}

@Entity(
    tableName = "chunks",
    foreignKeys = [
        ForeignKey(
            entity = Document::class,
            parentColumns = ["id"],
            childColumns = ["docId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["stableKey"], unique = true),
        Index(value = ["docId"]),
        Index(value = ["module", "week"]),
    ],
)
data class Chunk(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Identity that survives reinstalls and re-imports; see [StableKeys]. The only id that leaves the app. */
    val stableKey: String,
    val docId: Long,
    val module: String,
    val week: Int,
    /** 1-based page/slide number for PDFs, null for audio. */
    val page: Int?,
    /** Start of the chunk in the recording, null for PDFs. */
    val startMs: Long?,
    val text: String,
    /** True if the page's text came from OCR rather than the PDF's text layer (added in schema v2). */
    @ColumnInfo(defaultValue = "0") val ocr: Boolean = false,
    /** float32 little-endian embedding, filled in Phase 5. */
    @ColumnInfo(typeAffinity = ColumnInfo.BLOB) val embedding: ByteArray? = null,
    /** When each word of [text] is said, for recordings; see [WordTimes] (added in schema v4). */
    @ColumnInfo(typeAffinity = ColumnInfo.BLOB) val wordTimes: ByteArray? = null,
    /** True if [wordTimes] were worked out from caption times rather than measured from the audio. */
    @ColumnInfo(defaultValue = "0") val wordTimesEstimated: Boolean = false,
) {
    // ByteArray uses identity equality, so data-class equals would be wrong without these.
    override fun equals(other: Any?): Boolean =
        other is Chunk && id == other.id && stableKey == other.stableKey && docId == other.docId &&
            module == other.module && week == other.week && page == other.page &&
            startMs == other.startMs && text == other.text && ocr == other.ocr &&
            wordTimesEstimated == other.wordTimesEstimated && embedding.contentEquals(other.embedding) &&
            wordTimes.contentEquals(other.wordTimes)

    override fun hashCode(): Int = stableKey.hashCode()
}

/**
 * One stretch of a recording as the speech model heard it (added in schema v4). Neighbours overlap
 * and are joined into chunks. Kept so an interrupted transcription carries on where it stopped.
 */
@Entity(
    tableName = "transcript_windows",
    primaryKeys = ["docId", "startMs"],
    foreignKeys = [
        ForeignKey(entity = Document::class, parentColumns = ["id"], childColumns = ["docId"], onDelete = ForeignKey.CASCADE),
    ],
)
class TranscriptWindow(
    val docId: Long,
    val startMs: Long,
    val endMs: Long,
    val text: String,
    @ColumnInfo(typeAffinity = ColumnInfo.BLOB) val wordTimes: ByteArray,
)

/** A chunk with the name and type of its document, for displaying search results. */
data class ChunkWithDoc(
    @Embedded val chunk: Chunk,
    val docName: String,
    val docType: DocType,
    val docSha: String,
)

/** A chunk that still needs an embedding. */
data class ChunkText(val id: Long, val text: String)

/** One stored embedding, for loading the semantic index. */
data class ChunkEmbedding(val stableKey: String, val embedding: ByteArray) {
    override fun equals(other: Any?) = other is ChunkEmbedding && stableKey == other.stableKey && embedding.contentEquals(other.embedding)
    override fun hashCode() = stableKey.hashCode()
}

/** Row type for the library screen. */
data class DocumentSummary(
    val id: Long,
    val name: String,
    val module: String,
    val week: Int,
    val type: DocType,
    val status: DocStatus,
    val error: String?,
    val chunkCount: Int,
)

/**
 * Optional human title for a module code ("COMP26120" -> "Algorithms and Data Structures").
 * A module itself exists only through its documents; this table just names it (schema v3).
 */
@Entity(tableName = "modules")
data class ModuleInfo(
    @PrimaryKey val code: String,
    val title: String,
)

/** One module as listed in the library: a GROUP BY over its documents. */
data class ModuleSummary(
    val module: String,
    val title: String?,
    val docCount: Int,
    val chunkCount: Int,
    val readyCount: Int,
    val failedCount: Int,
    /** PENDING or INDEXING. */
    val busyCount: Int,
    val lastImportedAt: Long,
)

/** How many documents of one module and week are in one status; grouped further in Kotlin. */
data class WeekStatusCount(val module: String, val week: Int, val status: DocStatus, val count: Int)

object StableKeys {
    private fun prefix(sha256: String) = sha256.take(12)

    fun page(sha256: String, page: Int, index: Int) = "${prefix(sha256)}:p$page:$index"

    fun audio(sha256: String, startMs: Long) = "${prefix(sha256)}:t$startMs"
}
