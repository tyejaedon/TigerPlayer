package com.tigerplayer.engine

import java.util.concurrent.ConcurrentHashMap

/**
 * Coordinates overlapping optimistic like-toggle operations per track ID:
 * - Tracks a monotonic generation counter so stale completions/errors never overwrite newer toggles.
 * - Remembers the last confirmed persisted value while toggles are in flight so double-failure
 *   rolls back to the real persisted state instead of an earlier optimistic guess.
 * - Tracks in-flight count so service observers do not flicker mid-flight and map entries are
 *   pruned once all in-flight operations for a track settle.
 */
class LikeToggleFence {
    private class Entry(
        var generation: Long = 0L,
        var inFlightCount: Int = 0,
        var lastConfirmedLiked: Boolean
    )

    data class Ticket(val generation: Long)

    data class Completion(
        val isLatest: Boolean,
        val hasInFlight: Boolean,
        val rollbackLiked: Boolean
    )

    private val entries = ConcurrentHashMap<String, Entry>()

    fun begin(trackId: String, currentPersistedGuess: Boolean): Ticket = synchronized(entries) {
        val entry = entries.getOrPut(trackId) { Entry(lastConfirmedLiked = currentPersistedGuess) }
        entry.generation += 1L
        entry.inFlightCount += 1
        Ticket(generation = entry.generation)
    }

    fun isInFlight(trackId: String): Boolean = synchronized(entries) {
        (entries[trackId]?.inFlightCount ?: 0) > 0
    }

    fun completeSuccess(trackId: String, generation: Long, persistedLiked: Boolean): Completion =
        synchronized(entries) {
            val entry = entries[trackId]
                ?: return Completion(isLatest = false, hasInFlight = false, rollbackLiked = persistedLiked)
            entry.lastConfirmedLiked = persistedLiked
            val isLatest = entry.generation == generation
            entry.inFlightCount = (entry.inFlightCount - 1).coerceAtLeast(0)
            val hasInFlight = entry.inFlightCount > 0
            if (!hasInFlight) {
                entries.remove(trackId)
            }
            Completion(isLatest = isLatest, hasInFlight = hasInFlight, rollbackLiked = persistedLiked)
        }

    fun completeFailure(trackId: String, generation: Long): Completion =
        synchronized(entries) {
            val entry = entries[trackId]
                ?: return Completion(isLatest = false, hasInFlight = false, rollbackLiked = false)
            val isLatest = entry.generation == generation
            val rollback = entry.lastConfirmedLiked
            entry.inFlightCount = (entry.inFlightCount - 1).coerceAtLeast(0)
            val hasInFlight = entry.inFlightCount > 0
            if (!hasInFlight) {
                entries.remove(trackId)
            }
            Completion(isLatest = isLatest, hasInFlight = hasInFlight, rollbackLiked = rollback)
        }

    fun cancel(trackId: String, generation: Long) {
        synchronized(entries) {
            val entry = entries[trackId] ?: return
            entry.inFlightCount = (entry.inFlightCount - 1).coerceAtLeast(0)
            if (entry.inFlightCount == 0) {
                entries.remove(trackId)
            }
        }
    }
}
