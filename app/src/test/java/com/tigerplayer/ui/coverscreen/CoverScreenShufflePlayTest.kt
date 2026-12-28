package com.tigerplayer.ui.coverscreen

import android.net.Uri
import com.tigerplayer.data.model.AudioTrack
import com.tigerplayer.ui.coverscreen.library.defaultAlbumPlayAll
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CoverScreenShufflePlayTest {

    @Test
    fun `shufflePlayCollection calls onPlayAll exactly once with deterministic permutation`() {
        val tracks = (1..6).map { sampleTrack("track-$it") }
        val calls = mutableListOf<List<AudioTrack>>()
        val expected = tracks.shuffled(Random(42))

        shufflePlayCollection(
            tracks = tracks,
            onPlayAll = { calls.add(it) },
            random = Random(42)
        )

        assertEquals(1, calls.size)
        assertEquals(expected, calls.single())
        assertEquals(tracks.map { it.id }.toSet(), calls.single().map { it.id }.toSet())
    }

    @Test
    fun `shufflePlayCollection is a no-op for empty collections`() {
        var callCount = 0

        shufflePlayCollection(
            tracks = emptyList(),
            onPlayAll = { callCount++ },
            random = Random(1)
        )

        assertEquals(0, callCount)
    }

    @Test
    fun `defaultAlbumPlayAll uses atomic onPlayTrackAtIndex when provided`() {
        val tracks = listOf(sampleTrack("a"), sampleTrack("b"), sampleTrack("c"))
        val atomicCalls = mutableListOf<Pair<List<AudioTrack>, Int>>()
        val singleTrackCalls = mutableListOf<AudioTrack>()

        defaultAlbumPlayAll(
            tracks = tracks,
            onPlayTrackAtIndex = { list, index -> atomicCalls.add(list to index) },
            onPlayTrack = { singleTrackCalls.add(it) }
        )

        assertEquals(listOf(tracks to 0), atomicCalls)
        assertTrue(singleTrackCalls.isEmpty())
    }

    @Test
    fun `defaultAlbumPlayAll falls back to single first track without queue fanout`() {
        val tracks = listOf(sampleTrack("a"), sampleTrack("b"), sampleTrack("c"))
        val singleTrackCalls = mutableListOf<AudioTrack>()

        defaultAlbumPlayAll(
            tracks = tracks,
            onPlayTrackAtIndex = null,
            onPlayTrack = { singleTrackCalls.add(it) }
        )

        assertEquals(listOf(tracks.first()), singleTrackCalls)
    }

    @Test
    fun `defaultAlbumPlayAll is a no-op for empty list`() {
        var atomicCalled = false
        var singleCalled = false

        defaultAlbumPlayAll(
            tracks = emptyList(),
            onPlayTrackAtIndex = { _, _ -> atomicCalled = true },
            onPlayTrack = { singleCalled = true }
        )

        assertEquals(false, atomicCalled)
        assertEquals(false, singleCalled)
    }

    private fun sampleTrack(id: String) = AudioTrack(
        id = id,
        title = "Title $id",
        artist = "Artist",
        album = "Album",
        uri = Uri.parse("content://audio/$id"),
        artworkUri = Uri.EMPTY,
        durationMs = 180_000L,
        mimeType = "audio/mpeg"
    )
}
