package com.tigerplayer.data.repository

import com.tigerplayer.data.local.SettingsDataStore
import com.tigerplayer.data.local.dao.TigerDao
import com.tigerplayer.data.remote.api.LastFmApi
import com.tigerplayer.data.remote.api.SpotifyApiService
import com.tigerplayer.data.remote.api.WikipediaApi
import com.tigerplayer.data.source.LocalTagDataSource
import com.tigerplayer.engine.MetadataEngine
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class MediaDataRepositoryCancellationTest {

    private fun newRepository(tigerDao: TigerDao): MediaDataRepository = MediaDataRepository(
        tigerDao = tigerDao,
        spotifyApiService = mockk<SpotifyApiService>(relaxed = true),
        authManager = mockk<SpotifyAuthManager>(relaxed = true),
        lastFmApi = mockk<LastFmApi>(relaxed = true),
        audioRepository = mockk<AudioRepository>(relaxed = true),
        deezerRepository = mockk<DeezerRepository>(relaxed = true),
        wikipediaApi = mockk<WikipediaApi>(relaxed = true)
    )

    private fun newMetadataEngine(
        mediaDataRepository: MediaDataRepository,
        testDispatcher: kotlinx.coroutines.CoroutineDispatcher
    ): MetadataEngine {
        val settingsDataStore = mockk<SettingsDataStore>(relaxed = true)
        every { settingsDataStore.settingsFlow } returns emptyFlow()
        return MetadataEngine(
            mediaDataRepository = mediaDataRepository,
            lyricsRepository = mockk<LyricsRepository>(relaxed = true),
            tigerDao = mockk<TigerDao>(relaxed = true),
            audioRepository = mockk<AudioRepository>(relaxed = true),
            localTagDataSource = mockk<LocalTagDataSource>(relaxed = true),
            settingsDataStore = settingsDataStore,
            deezerRepository = mockk<DeezerRepository>(relaxed = true),
            ioDispatcher = testDispatcher
        )
    }

    private suspend fun assertRethrowsCancellation(label: String, block: suspend () -> Unit) {
        try {
            block()
            fail("$label swallowed CancellationException")
        } catch (_: CancellationException) {
            // Expected
        }
    }

    @Test
    fun `all playlist mutators rethrow CancellationException`() = runTest {
        val cancel = CancellationException("cancelled")
        val dao = mockk<TigerDao>()
        coEvery { dao.deletePlaylist(any()) } throws cancel
        coEvery { dao.renamePlaylist(any(), any()) } throws cancel
        coEvery { dao.updatePlaylistTrackPosition(any(), any(), any()) } throws cancel
        coEvery { dao.updatePlaylistArtwork(any(), any()) } throws cancel
        coEvery { dao.removeTrackFromPlaylist(any(), any()) } throws cancel
        coEvery { dao.insertPlaylistTrackCrossRefs(any()) } throws cancel

        val repo = newRepository(dao)

        assertRethrowsCancellation("deletePlaylist") { repo.deletePlaylist(1L) }
        assertRethrowsCancellation("renamePlaylist") { repo.renamePlaylist(1L, "New") }
        assertRethrowsCancellation("updatePlaylistOrder") { repo.updatePlaylistOrder(1L, listOf("t1")) }
        assertRethrowsCancellation("updatePlaylistArtwork") { repo.updatePlaylistArtwork(1L, "uri") }
        assertRethrowsCancellation("removeTrackFromPlaylist") { repo.removeTrackFromPlaylist(1L, "t1") }
        assertRethrowsCancellation("addMultipleTracksToPlaylist") {
            repo.addMultipleTracksToPlaylist(1L, listOf("t1"))
        }
    }

    @Test
    fun `playlist mutators still return false on non-cancellation exception`() = runTest {
        val dao = mockk<TigerDao>()
        coEvery { dao.deletePlaylist(any()) } throws IllegalStateException("db error")

        val repo = newRepository(dao)

        assertFalse(repo.deletePlaylist(1L))
    }

    @Test
    fun `MetadataEngine fetchSpotifyHighResArt rethrows CancellationException`() = runTest {
        val mediaRepo = mockk<MediaDataRepository>()
        every { mediaRepo.getHighResAlbumArt(any(), any(), any()) } returns flow {
            throw CancellationException("cancelled")
        }
        val engine = newMetadataEngine(mediaRepo, StandardTestDispatcher(testScheduler))

        assertRethrowsCancellation("fetchSpotifyHighResArt") {
            engine.fetchSpotifyHighResArt("Title", "Artist", "Album")
        }
    }

    @Test
    fun `MetadataEngine getArtistDetails returns SSOT emission and rethrows cancellation`() = runTest {
        val expected = ArtistDetails(
            name = "Artist",
            imageUrl = "https://example.com/a.jpg",
            bio = "Bio",
            genres = listOf("electronic", "synth pop")
        )
        val mediaRepo = mockk<MediaDataRepository>()
        every { mediaRepo.getArtistDetails("Artist") } returns flowOf(expected)
        every { mediaRepo.getArtistDetails("CancelMe") } returns flow {
            throw CancellationException("cancelled")
        }
        val engine = newMetadataEngine(mediaRepo, StandardTestDispatcher(testScheduler))

        assertEquals(expected, engine.getArtistDetails("Artist"))
        assertRethrowsCancellation("getArtistDetails") {
            engine.getArtistDetails("CancelMe")
        }
    }
}
