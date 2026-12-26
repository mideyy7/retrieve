package com.mideyy7.retrieve.ingest

import io.github.mideyy7.recite.Word

/** Writes a transcript as a caption file that other players can open. */
object CaptionExport {
    private const val MAX_CHARS = 84 // two lines of 42, the usual limit for captions
    private const val MAX_MS = 6_000L
    private const val PAUSE_MS = 1_000L

    fun webVtt(words: List<Word>): String = buildString {
        append("WEBVTT\n")
        for (cue in cues(words)) {
            append('\n').append(time(cue.startMs, '.')).append(" --> ").append(time(cue.endMs, '.')).append('\n')
            append(cue.text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")).append('\n')
        }
    }

    fun srt(words: List<Word>): String = buildString {
        cues(words).forEachIndexed { i, cue ->
            if (i > 0) append('\n')
            append(i + 1).append('\n')
            append(time(cue.startMs, ',')).append(" --> ").append(time(cue.endMs, ',')).append('\n')
            append(cue.text).append('\n')
        }
    }

    /** Groups words into cues short enough to read, breaking at sentences and pauses. */
    fun cues(words: List<Word>): List<Cue> {
        val out = ArrayList<Cue>()
        var group = ArrayList<Word>()
        fun close() {
            if (group.isEmpty()) return
            // A cue must last some time, or players reject or never show it.
            out += Cue(group.first().startMs, maxOf(group.last().endMs, group.first().startMs + 1), group.joinToString(" ") { it.text })
            group = ArrayList()
        }
        for (word in words) {
            val last = group.lastOrNull()
            if (last != null) {
                val length = group.sumOf { it.text.length + 1 } + word.text.length
                val sentenceEnded = last.text.last() in ".?!" && group.size > 3
                if (length > MAX_CHARS || word.endMs - group.first().startMs > MAX_MS || word.startMs - last.endMs > PAUSE_MS || sentenceEnded) close()
            }
            group += word
        }
        close()
        return out
    }

    private fun time(ms: Long, separator: Char) =
        "%02d:%02d:%02d%c%03d".format(java.util.Locale.ROOT, ms / 3_600_000, ms / 60_000 % 60, ms / 1_000 % 60, separator, ms % 1_000)
}
