package com.tigerplayer.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LikeToggleFenceTest {

    @Test
    fun `double failure rolls back to last confirmed persisted value instead of optimistic guess`() {
        val fence = LikeToggleFence()

        val t1 = fence.begin("track-1", currentPersistedGuess = false)
        assertTrue(fence.isInFlight("track-1"))
        val t2 = fence.begin("track-1", currentPersistedGuess = true)

        val c1 = fence.completeFailure("track-1", t1.generation)
        assertFalse(c1.isLatest)
        assertTrue(c1.hasInFlight)
        assertTrue(fence.isInFlight("track-1"))

        val c2 = fence.completeFailure("track-1", t2.generation)
        assertTrue(c2.isLatest)
        assertFalse(c2.hasInFlight)
        assertFalse(c2.rollbackLiked)
        assertFalse(fence.isInFlight("track-1"))
    }

    @Test
    fun `first success updates rollback baseline when second toggle fails`() {
        val fence = LikeToggleFence()

        val t1 = fence.begin("track-1", currentPersistedGuess = false)
        val t2 = fence.begin("track-1", currentPersistedGuess = true)

        val c1 = fence.completeSuccess("track-1", t1.generation, persistedLiked = true)
        assertFalse(c1.isLatest)
        assertTrue(c1.hasInFlight)

        val c2 = fence.completeFailure("track-1", t2.generation)
        assertTrue(c2.isLatest)
        assertFalse(c2.hasInFlight)
        assertTrue(c2.rollbackLiked)
        assertFalse(fence.isInFlight("track-1"))
    }

    @Test
    fun `cancel decrements in-flight count and clears track state`() {
        val fence = LikeToggleFence()

        val t1 = fence.begin("track-1", currentPersistedGuess = false)
        assertTrue(fence.isInFlight("track-1"))
        fence.cancel("track-1", t1.generation)
        assertFalse(fence.isInFlight("track-1"))

        val t2 = fence.begin("track-1", currentPersistedGuess = true)
        val c2 = fence.completeSuccess("track-1", t2.generation, persistedLiked = false)
        assertTrue(c2.isLatest)
        assertEquals(false, c2.rollbackLiked)
        assertFalse(fence.isInFlight("track-1"))
    }

    @Test
    fun `out-of-order completeSuccess does not overwrite newer rollback baseline`() {
        val fence = LikeToggleFence()

        val t1 = fence.begin("track-1", currentPersistedGuess = false)
        val t2 = fence.begin("track-1", currentPersistedGuess = true)
        val t3 = fence.begin("track-1", currentPersistedGuess = false)

        val c2 = fence.completeSuccess("track-1", t2.generation, persistedLiked = false)
        assertFalse(c2.isLatest)
        assertTrue(c2.hasInFlight)

        val c1 = fence.completeSuccess("track-1", t1.generation, persistedLiked = true)
        assertFalse(c1.isLatest)
        assertTrue(c1.hasInFlight)

        val c3 = fence.completeFailure("track-1", t3.generation)
        assertTrue(c3.isLatest)
        assertFalse(c3.hasInFlight)
        assertFalse(c3.rollbackLiked)
    }

    @Test
    fun `duplicate or stale cancel ignores mismatched generation without clobbering active ticket`() {
        val fence = LikeToggleFence()

        val t1 = fence.begin("track-1", currentPersistedGuess = false)
        assertTrue(fence.cancel("track-1", t1.generation))
        assertFalse(fence.isInFlight("track-1"))

        val t2 = fence.begin("track-1", currentPersistedGuess = false)
        // Duplicate cancel of already-pruned t1.generation must not collide with or cancel t2.
        assertFalse(fence.cancel("track-1", t1.generation))
        assertTrue(fence.isInFlight("track-1"))

        val c2 = fence.completeSuccess("track-1", t2.generation, persistedLiked = true)
        assertTrue(c2.isLatest)
        assertFalse(c2.hasInFlight)
        assertTrue(c2.rollbackLiked)
    }
}
