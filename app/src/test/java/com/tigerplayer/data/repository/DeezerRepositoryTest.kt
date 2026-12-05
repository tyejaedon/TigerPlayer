package com.tigerplayer.data.repository

import com.tigerplayer.data.remote.api.DeezerApiService
import com.tigerplayer.data.remote.model.DeezerAlbumDto
import com.tigerplayer.data.remote.model.DeezerArtistDto
import com.tigerplayer.data.remote.model.DeezerErrorDto
import com.tigerplayer.data.remote.model.DeezerSearchResponse
import com.tigerplayer.data.remote.model.DeezerTrackDto
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Response

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DeezerRepositoryTest {

    private val apiService = mockk<DeezerApiService>()

    private fun sampleTrackDto(
        id: Long = 101L,
        title: String = "Instant Crush",
        artist: String = "Daft Punk",
        album: String = "Random Access Memories",
        coverXl: String = "https://cdn.deezer.com/cover_xl.jpg",
        preview: String = "https://cdn.deezer.com/preview.mp3"
    ) = DeezerTrackDto(
        id = id,
        title = title,
        duration = 337,
        preview = preview,
        gain = -9.5f,
        artist = DeezerArtistDto(id = 27L, name = artist, pictureXl = "https://cdn.deezer.com/artist_xl.jpg"),
        album = DeezerAlbumDto(id = 6575789L, title = album, coverXl = coverXl)
    )

    @Test
    fun `getChartTracks maps DTOs to AudioTrack and caches subsequent calls`() = runTest {
        coEvery { apiService.getChartTracks(25) } returns Response.success(
            DeezerSearchResponse(data = listOf(sampleTrackDto()), total = 1)
        )
        val repo = DeezerRepository(apiService)

        val first = repo.getChartTracks(25).first()
        val second = repo.getChartTracks(25).first()

        assertTrue(first.isSuccess)
        val track = first.getOrThrow().single()
        assertEquals("deezer:101", track.id)
        assertEquals("Instant Crush", track.title)
        assertEquals("Daft Punk", track.artist)
        assertEquals("https://cdn.deezer.com/preview.mp3", track.uri.toString())
        assertEquals("https://cdn.deezer.com/cover_xl.jpg", track.artworkUri.toString())
        assertEquals(337_000L, track.durationMs)
        assertEquals(second.getOrThrow(), first.getOrThrow())
        coVerify(exactly = 1) { apiService.getChartTracks(25) }
    }

    @Test
    fun `findHighResAlbumArt matches normalized title and artist`() = runTest {
        coEvery { apiService.searchTracks(any(), 5, 0) } returns Response.success(
            DeezerSearchResponse(data = listOf(sampleTrackDto()), total = 1)
        )
        val repo = DeezerRepository(apiService)

        val url = repo.findHighResAlbumArt("Instant Crush", "Daft Punk", "Random Access Memories")
        assertEquals("https://cdn.deezer.com/cover_xl.jpg", url)
    }

    @Test
    fun `findArtistInfo returns 1000x1000 picture_xl for matching artist`() = runTest {
        coEvery { apiService.searchArtists("Daft Punk", 5, 0) } returns Response.success(
            DeezerSearchResponse(
                data = listOf(
                    DeezerArtistDto(
                        id = 27L,
                        name = "Daft Punk",
                        pictureXl = "https://cdn.deezer.com/artist_xl.jpg"
                    )
                ),
                total = 1
            )
        )
        val repo = DeezerRepository(apiService)

        val artist = repo.findArtistInfo("Daft Punk")
        assertEquals(27L, artist?.id)
        assertEquals("https://cdn.deezer.com/artist_xl.jpg", artist?.imageUrl)
    }

    @Test
    fun `findArtistInfo returns null on Deezer quota error payload`() = runTest {
        coEvery { apiService.searchArtists("Daft Punk", 5, 0) } returns Response.success(
            DeezerSearchResponse(
                error = DeezerErrorDto(type = "Exception", message = "Quota limit exceeded", code = 4)
            )
        )
        val repo = DeezerRepository(apiService)

        assertNull(repo.findArtistInfo("Daft Punk"))
    }

    @Test
    fun `searchTracks handles blank query, HTTP 200 error payload, and CancellationException`() = runTest {
        val repo = DeezerRepository(apiService)

        val blankResult = repo.searchTracks("   ").first()
        assertTrue(blankResult.isSuccess)
        assertTrue(blankResult.getOrThrow().isEmpty())

        coEvery { apiService.searchTracks("quota", 25, 0) } returns Response.success(
            DeezerSearchResponse(
                error = DeezerErrorDto(type = "Exception", message = "Quota limit exceeded", code = 4)
            )
        )
        val errorResult = repo.searchTracks("quota").first()
        assertTrue(errorResult.isFailure)

        coEvery { apiService.searchTracks("cancel", 25, 0) } throws CancellationException("cancelled")
        var caught = false
        try {
            repo.searchTracks("cancel").first()
        } catch (_: CancellationException) {
            caught = true
        }
        assertTrue(caught)
    }

    @Test
    fun `getArtistTopTracks and findArtistTopTracksByName fetch and cache top tracks`() = runTest {
        val artist = DeezerArtistDto(id = 27L, name = "Daft Punk", pictureXl = "https://cdn.deezer.com/artist_xl.jpg")
        val topTrack = sampleTrackDto(id = 10L, title = "One More Time")
        coEvery { apiService.searchArtists("Daft Punk", 5, 0) } returns Response.success(
            DeezerSearchResponse(data = listOf(artist), total = 1)
        )
        coEvery { apiService.getArtistTopTracks(27L, any()) } returns Response.success(
            DeezerSearchResponse(data = listOf(topTrack), total = 1)
        )
        val repo = DeezerRepository(apiService)

        val flowFirst = repo.getArtistTopTracks(27L).first()
        val flowSecond = repo.getArtistTopTracks(27L).first()
        assertEquals(flowFirst.getOrThrow(), flowSecond.getOrThrow())
        assertEquals("One More Time", flowFirst.getOrThrow().single().title)
        coVerify(exactly = 1) { apiService.getArtistTopTracks(27L, any()) }

        val byName = repo.findArtistTopTracksByName("Daft Punk", limit = 15)
        assertEquals(listOf(topTrack), byName)
    }

    @Test
    fun `getTrack returns track, caches subsequent calls, and returns null on HTTP 200 error`() = runTest {
        val dto = sampleTrackDto(id = 123L, title = "Around the World")
        coEvery { apiService.getTrack(123L) } returns Response.success(dto)
        coEvery { apiService.getTrack(999L) } returns Response.success(
            DeezerTrackDto(
                id = 0L,
                error = DeezerErrorDto(type = "DataException", message = "no data", code = 800)
            )
        )
        val repo = DeezerRepository(apiService)

        val first = repo.getTrack(123L)
        val second = repo.getTrack(123L)
        assertEquals(dto, first)
        assertEquals(dto, second)
        coVerify(exactly = 1) { apiService.getTrack(123L) }

        assertNull(repo.getTrack(999L))
    }

    @Test
    fun `getAlbumArt sanitizes quotes, falls back to unquoted search, and caches cover URL`() = runTest {
        coEvery {
            apiService.searchAlbums("album:\"Greatest  Hits\" artist:\"Daft  Punk\"", 5, 0)
        } returns Response.success(DeezerSearchResponse())
        coEvery {
            apiService.searchAlbums("Greatest  Hits Daft  Punk", 5, 0)
        } returns Response.success(
            DeezerSearchResponse(
                data = listOf(DeezerAlbumDto(id = 1L, title = "Greatest Hits", coverXl = "https://dzcdn.net/cover.jpg"))
            )
        )
        val repo = DeezerRepository(apiService)

        val first = repo.getAlbumArt("\"Greatest\" Hits", "Daft \"Punk\"")
        val second = repo.getAlbumArt("\"Greatest\" Hits", "Daft \"Punk\"")

        assertEquals("https://dzcdn.net/cover.jpg", first)
        assertEquals("https://dzcdn.net/cover.jpg", second)
        coVerify(exactly = 1) { apiService.searchAlbums("Greatest  Hits Daft  Punk", 5, 0) }
    }
}
