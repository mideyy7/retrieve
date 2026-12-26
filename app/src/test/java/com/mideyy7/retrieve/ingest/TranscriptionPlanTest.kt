package com.mideyy7.retrieve.ingest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TranscriptionPlanTest {
    private val plan = TranscriptionPlan(150_000)

    private fun order(done: Set<Long> = emptySet(), position: (Int) -> Long): List<Long> {
        val finished = done.toHashSet()
        return generateSequence { plan.next(finished, position(finished.size))?.also { finished += it } }.toList()
    }

    @Test fun windowsCoverTheRecordingAndOverlap() {
        assertEquals(listOf(0L, 28_000L, 56_000L, 84_000L, 112_000L, 140_000L), plan.starts)
        plan.starts.zipWithNext { a, b -> assertEquals(2_000, plan.endOf(a) - b) }
        assertEquals(150_000, plan.endOf(plan.starts.last()))
    }

    @Test fun aRemainderInsideTheOverlapIsNotItsOwnWindow() {
        assertEquals(listOf(0L), TranscriptionPlan(29_500).starts)
        assertEquals(29_500, TranscriptionPlan(29_500).endOf(0))
        assertEquals(listOf(0L), TranscriptionPlan(500).starts)
    }

    @Test fun startsWherePlaybackIsAndComesBackForWhatWasSkipped() {
        assertEquals(listOf(84_000L, 112_000L, 140_000L, 0L, 28_000L, 56_000L), order { 90_000 })
    }

    @Test fun aSeekChangesTheOrderFromTheNextWindow() {
        assertEquals(listOf(0L, 28_000L, 112_000L, 140_000L, 56_000L, 84_000L), order { done -> if (done < 2) 0 else 120_000 })
    }

    @Test fun resumesWithoutRepeating() {
        assertEquals(listOf(56_000L, 112_000L, 140_000L), order(setOf(0, 28_000, 84_000)) { 0 })
        assertNull(plan.next(plan.starts.toSet(), 0))
    }

    @Test fun aPositionPastTheEndIsTheLastWindow() = assertEquals(140_000L, plan.next(emptySet(), 999_999))
}
