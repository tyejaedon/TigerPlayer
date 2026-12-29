package com.tigerplayer.data.repository

import android.content.Context
import android.content.pm.ApplicationInfo
import android.database.Cursor
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import com.tigerplayer.data.local.TigerDatabase
import com.tigerplayer.data.local.dao.TigerDao
import com.tigerplayer.data.model.StorageCategory
import com.tigerplayer.di.DatabaseModule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StorageRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val context = mockk<Context>(relaxed = true)
    private val tigerDatabase = mockk<TigerDatabase>(relaxed = true)
    private val openHelper = mockk<SupportSQLiteOpenHelper>(relaxed = true)
    private val writableDb = mockk<SupportSQLiteDatabase>(relaxed = true)
    private val cursor = mockk<Cursor>(relaxed = true)
    private val tigerDao = mockk<TigerDao>(relaxed = true)
    private val lyricsRepository = mockk<LyricsRepository>(relaxed = true)
    private val mediaDataRepository = mockk<MediaDataRepository>(relaxed = true)

    private lateinit var storageRepository: StorageRepository

    private lateinit var cacheDir: File
    private lateinit var externalCacheDir: File
    private lateinit var filesDir: File
    private lateinit var sharedPrefsDir: File
    private lateinit var dbFile: File
    private lateinit var walFile: File
    private lateinit var shmFile: File

    @Before
    fun setUp() {
        cacheDir = tempFolder.newFolder("cache")
        externalCacheDir = tempFolder.newFolder("external_cache")
        filesDir = tempFolder.newFolder("files")
        sharedPrefsDir = tempFolder.newFolder("shared_prefs")
        dbFile = tempFolder.newFile(DatabaseModule.DATABASE_NAME)
        dbFile.writeBytes(ByteArray(1024))
        walFile = tempFolder.newFile("${DatabaseModule.DATABASE_NAME}-wal")
        walFile.writeBytes(ByteArray(512))
        shmFile = tempFolder.newFile("${DatabaseModule.DATABASE_NAME}-shm")
        shmFile.writeBytes(ByteArray(128))

        val appInfo = ApplicationInfo().apply {
            dataDir = tempFolder.root.absolutePath
        }
        every { context.applicationInfo } returns appInfo
        every { context.cacheDir } returns cacheDir
        every { context.externalCacheDir } returns externalCacheDir
        every { context.filesDir } returns filesDir
        every { context.getDatabasePath(DatabaseModule.DATABASE_NAME) } returns dbFile
        every { context.getDatabasePath("${DatabaseModule.DATABASE_NAME}-wal") } returns walFile
        every { context.getDatabasePath("${DatabaseModule.DATABASE_NAME}-shm") } returns shmFile

        every { tigerDatabase.openHelper } returns openHelper
        every { openHelper.writableDatabase } returns writableDb
        every { writableDb.query("PRAGMA wal_checkpoint(TRUNCATE)") } answers {
            walFile.writeBytes(ByteArray(0))
            shmFile.writeBytes(ByteArray(0))
            cursor
        }
        every { cursor.moveToFirst() } returns true

        storageRepository = StorageRepository(
            context = context,
            tigerDatabase = tigerDatabase,
            tigerDao = tigerDao,
            lyricsRepository = lyricsRepository,
            mediaDataRepository = mediaDataRepository
        )
    }

    @Test
    fun getStorageBreakdownMeasuresVaultDbWalShmSharedPrefsAndSeparatesEstimates() = runBlocking {
        val imageCacheDir = File(cacheDir, "image_cache").apply { mkdirs() }
        File(imageCacheDir, "art1.jpg").writeBytes(ByteArray(2048))
        File(imageCacheDir, "art2.jpg").writeBytes(ByteArray(2048))
        File(cacheDir, "http.tmp").writeBytes(ByteArray(300))
        File(externalCacheDir, "ext.tmp").writeBytes(ByteArray(400))
        File(filesDir, "store.preferences_pb").writeBytes(ByteArray(256))
        File(sharedPrefsDir, "navidrome_secure_prefs.xml").writeBytes(ByteArray(128))

        coEvery { tigerDao.getLyricsCacheCount() } returns 10
        coEvery { tigerDao.getArtistCacheCount() } returns 5
        coEvery { tigerDao.getWaveformCacheCount() } returns 8

        val breakdown = storageRepository.getStorageBreakdown()

        assertEquals(StorageCategory.ARTWORK, breakdown.artwork.category)
        assertEquals(4096L, breakdown.artwork.sizeBytes)
        assertEquals(2, breakdown.artwork.itemCount)

        assertEquals(300L, breakdown.otherCache.sizeBytes)
        assertEquals(1, breakdown.otherCache.itemCount)
        assertEquals(400L, breakdown.externalCache.sizeBytes)
        assertEquals(1, breakdown.externalCache.itemCount)
        assertEquals(4796L, breakdown.totalCacheSizeBytes)
        assertEquals(4796L, breakdown.totalPurgeableDiskBytes)

        assertEquals(1024L, breakdown.databaseMain.sizeBytes)
        assertEquals(640L, breakdown.databaseJournal.sizeBytes)
        assertEquals(256L, breakdown.appFiles.sizeBytes)
        assertEquals(1, breakdown.appFiles.itemCount)
        assertEquals(128L, breakdown.sharedPrefs.sizeBytes)
        assertEquals(1, breakdown.sharedPrefs.itemCount)

        assertEquals(35_000L + 10_000L + 12_000L, breakdown.estimatedPurgeableDbBytes)
        assertEquals(breakdown.totalMeasuredDiskBytes, breakdown.totalAppSizeBytes)
        assertTrue(breakdown.totalPurgeableDiskBytes <= breakdown.totalAppSizeBytes)
    }

    @Test
    fun clearArtworkCacheDeletesOnlyImageCacheContents() = runBlocking {
        val imageCacheDir = File(cacheDir, "image_cache").apply { mkdirs() }
        val imageFile = File(imageCacheDir, "art.jpg").apply { writeBytes(ByteArray(1024)) }
        val otherCacheFile = File(cacheDir, "other.tmp").apply { writeBytes(ByteArray(512)) }

        val freed = storageRepository.clearArtworkCache()

        assertEquals(1024L, freed)
        assertFalse(imageFile.exists())
        assertTrue(otherCacheFile.exists())
    }

    @Test
    fun clearOtherCachePreservesImageCache() = runBlocking {
        val imageCacheDir = File(cacheDir, "image_cache").apply { mkdirs() }
        val imageFile = File(imageCacheDir, "art.jpg").apply { writeBytes(ByteArray(1024)) }
        val otherCacheFile = File(cacheDir, "other.tmp").apply { writeBytes(ByteArray(512)) }

        val freed = storageRepository.clearOtherCache()

        assertEquals(512L, freed)
        assertTrue(imageFile.exists())
        assertFalse(otherCacheFile.exists())
    }

    @Test
    fun clearExternalCacheDeletesExternalFiles() = runBlocking {
        val extFile = File(externalCacheDir, "ext.tmp").apply { writeBytes(ByteArray(768)) }

        val freed = storageRepository.clearExternalCache()

        assertEquals(768L, freed)
        assertFalse(extFile.exists())
    }

    @Test
    fun clearLyricsCacheDelegatesAndCheckpointsWal() = runBlocking {
        storageRepository.clearLyricsCache()
        coVerify(exactly = 1) { lyricsRepository.clearLyricsCache() }
        verify(exactly = 1) { writableDb.query("PRAGMA wal_checkpoint(TRUNCATE)") }
    }

    @Test
    fun clearArtistCacheDelegatesAndCheckpointsWal() = runBlocking {
        storageRepository.clearArtistCache()
        coVerify(exactly = 1) { mediaDataRepository.clearArtistCache() }
        verify(exactly = 1) { writableDb.query("PRAGMA wal_checkpoint(TRUNCATE)") }
    }

    @Test
    fun clearWaveformCacheDelegatesAndCheckpointsWal() = runBlocking {
        storageRepository.clearWaveformCache()
        coVerify(exactly = 1) { tigerDao.clearWaveformCache() }
        verify(exactly = 1) { writableDb.query("PRAGMA wal_checkpoint(TRUNCATE)") }
    }

    @Test
    fun clearAllTemporaryCachesWipesDiskTransientsAndCheckpointsWal() = runBlocking {
        val f1 = File(cacheDir, "temp1.bin").apply { writeBytes(ByteArray(1024)) }
        val f2 = File(externalCacheDir, "temp2.bin").apply { writeBytes(ByteArray(2048)) }

        val freed = storageRepository.clearAllTemporaryCaches()

        assertEquals(3072L + 512L + 128L, freed)
        assertFalse(f1.exists())
        assertFalse(f2.exists())
        coVerify(exactly = 1) { lyricsRepository.clearLyricsCache() }
        coVerify(exactly = 1) { mediaDataRepository.clearArtistCache() }
        coVerify(exactly = 1) { tigerDao.clearWaveformCache() }
        verify(exactly = 1) { writableDb.query("PRAGMA wal_checkpoint(TRUNCATE)") }
        verify(exactly = 1) { cursor.moveToFirst() }
        verify(exactly = 1) { cursor.close() }
    }
}
