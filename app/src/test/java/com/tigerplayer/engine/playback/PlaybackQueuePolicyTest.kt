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
}
