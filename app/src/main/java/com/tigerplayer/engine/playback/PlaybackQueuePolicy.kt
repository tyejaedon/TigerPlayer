package com.tigerplayer.engine.playback

import com.tigerplayer.data.model.AudioTrack

/**
 * Pure policy helpers for playback navigation and queue manipulation.
 */
object PlaybackQueuePolicy {

    /** Playback position threshold above which Previous restarts the current track. */
    const val PREVIOUS_RESTART_THRESHOLD_MS = 3_000L

    /**
     * Returns true when pressing Previous should seek to the start of the current track
     * rather than navigating to the previous queue item.
     */
    fun shouldRestartCurrentTrack(
        positionMs: Long,
        hasPrevious: Boolean,
        thresholdMs: Long = PREVIOUS_RESTART_THRESHOLD_MS
    ): Boolean = positionMs > thresholdMs || !hasPrevious

    /**
     * Returns the insertion index for appending user-queued tracks after the current item
     * and before the first auto-queued recommendation strictly after [currentIndex].
     */
    fun findUserQueueInsertIndex(
        isAutoQueuedFlags: List<Boolean>,
        currentIndex: Int
    ): Int {
        if (isAutoQueuedFlags.isEmpty()) return 0
        val searchStart = (currentIndex + 1).coerceAtLeast(0)
        for (index in searchStart until isAutoQueuedFlags.size) {
            if (isAutoQueuedFlags[index]) {
                return index
            }
        }
        return isAutoQueuedFlags.size
    }

    /**
     * Sorts album tracks deterministically by track number (placing missing/zero numbers last),
     * then case-insensitive title, then track id.
     */
    fun sortAlbumTracks(tracks: List<AudioTrack>): List<AudioTrack> {
        return tracks.sortedWith(
            compareBy<AudioTrack>(
                { if (it.trackNumber > 0) it.trackNumber else Int.MAX_VALUE },
                { it.title.lowercase() },
                { it.id }
            )
        )
    }
}
