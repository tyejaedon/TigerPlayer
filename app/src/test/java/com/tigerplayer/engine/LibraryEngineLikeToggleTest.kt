package com.tigerplayer.engine

import android.net.Uri
import com.tigerplayer.data.local.TigerDatabase
import com.tigerplayer.data.local.dao.PlaylistDao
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

    private fun createTransactionDatabase(): TigerDatabase {
        val db = mockk<TigerDatabase>(relaxed = true)
        coEvery { db.runInTransaction(any<suspend () -> Any?>()) } coAnswers {
            firstArg<suspend () -> Any?>().invoke()
        }
        return db
    }

    private fun createRepository(
        tigerDao: TigerDao,
        playlistDao: PlaylistDao = mockk(relaxed = true),
        tigerDatabase: TigerDatabase = createTransactionDatabase(),
        dispatcher: kotlinx.coroutines.CoroutineDispatcher
    ): AudioRepository = AudioRepository(
        context = mockk(relaxed = true),
        localAudioDataSource = mockk(relaxed = true),
        playlistDao = playlistDao,
        tigerDao = tigerDao,
        tigerDatabase = tigerDatabase,
        navidromeRepository = mockk(relaxed = true),
        statsEpoch = mockk(relaxed = true),
        musicFolderRepository = mockk(relaxed = true),
        safFolderScanner = mockk(relaxed = true),
        ioDispatcher = dispatcher
    )

    private fun createEngine(audioRepository: AudioRepository): LibraryEngine = LibraryEngine(
        historyRepository = mockk(relaxed = true),
        audioRepository = audioRepository,
        mediaDataRepository = mockk(relaxed = true),
        musicFolderRepository = mockk(relaxed = true),
        m3uRepository = mockk(relaxed = true),
        storageRepository = mockk(relaxed = true),
        mediaBrowseTree = mockk(relaxed = true)
    )

    @Test
    fun `concurrent toggleTrackLikeStatus calls serialize inside transaction and flip persisted state`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val tigerDao = mockk<TigerDao>(relaxed = true)
        val playlistDao = mockk<PlaylistDao>(relaxed = true)
        val tigerDatabase = createTransactionDatabase()
        var persistedLiked: Boolean? = false
        val firstEntered = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        val ensureCalls = AtomicInteger(0)

        coEvery { tigerDao.getTrackLikeStatus("t1") } answers { persistedLiked }
        coEvery { tigerDao.updateTrackLikeStatus("t1", any()) } answers {
            persistedLiked = secondArg<Boolean>()
            1
        }
        coEvery { playlistDao.ensureSingletonLikedPlaylist() } coAnswers {
            if (ensureCalls.incrementAndGet() == 1) {
                firstEntered.complete(Unit)
                releaseFirst.await()
            }
            emptyList()
        }

        val engine = createEngine(createRepository(tigerDao, playlistDao, tigerDatabase, dispatcher))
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

        val firstJob = async { engine.toggleTrackLikeStatus(staleSnapshot) }
        firstEntered.await()
        val secondJob = async { engine.toggleTrackLikeStatus(staleSnapshot) }
        testScheduler.runCurrent()
        // Second call must remain blocked behind likeToggleMutex until first finishes.
        assertFalse(secondJob.isCompleted)
        assertEquals(false, persistedLiked)

        releaseFirst.complete(Unit)
        val (firstResult, secondResult) = awaitAll(firstJob, secondJob)

        assertTrue(firstResult)
        assertFalse(secondResult)
        assertEquals(false, persistedLiked)
        coVerify(exactly = 2) { tigerDatabase.runInTransaction(any<suspend () -> Any?>()) }
        coVerify(exactly = 1) { tigerDao.updateTrackLikeStatus("t1", true) }
        coVerify(exactly = 1) { tigerDao.updateTrackLikeStatus("t1", false) }
        coVerify(exactly = 1) { playlistDao.ensureSingletonLikedPlaylist() }
        coVerify(exactly = 1) { playlistDao.removeTrackAndReorder(LibraryEngine.LIKED_SONGS_ID, "t1") }
    }

    @Test
    fun `likeTrack and toggleTrackLikeStatus share mutex and transaction path`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val tigerDao = mockk<TigerDao>(relaxed = true)
        val tigerDatabase = createTransactionDatabase()
        var persistedLiked: Boolean? = false

        coEvery { tigerDao.getTrackLikeStatus("t2") } answers { persistedLiked }
        coEvery { tigerDao.updateTrackLikeStatus("t2", any()) } answers {
            persistedLiked = secondArg<Boolean>()
            1
        }

        val engine = createEngine(createRepository(tigerDao, tigerDatabase = tigerDatabase, dispatcher = dispatcher))
        val track = AudioTrack(
            id = "t2",
            title = "Track",
            artist = "Artist",
            album = "Album",
            uri = mockk<Uri>(relaxed = true),
            artworkUri = mockk<Uri>(relaxed = true),
            durationMs = 180_000L,
            mimeType = "audio/mpeg",
            isLiked = false
        )

        assertTrue(engine.likeTrack(track))
        assertEquals(true, persistedLiked)
        assertFalse(engine.toggleTrackLikeStatus(track))
        assertEquals(false, persistedLiked)
        coVerify(exactly = 2) { tigerDatabase.runInTransaction(any<suspend () -> Any?>()) }
    }

    @Test
    fun `toggleTrackLikeStatus falls back to caller snapshot when DB row is absent`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val tigerDao = mockk<TigerDao>(relaxed = true)
        coEvery { tigerDao.getTrackLikeStatus("missing") } returns null
        coEvery { tigerDao.updateTrackLikeStatus("missing", any()) } returns 0

        val engine = createEngine(createRepository(tigerDao, dispatcher = dispatcher))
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
