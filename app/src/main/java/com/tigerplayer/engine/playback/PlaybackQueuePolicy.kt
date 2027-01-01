package com.tigerplayer.engine.playback

import com.tigerplayer.data.model.AudioTrack
import com.tigerplayer.utils.ArtistUtils
import java.util.Locale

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

    /**
     * Resolves which album tracks to queue when the user clicks track [selectedIndex].
     *
     * When [queueFromSelectedOnly] is true, returns the slice from [selectedIndex] through the
     * end of the album (`i..n-1`). When false, returns only the selected track so callers can
     * replace the active queue node in place without disturbing surrounding queue items.
     */
    fun resolveAlbumQueueSlice(
        albumTracks: List<AudioTrack>,
        selectedIndex: Int,
        queueFromSelectedOnly: Boolean
    ): List<AudioTrack> {
        if (albumTracks.isEmpty()) return emptyList()
        val safeIndex = selectedIndex.coerceIn(0, albumTracks.lastIndex)
        return if (queueFromSelectedOnly) {
            albumTracks.subList(safeIndex, albumTracks.size)
        } else {
            listOf(albumTracks[safeIndex])
        }
    }

    /** Normalizes an album name into a stable case-insensitive selection key. */
    fun normalizeAlbumKey(albumName: String): String = albumName.trim().lowercase(Locale.ROOT)

    /**
     * Builds a collision-resistant album grouping key preferring [albumArtist] when tagged,
     * falling back to [ArtistUtils.getBaseArtist] of [artist] for legacy/untagged rows.
     */
    fun albumGroupingKey(
        albumName: String,
        albumArtist: String? = null,
        artist: String = ""
    ): String {
        val normAlbum = normalizeAlbumKey(albumName)
        val normArtist = (albumArtist?.takeIf { it.isNotBlank() }
            ?: ArtistUtils.getBaseArtist(artist))
            .trim()
            .lowercase(Locale.ROOT)
        return "${normAlbum.length}_${normAlbum}_$normArtist"
    }

    /**
     * Toggles [key] in an ordered selection list without disturbing the relative order of
     * remaining selected items.
     */
    fun toggleOrderedSelection(current: List<String>, key: String): List<String> {
        return if (key in current) {
            current.filterNot { it == key }
        } else {
            current + key
        }
    }

    /**
     * Flattens tracks from [selectedKeys] in exact user-selection order, sorting each album
     * deterministically via [sortAlbumTracks], excluding remote-only Spotify tracks, and
     * removing duplicate track IDs while keeping the first occurrence.
     */
    fun resolveOrderedAlbumTracks(
        selectedKeys: List<String>,
        tracksByAlbumKey: Map<String, List<AudioTrack>>
    ): List<AudioTrack> {
        if (selectedKeys.isEmpty()) return emptyList()
        val seenIds = HashSet<String>()
        val result = ArrayList<AudioTrack>()
        for (key in selectedKeys) {
            val albumTracks = tracksByAlbumKey[key].orEmpty()
            for (track in sortAlbumTracks(albumTracks)) {
                if (!track.id.startsWith("spotify:") && seenIds.add(track.id)) {
                    result.add(track)
                }
            }
        }
        return result
    }

    /** Partition of upcoming queue tracks into user-owned items and the trailing autoplay block. */
    data class QueuePartition(
        val userUpcoming: List<AudioTrack>,
        val autoQueuedUpcoming: List<AudioTrack>,
        val autoplayStartOffset: Int
    )

    /**
     * Splits [upcoming] tracks at the first auto-queued item.
     *
     * Returns [QueuePartition.autoplayStartOffset] = `-1` when no upcoming tracks are auto-queued.
     */
    fun partitionUpcomingQueue(upcoming: List<AudioTrack>): QueuePartition {
        val boundaryIndex = upcoming.indexOfFirst { it.isAutoQueued }
        return if (boundaryIndex < 0) {
            QueuePartition(
                userUpcoming = upcoming,
                autoQueuedUpcoming = emptyList(),
                autoplayStartOffset = -1
            )
        } else {
            QueuePartition(
                userUpcoming = upcoming.subList(0, boundaryIndex),
                autoQueuedUpcoming = upcoming.subList(boundaryIndex, upcoming.size),
                autoplayStartOffset = boundaryIndex
            )
        }
    }
}
