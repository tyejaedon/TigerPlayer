package com.tigerplayer.data.repository

import com.tigerplayer.data.local.dao.TigerDao
import com.tigerplayer.data.local.entity.ArtistCacheEntity
import com.tigerplayer.data.remote.api.LastFmApi
import com.tigerplayer.data.remote.api.SpotifyApiService
import com.tigerplayer.data.remote.api.WikipediaApi
import com.tigerplayer.data.remote.model.LastFmResponse
import com.tigerplayer.data.remote.model.WikipediaSummaryResponse
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import retrofit2.Response

class MediaDataRepositoryBioFallbackTest {

    private val tigerDao = mockk<TigerDao>(relaxed = true)
    private val spotifyApiService = mockk<SpotifyApiService>(relaxed = true)
    private val authManager = mockk<SpotifyAuthManager>()
    private val lastFmApi = mockk<LastFmApi>()
    private val audioRepository = mockk<AudioRepository>(relaxed = true)
    private val deezerRepository = mockk<DeezerRepository>()
    private val wikipediaApi = mockk<WikipediaApi>()

    private fun repository() = MediaDataRepository(
        tigerDao = tigerDao,
        spotifyApiService = spotifyApiService,
        authManager = authManager,
        lastFmApi = lastFmApi,
        audioRepository = audioRepository,
        deezerRepository = deezerRepository,
        wikipediaApi = wikipediaApi
    )

    private fun notFoundWiki(): Response<WikipediaSummaryResponse> =
        Response.error(404, "{}".toResponseBody("application/json".toMediaType()))

    @Test
    fun `never persists placeholder bio strings when Deezer returns image without Lastfm or Wikipedia bio`() = runTest {
        every { tigerDao.getArtistCache("daft punk") } returns flowOf(null)
        coEvery { tigerDao.getArtistPlayCount("Daft Punk") } returns 3
        coEvery { tigerDao.getArtistMinutesListened("Daft Punk") } returns 12
        every { tigerDao.getTotalListeningTimeMs() } returns flowOf(600_000L)
        coEvery { tigerDao.getLocalArtworkForArtist("Daft Punk") } returns null
        coEvery { authManager.getValidToken() } returns ""
        coEvery { lastFmApi.getArtistInfo(artistName = "Daft Punk", apiKey = any()) } returns Response.success(LastFmResponse(artist = null))
        coEvery { deezerRepository.findArtistInfo("Daft Punk") } returns DeezerArtist(
            id = 27L,
            name = "Daft Punk",
            imageUrl = "https://cdn.deezer.com/daft_xl.jpg"
        )
        coEvery { wikipediaApi.getSummary(title = any(), userAgent = any()) } returns notFoundWiki()

        val saved = slot<ArtistCacheEntity>()
        coEvery { tigerDao.insertArtistCache(capture(saved)) } returns 1L

        val emissions = repository().getArtistDetails("Daft Punk").toList()

        assertEquals("https://cdn.deezer.com/daft_xl.jpg", emissions.last().imageUrl)
        assertNull(emissions.last().bio)
        assertNull(saved.captured.bio)
    }

    @Test
    fun `does not insert negative cache row when all remote sources fail`() = runTest {
        every { tigerDao.getArtistCache("unknown artist") } returns flowOf(null)
        coEvery { tigerDao.getArtistPlayCount("Unknown Artist") } returns 0
        coEvery { tigerDao.getArtistMinutesListened("Unknown Artist") } returns 0
        every { tigerDao.getTotalListeningTimeMs() } returns flowOf(0L)
        coEvery { authManager.getValidToken() } returns ""
        coEvery { lastFmApi.getArtistInfo(artistName = "Unknown Artist", apiKey = any()) } returns Response.success(LastFmResponse(artist = null))
        coEvery { deezerRepository.findArtistInfo("Unknown Artist") } returns null
        coEvery { wikipediaApi.getSummary(title = any(), userAgent = any()) } returns notFoundWiki()

        val emissions = repository().getArtistDetails("Unknown Artist").toList()

        assertEquals(1, emissions.size)
        assertNull(emissions.first().imageUrl)
        assertNull(emissions.first().bio)
        coVerify(exactly = 0) { tigerDao.insertArtistCache(any()) }
    }

    @Test
    fun `retries legacy placeholder bio once, falls back to Wikipedia, and avoids Room re-emit loop`() = runTest {
        every { tigerDao.getArtistCache("daft punk") } returns flowOf(
            ArtistCacheEntity(
                artistName = "daft punk",
                imageUrl = "https://cdn.deezer.com/daft_xl.jpg",
                bio = MediaDataRepository.LEGACY_NO_RECORDS_BIO,
                genres = "electronic"
            )
        )
        coEvery { tigerDao.getArtistPlayCount("Daft Punk") } returns 9
        coEvery { tigerDao.getArtistMinutesListened("Daft Punk") } returns 30
        every { tigerDao.getTotalListeningTimeMs() } returns flowOf(3_600_000L)
        coEvery { tigerDao.getLocalArtworkForArtist("Daft Punk") } returns null
        coEvery { authManager.getValidToken() } returns ""
        coEvery { lastFmApi.getArtistInfo(artistName = "Daft Punk", apiKey = any()) } returns Response.success(LastFmResponse(artist = null))
        coEvery { deezerRepository.findArtistInfo("Daft Punk") } returns null
        coEvery { wikipediaApi.getSummary(title = "Daft_Punk_(musician)", userAgent = any()) } returns notFoundWiki()
        coEvery { wikipediaApi.getSummary(title = "Daft_Punk_(band)", userAgent = any()) } returns Response.success(
            WikipediaSummaryResponse(
                title = "Daft Punk",
                extract = "Daft Punk were a French electronic music duo formed in Paris in 1993.",
                type = "standard",
                description = "French electronic music duo"
            )
        )
        val saved = slot<ArtistCacheEntity>()
        coEvery { tigerDao.insertArtistCache(capture(saved)) } returns 1L

        val repo = repository()
        val emissions = repo.getArtistDetails("Daft Punk").toList()

        assertNull(emissions.first().bio)
        assertEquals(
            "Daft Punk were a French electronic music duo formed in Paris in 1993.",
            emissions.last().bio
        )
        assertEquals("https://cdn.deezer.com/daft_xl.jpg", saved.captured.imageUrl)
        assertEquals(listOf("electronic"), emissions.last().genres)
        assertEquals(
            "Daft Punk were a French electronic music duo formed in Paris in 1993.",
            saved.captured.bio
        )

        // Calling again immediately with a still-legacy row must hit the cooldown and NOT re-fetch.
        val secondEmissions = repo.getArtistDetails("Daft Punk").toList()
        assertEquals(1, secondEmissions.size)
        assertNull(secondEmissions.first().bio)
        coVerify(exactly = 1) { wikipediaApi.getSummary(title = "Daft_Punk_(band)", userAgent = any()) }
    }

    @Test
    fun `rejects Wikipedia disambiguation and non-music summaries`() = runTest {
        every { tigerDao.getArtistCache("envy") } returns flowOf(null)
        coEvery { tigerDao.getArtistPlayCount("Envy") } returns 2
        coEvery { tigerDao.getArtistMinutesListened("Envy") } returns 5
        every { tigerDao.getTotalListeningTimeMs() } returns flowOf(600_000L)
        coEvery { authManager.getValidToken() } returns ""
        coEvery { lastFmApi.getArtistInfo(artistName = "Envy", apiKey = any()) } returns Response.success(LastFmResponse(artist = null))
        coEvery { deezerRepository.findArtistInfo("Envy") } returns null
        coEvery { wikipediaApi.getSummary(title = "Envy_(musician)", userAgent = any()) } returns Response.success(
            WikipediaSummaryResponse(
                title = "Envy",
                extract = "Envy may refer to:",
                type = "disambiguation"
            )
        )
        coEvery { wikipediaApi.getSummary(title = "Envy_(band)", userAgent = any()) } returns notFoundWiki()
        coEvery { wikipediaApi.getSummary(title = "Envy_(singer)", userAgent = any()) } returns notFoundWiki()
        coEvery { wikipediaApi.getSummary(title = "Envy", userAgent = any()) } returns Response.success(
            WikipediaSummaryResponse(
                title = "Envy",
                extract = "Envy is an emotion which occurs when a person lacks another's superior quality.",
                type = "standard",
                description = "Emotion"
            )
        )

        val emissions = repository().getArtistDetails("Envy").toList()

        assertNull(emissions.last().bio)
        coVerify(exactly = 0) { tigerDao.insertArtistCache(any()) }
    }

    @Test
    fun `normalizes featured artist names when querying local stats`() = runTest {
        every { tigerDao.getArtistCache("drake") } returns flowOf(
            ArtistCacheEntity(
                artistName = "drake",
                imageUrl = "https://cdn.example.com/drake.jpg",
                bio = "Canadian rapper and singer.",
                genres = "hip-hop"
            )
        )
        coEvery { tigerDao.getArtistPlayCount("Drake") } returns 14
        coEvery { tigerDao.getArtistMinutesListened("Drake") } returns 42
        every { tigerDao.getTotalListeningTimeMs() } returns flowOf(6_000_000L)
        coEvery { tigerDao.getLocalArtworkForArtist("Drake") } returns null

        val details = repository().getArtistDetails("Drake feat. 21 Savage").toList().first()

        assertEquals("Drake", details.name)
        assertEquals(14, details.localPlayCount)
        assertEquals(42, details.minutesListened)
        assertEquals(42f, details.listeningSharePercent, 0.01f)
    }
}
