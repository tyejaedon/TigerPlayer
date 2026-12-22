package com.tigerplayer.engine.playback

import android.net.Uri
import com.tigerplayer.data.model.AudioTrack
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackQueuePolicyTest {

    private val dummyUri: Uri = mockk(relaxed = true)

    private fun track(id: String, title: String, trackNumber: Int) = AudioTrack(
        id = id,
        title = title,
        artist = "Artist",
        album = "Album",
        uri = dummyUri,
        artworkUri = dummyUri,
        durationMs = 180_000L,
        mimeType = "audio/mpeg",
        trackNumber = trackNumber
    )

    @Test
    fun shouldRestartCurrentTrack_restartsWhenPastThreshold() {
        assertTrue(PlaybackQueuePolicy.shouldRestartCurrentTrack(positionMs = 3_001L, hasPrevious = true))
        assertTrue(PlaybackQueuePolicy.shouldRestartCurrentTrack(positionMs = 45_000L, hasPrevious = true))
    }

    @Test
    fun shouldRestartCurrentTrack_goesPreviousAtOrBelowThresholdWhenPreviousExists() {
        assertFalse(PlaybackQueuePolicy.shouldRestartCurrentTrack(positionMs = 0L, hasPrevious = true))
        assertFalse(PlaybackQueuePolicy.shouldRestartCurrentTrack(positionMs = 3_000L, hasPrevious = true))
    }

    @Test
    fun shouldRestartCurrentTrack_restartsWhenNoPreviousExists() {
        assertTrue(PlaybackQueuePolicy.shouldRestartCurrentTrack(positionMs = 0L, hasPrevious = false))
        assertTrue(PlaybackQueuePolicy.shouldRestartCurrentTrack(positionMs = 1_500L, hasPrevious = false))
    }

    @Test
    fun findUserQueueInsertIndex_emptyQueueReturnsZero() {
        assertEquals(0, PlaybackQueuePolicy.findUserQueueInsertIndex(emptyList(), currentIndex = -1))
    }

    @Test
    fun findUserQueueInsertIndex_appendsToEndWhenNoAutoQueuedTail() {
        val flags = listOf(false, false, false)
        assertEquals(3, PlaybackQueuePolicy.findUserQueueInsertIndex(flags, currentIndex = 0))
    }

    @Test
    fun findUserQueueInsertIndex_insertsBeforeFirstAutoQueuedItemAfterCurrent() {
        val flags = listOf(false, false, true, true)
        assertEquals(2, PlaybackQueuePolicy.findUserQueueInsertIndex(flags, currentIndex = 0))
        assertEquals(2, PlaybackQueuePolicy.findUserQueueInsertIndex(flags, currentIndex = 1))
    }

    @Test
    fun findUserQueueInsertIndex_ignoresAutoQueuedItemsAtOrBeforeCurrent() {
        val flags = listOf(true, true, false, true)
        assertEquals(3, PlaybackQueuePolicy.findUserQueueInsertIndex(flags, currentIndex = 1))
    }

    @Test
    fun findUserQueueInsertIndex_handlesNegativeCurrentIndex() {
        val flags = listOf(false, true, true)
        assertEquals(1, PlaybackQueuePolicy.findUserQueueInsertIndex(flags, currentIndex = -1))
    }

    @Test
    fun sortAlbumTracks_ordersByTrackNumberThenTitleThenIdMissingLast() {
        val unsorted = listOf(
            track("id-missing-b", "Zeta", 0),
            track("id-3", "Beta", 3),
            track("id-1", "Intro", 1),
            track("id-missing-a", "Alpha", 0),
            track("id-2-b", "Echo", 2),
            track("id-2-a", "echo", 2)
        )

        val sorted = PlaybackQueuePolicy.sortAlbumTracks(unsorted)

        assertEquals(
            listOf("id-1", "id-2-a", "id-2-b", "id-3", "id-missing-a", "id-missing-b"),
            sorted.map { it.id }
        )
    }

    @Test
    fun resolveAlbumQueueSlice_whenOnQueuesFromSelectedIndexToEnd() {
        val album = listOf(track("t0", "A", 1), track("t1", "B", 2), track("t2", "C", 3), track("t3", "D", 4))
        val slice = PlaybackQueuePolicy.resolveAlbumQueueSlice(album, selectedIndex = 2, queueFromSelectedOnly = true)
        assertEquals(listOf("t2", "t3"), slice.map { it.id })
    }

    @Test
    fun resolveAlbumQueueSlice_whenOffReturnsOnlySelectedTrack() {
        val album = listOf(track("t0", "A", 1), track("t1", "B", 2), track("t2", "C", 3))
        val slice = PlaybackQueuePolicy.resolveAlbumQueueSlice(album, selectedIndex = 1, queueFromSelectedOnly = false)
        assertEquals(listOf("t1"), slice.map { it.id })
    }

    @Test
    fun resolveAlbumQueueSlice_handlesEmptyAndOutOfBoundsIndices() {
        assertEquals(
            emptyList<AudioTrack>(),
            PlaybackQueuePolicy.resolveAlbumQueueSlice(emptyList(), selectedIndex = 0, queueFromSelectedOnly = true)
        )
        val album = listOf(track("t0", "A", 1), track("t1", "B", 2))
        assertEquals(
            listOf("t0", "t1"),
            PlaybackQueuePolicy.resolveAlbumQueueSlice(album, selectedIndex = -3, queueFromSelectedOnly = true).map { it.id }
        )
        assertEquals(
            listOf("t1"),
            PlaybackQueuePolicy.resolveAlbumQueueSlice(album, selectedIndex = 99, queueFromSelectedOnly = true).map { it.id }
        )
    }

    @Test
    fun toggleOrderedSelection_preservesOrderAndRenumbersOnRemoval() {
        var selection = emptyList<String>()
        selection = PlaybackQueuePolicy.toggleOrderedSelection(selection, "album_a")
        selection = PlaybackQueuePolicy.toggleOrderedSelection(selection, "album_b")
        selection = PlaybackQueuePolicy.toggleOrderedSelection(selection, "album_c")
        assertEquals(listOf("album_a", "album_b", "album_c"), selection)

        selection = PlaybackQueuePolicy.toggleOrderedSelection(selection, "album_b")
        assertEquals(listOf("album_a", "album_c"), selection)
    }

    @Test
    fun resolveOrderedAlbumTracks_preservesAlbumOrderSortsTracksDedupsAndSkipsSpotify() {
        val byAlbum = mapOf(
            "first" to listOf(
                track("a2", "A2", 2),
                track("spotify:track:999", "Spotify Track", 1),
                track("a1", "A1", 1)
            ),
            "second" to listOf(
                track("b2", "B2", 2),
                track("a1", "A1 dup", 1),
                track("b1", "B1", 1)
            )
        )

        val ordered = PlaybackQueuePolicy.resolveOrderedAlbumTracks(
            selectedKeys = listOf("second", "first"),
            tracksByAlbumKey = byAlbum
        )

        assertEquals(listOf("a1", "b1", "b2", "a2"), ordered.map { it.id })
        assertEquals("A1 dup", ordered.first().title)
    }

    @Test
    fun partitionUpcomingQueue_splitsAtFirstAutoQueuedItem() {
        val u1 = track("u1", "U1", 1).copy(isAutoQueued = false)
        val u2 = track("u2", "U2", 2).copy(isAutoQueued = false)
        val a1 = track("a1", "A1", 3).copy(isAutoQueued = true)
        val a2 = track("a2", "A2", 4).copy(isAutoQueued = true)

        val split = PlaybackQueuePolicy.partitionUpcomingQueue(listOf(u1, u2, a1, a2))
        assertEquals(2, split.autoplayStartOffset)
        assertEquals(listOf("u1", "u2"), split.userUpcoming.map { it.id })
        assertEquals(listOf("a1", "a2"), split.autoQueuedUpcoming.map { it.id })

        val noAuto = PlaybackQueuePolicy.partitionUpcomingQueue(listOf(u1, u2))
        assertEquals(-1, noAuto.autoplayStartOffset)
        assertEquals(emptyList<AudioTrack>(), noAuto.autoQueuedUpcoming)

        val allAuto = PlaybackQueuePolicy.partitionUpcomingQueue(listOf(a1, a2))
        assertEquals(0, allAuto.autoplayStartOffset)
        assertEquals(emptyList<AudioTrack>(), allAuto.userUpcoming)
    }
}
