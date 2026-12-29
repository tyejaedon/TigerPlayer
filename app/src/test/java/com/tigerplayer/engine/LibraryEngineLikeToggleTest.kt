package com.tigerplayer.engine

import android.net.Uri
import com.tigerplayer.data.local.dao.TigerDao
import com.tigerplayer.data.model.AudioTrack
import com.tigerplayer.data.repository.AudioRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class LibraryEngineLikeToggleTest {

    @Test
    fun `concurrent toggleTrackLikeStatus calls serialize through AudioRepository mutex and flip persisted state`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val tigerDao = mockk<TigerDao>(relaxed = true)
        var persistedLiked: Boolean? = false
        val firstCallbackEntered = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        val toggleStep = AtomicInteger(0)

        coEvery { tigerDao.getTrackLikeStatus("t1") } answers { persistedLiked }
        coEvery { tigerDao.updateTrackLikeStatus("t1", any()) } answers {
            persistedLiked = secondArg<Boolean>()
            1
        }

        val audioRepository = AudioRepository(
            context = mockk(relaxed = true),
            localAudioDataSource = mockk(relaxed = true),
            playlistDao = mockk(relaxed = true),
            tigerDao = tigerDao,
            navidromeRepository = mockk(relaxed = true),
            statsEpoch = mockk(relaxed = true),
            musicFolderRepository = mockk(relaxed = true),
            safFolderScanner = mockk(relaxed = true),
            ioDispatcher = dispatcher
        )

        val engine = LibraryEngine(
            historyRepository = mockk(relaxed = true),
            audioRepository = audioRepository,
            mediaDataRepository = mockk(relaxed = true),
            musicFolderRepository = mockk(relaxed = true),
            m3uRepository = mockk(relaxed = true),
            storageRepository = mockk(relaxed = true),
            mediaBrowseTree = mockk(relaxed = true)
        )

        val staleSnapshot = AudioTrack(
            id = "t1",
            title = "Track",
            artist = "Artist",
            album = "Album",
            uri = mockk<Uri>(relaxed = true),
            artworkUri = mockk<Uri>(relaxed = true),
            durationMs = 180_000L,
            mimeType = "audio/mpeg",
            isLiked = false
        )

        val results = listOf(
            async {
                audioRepository.toggleTrackLikeAtomic("t1", staleSnapshot.isLiked) { newState ->
                    if (toggleStep.incrementAndGet() == 1) {
                        assertTrue(newState)
                        firstCallbackEntered.complete(Unit)
                        releaseFirst.await()
                    }
                }
            },
            async {
                firstCallbackEntered.await()
                engine.toggleTrackLikeStatus(staleSnapshot)
            }
        )

        firstCallbackEntered.await()
        releaseFirst.complete(Unit)
        val (firstResult, secondResult) = results.awaitAll()

        assertTrue(firstResult)
        assertFalse(secondResult)
        assertEquals(false, persistedLiked)
        coVerify(exactly = 1) { tigerDao.updateTrackLikeStatus("t1", true) }
        coVerify(exactly = 1) { tigerDao.updateTrackLikeStatus("t1", false) }
    }

    @Test
    fun `toggleTrackLikeStatus falls back to caller snapshot when DB row is absent`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val tigerDao = mockk<TigerDao>(relaxed = true)
        coEvery { tigerDao.getTrackLikeStatus("missing") } returns null
        coEvery { tigerDao.updateTrackLikeStatus("missing", any()) } returns 0

        val audioRepository = AudioRepository(
            context = mockk(relaxed = true),
            localAudioDataSource = mockk(relaxed = true),
            playlistDao = mockk(relaxed = true),
            tigerDao = tigerDao,
            navidromeRepository = mockk(relaxed = true),
            statsEpoch = mockk(relaxed = true),
            musicFolderRepository = mockk(relaxed = true),
            safFolderScanner = mockk(relaxed = true),
            ioDispatcher = dispatcher
        )
        val engine = LibraryEngine(
            historyRepository = mockk(relaxed = true),
            audioRepository = audioRepository,
            mediaDataRepository = mockk(relaxed = true),
            musicFolderRepository = mockk(relaxed = true),
            m3uRepository = mockk(relaxed = true),
            storageRepository = mockk(relaxed = true),
            mediaBrowseTree = mockk(relaxed = true)
        )
        val likedTrack = AudioTrack(
            id = "missing",
            title = "Remote",
            artist = "Artist",
            album = "Album",
            uri = mockk<Uri>(relaxed = true),
            artworkUri = mockk<Uri>(relaxed = true),
            durationMs = 180_000L,
            mimeType = "audio/mpeg",
            isLiked = true
        )

        assertFalse(engine.toggleTrackLikeStatus(likedTrack))
        coVerify(exactly = 1) { tigerDao.updateTrackLikeStatus("missing", false) }
    }
}
