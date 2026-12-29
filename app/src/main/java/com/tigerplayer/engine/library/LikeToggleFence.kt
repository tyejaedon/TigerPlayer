package com.tigerplayer.engine

/**
 * Coordinates overlapping optimistic like-toggle operations per track ID:
 * - Tracks monotonic generation tickets in [Entry.activeGenerations] so duplicate/stale
 *   completions, failures, or cancellations are safe no-ops and never corrupt newer toggles.
 * - Remembers the last confirmed persisted value gated by generation order while toggles are
 *   in flight so double-failure or out-of-order completion rolls back to the real persisted state.
 * - Tracks active in-flight tickets so service observers do not flicker mid-flight and map
 *   entries are cleanly pruned once all active tickets for a track settle.
 */
class LikeToggleFence {
    private class Entry(
        var generation: Long = 0L,
        var lastConfirmedGeneration: Long = 0L,
        var lastConfirmedLiked: Boolean,
        val activeGenerations: MutableSet<Long> = mutableSetOf()
    )

    data class Ticket(val generation: Long)

    data class Completion(
        val isLatest: Boolean,
        val hasInFlight: Boolean,
        val rollbackLiked: Boolean
    )

    private val entries = HashMap<String, Entry>()
    private var globalGeneration = 0L

    fun begin(trackId: String, currentPersistedGuess: Boolean): Ticket = synchronized(entries) {
        val entry = entries.getOrPut(trackId) { Entry(lastConfirmedLiked = currentPersistedGuess) }
        globalGeneration += 1L
        val gen = globalGeneration
        entry.generation = gen
        entry.activeGenerations.add(gen)
        Ticket(generation = gen)
    }

    fun isInFlight(trackId: String): Boolean = synchronized(entries) {
        entries[trackId]?.activeGenerations?.isNotEmpty() == true
    }

    fun completeSuccess(trackId: String, generation: Long, persistedLiked: Boolean): Completion =
        synchronized(entries) {
            val entry = entries[trackId]
                ?: return Completion(isLatest = false, hasInFlight = false, rollbackLiked = persistedLiked)
            if (!entry.activeGenerations.remove(generation)) {
                return Completion(
                    isLatest = false,
                    hasInFlight = entry.activeGenerations.isNotEmpty(),
                    rollbackLiked = entry.lastConfirmedLiked
                )
            }
            if (generation >= entry.lastConfirmedGeneration) {
                entry.lastConfirmedGeneration = generation
                entry.lastConfirmedLiked = persistedLiked
            }
            val isLatest = entry.generation == generation
            val hasInFlight = entry.activeGenerations.isNotEmpty()
            val resolved = entry.lastConfirmedLiked
            if (!hasInFlight) {
                entries.remove(trackId)
            }
            Completion(isLatest = isLatest, hasInFlight = hasInFlight, rollbackLiked = resolved)
        }

    fun completeFailure(trackId: String, generation: Long): Completion =
        synchronized(entries) {
            val entry = entries[trackId]
                ?: return Completion(isLatest = false, hasInFlight = false, rollbackLiked = false)
            if (!entry.activeGenerations.remove(generation)) {
                return Completion(
                    isLatest = false,
                    hasInFlight = entry.activeGenerations.isNotEmpty(),
                    rollbackLiked = entry.lastConfirmedLiked
                )
            }
            val isLatest = entry.generation == generation
            val rollback = entry.lastConfirmedLiked
            val hasInFlight = entry.activeGenerations.isNotEmpty()
            if (!hasInFlight) {
                entries.remove(trackId)
            }
            Completion(isLatest = isLatest, hasInFlight = hasInFlight, rollbackLiked = rollback)
        }

    /** Returns `true` if no active tickets remain in flight for [trackId] after cancelling [generation]. */
    fun cancel(trackId: String, generation: Long): Boolean = synchronized(entries) {
        val entry = entries[trackId] ?: return true
        if (!entry.activeGenerations.remove(generation)) {
            return entry.activeGenerations.isEmpty()
        }
        val isEmpty = entry.activeGenerations.isEmpty()
        if (isEmpty) {
            entries.remove(trackId)
        }
        isEmpty
    }
}
