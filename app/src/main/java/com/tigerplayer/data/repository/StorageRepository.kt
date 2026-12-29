package com.tigerplayer.data.repository

import android.content.Context
import com.tigerplayer.data.local.TigerDatabase
import com.tigerplayer.data.local.dao.TigerDao
import com.tigerplayer.data.model.StorageBreakdown
import com.tigerplayer.data.model.StorageCategory
import com.tigerplayer.data.model.StorageCategoryInfo
import com.tigerplayer.di.DatabaseModule
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Repository responsible for calculating disk utilization and managing cache lifecycle.
 */
@Singleton
class StorageRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val tigerDatabase: TigerDatabase,
    private val tigerDao: TigerDao,
    private val lyricsRepository: LyricsRepository,
    private val mediaDataRepository: MediaDataRepository
) {
    private data class DirStats(val bytes: Long, val fileCount: Int)

    /**
     * Inspects the file system and database to compute an aggregated storage breakdown.
     */
    suspend fun getStorageBreakdown(): StorageBreakdown = withContext(Dispatchers.IO) {
        val cacheDir = context.cacheDir
        val externalCacheDir = context.externalCacheDir
        val filesDir = context.filesDir
        val sharedPrefsDir = resolveSharedPrefsDir()

        val imageCacheDir = File(cacheDir, IMAGE_CACHE_DIR)
        val artworkStats = measureDirectory(imageCacheDir)
        val otherCacheStats = measureDirectory(cacheDir, excluded = imageCacheDir)
        val externalCacheStats = measureDirectory(externalCacheDir)
        val totalCacheBytes = artworkStats.bytes + otherCacheStats.bytes + externalCacheStats.bytes

        val lyricsCount = tigerDao.getLyricsCacheCount()
        // Estimated logical footprint inside Room DB: average ~3.5 KB per synchronized lyrics entry
        val lyricsBytes = lyricsCount * 3_500L

        val artistCount = tigerDao.getArtistCacheCount()
        // Estimated logical footprint inside Room DB: average ~2.0 KB per cached artist biography/metadata
        val artistBytes = artistCount * 2_000L

        val waveformCount = tigerDao.getWaveformCacheCount()
        // Estimated logical footprint inside Room DB: average ~1.5 KB per downsampled waveform RMS peak blob
        val waveformBytes = waveformCount * 1_500L

        val dbName = DatabaseModule.DATABASE_NAME
        val dbFile = context.getDatabasePath(dbName)
        val dbWalFile = context.getDatabasePath("$dbName-wal")
        val dbShmFile = context.getDatabasePath("$dbName-shm")
        val dbMainBytes = if (dbFile.exists()) dbFile.length() else 0L
        val dbJournalBytes = (if (dbWalFile.exists()) dbWalFile.length() else 0L) +
            (if (dbShmFile.exists()) dbShmFile.length() else 0L)
        val dbBytes = dbMainBytes + dbJournalBytes

        val filesStats = measureDirectory(filesDir)
        val sharedPrefsStats = measureDirectory(sharedPrefsDir)
        val coreDataBytes = dbBytes + filesStats.bytes + sharedPrefsStats.bytes

        val totalAppBytes = totalCacheBytes + coreDataBytes

        StorageBreakdown(
            totalAppSizeBytes = totalAppBytes,
            totalCacheSizeBytes = totalCacheBytes,
            artwork = StorageCategoryInfo(
                category = StorageCategory.ARTWORK,
                sizeBytes = artworkStats.bytes,
                itemCount = artworkStats.fileCount,
                isPurgeable = true,
                isEstimated = false
            ),
            otherCache = StorageCategoryInfo(
                category = StorageCategory.OTHER_CACHE,
                sizeBytes = otherCacheStats.bytes,
                itemCount = otherCacheStats.fileCount,
                isPurgeable = true,
                isEstimated = false
            ),
            externalCache = StorageCategoryInfo(
                category = StorageCategory.EXTERNAL_CACHE,
                sizeBytes = externalCacheStats.bytes,
                itemCount = externalCacheStats.fileCount,
                isPurgeable = true,
                isEstimated = false
            ),
            lyrics = StorageCategoryInfo(
                category = StorageCategory.LYRICS,
                sizeBytes = lyricsBytes,
                itemCount = lyricsCount,
                isPurgeable = true,
                isEstimated = true
            ),
            artists = StorageCategoryInfo(
                category = StorageCategory.ARTISTS,
                sizeBytes = artistBytes,
                itemCount = artistCount,
                isPurgeable = true,
                isEstimated = true
            ),
            waveforms = StorageCategoryInfo(
                category = StorageCategory.WAVEFORMS,
                sizeBytes = waveformBytes,
                itemCount = waveformCount,
                isPurgeable = true,
                isEstimated = true
            ),
            databaseMain = StorageCategoryInfo(
                category = StorageCategory.DATABASE_MAIN,
                sizeBytes = dbMainBytes,
                itemCount = null,
                isPurgeable = false,
                isEstimated = false
            ),
            databaseJournal = StorageCategoryInfo(
                category = StorageCategory.DATABASE_JOURNAL,
                sizeBytes = dbJournalBytes,
                itemCount = null,
                isPurgeable = false,
                isEstimated = false
            ),
            appFiles = StorageCategoryInfo(
                category = StorageCategory.APP_FILES,
                sizeBytes = filesStats.bytes,
                itemCount = filesStats.fileCount,
                isPurgeable = false,
                isEstimated = false
            ),
            sharedPrefs = StorageCategoryInfo(
                category = StorageCategory.SHARED_PREFS,
                sizeBytes = sharedPrefsStats.bytes,
                itemCount = sharedPrefsStats.fileCount,
                isPurgeable = false,
                isEstimated = false
            ),
            internalData = StorageCategoryInfo(
                category = StorageCategory.DATABASE_INTERNAL,
                sizeBytes = coreDataBytes,
                itemCount = null,
                isPurgeable = false,
                isEstimated = false
            ),
            isCalculating = false
        )
    }

    /**
     * Purges cached album and artist artwork from Coil disk cache.
     * @return Number of bytes freed.
     */
    suspend fun clearArtworkCache(): Long = withContext(Dispatchers.IO) {
        val imageCacheDir = File(context.cacheDir, IMAGE_CACHE_DIR)
        val sizeBefore = measureDirectory(imageCacheDir).bytes
        deleteDirectoryContents(imageCacheDir)
        (sizeBefore - measureDirectory(imageCacheDir).bytes).coerceAtLeast(0L)
    }

    /**
     * Purges HTTP and miscellaneous temporary files from internal cacheDir while preserving image_cache.
     * @return Number of bytes freed.
     */
    suspend fun clearOtherCache(): Long = withContext(Dispatchers.IO) {
        val cacheDir = context.cacheDir
        val imageCacheDir = File(cacheDir, IMAGE_CACHE_DIR)
        val sizeBefore = measureDirectory(cacheDir, excluded = imageCacheDir).bytes
        deleteDirectoryContents(cacheDir, excluded = imageCacheDir)
        (sizeBefore - measureDirectory(cacheDir, excluded = imageCacheDir).bytes).coerceAtLeast(0L)
    }

    /**
     * Purges external cacheDir contents.
     * @return Number of bytes freed.
     */
    suspend fun clearExternalCache(): Long = withContext(Dispatchers.IO) {
        val externalCacheDir = context.externalCacheDir
        val sizeBefore = measureDirectory(externalCacheDir).bytes
        deleteDirectoryContents(externalCacheDir)
        (sizeBefore - measureDirectory(externalCacheDir).bytes).coerceAtLeast(0L)
    }

    /**
     * Purges cached synchronized lyrics from the local database and truncates WAL.
     */
    suspend fun clearLyricsCache(): Unit = withContext(Dispatchers.IO) {
        lyricsRepository.clearLyricsCache()
        checkpointDatabase()
    }

    /**
     * Purges cached artist biographies and remote metadata from the local database and truncates WAL.
     */
    suspend fun clearArtistCache(): Unit = withContext(Dispatchers.IO) {
        mediaDataRepository.clearArtistCache()
        checkpointDatabase()
    }

    /**
     * Purges downsampled audio waveform peaks from the local database and truncates WAL.
     */
    suspend fun clearWaveformCache(): Unit = withContext(Dispatchers.IO) {
        tigerDao.clearWaveformCache()
        checkpointDatabase()
    }

    /**
     * Purges all non-essential temporary caches across the file system and database.
     * Strictly preserves user playlists, playback history, and preferences.
     * @return Number of physical disk bytes freed (including truncated WAL/SHM journal).
     */
    suspend fun clearAllTemporaryCaches(): Long = withContext(Dispatchers.IO) {
        val cacheBefore = measureDirectory(context.cacheDir).bytes +
            measureDirectory(context.externalCacheDir).bytes
        val dbJournalBefore = dbJournalSizeBytes()

        // 1. Purge physical caches on disk
        deleteDirectoryContents(context.cacheDir)
        deleteDirectoryContents(context.externalCacheDir)

        // 2. Purge transient database caches and truncate WAL
        try {
            lyricsRepository.clearLyricsCache()
            mediaDataRepository.clearArtistCache()
            tigerDao.clearWaveformCache()
            checkpointDatabase()
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            // Non-fatal if DB clear fails partially during IO purge
        }

        val cacheAfter = measureDirectory(context.cacheDir).bytes +
            measureDirectory(context.externalCacheDir).bytes
        val dbJournalAfter = dbJournalSizeBytes()
        ((cacheBefore + dbJournalBefore) - (cacheAfter + dbJournalAfter)).coerceAtLeast(0L)
    }

    private fun resolveSharedPrefsDir(): File? {
        val dataDir = context.applicationInfo?.dataDir?.takeIf { it.isNotBlank() }
        return if (dataDir != null) {
            File(dataDir, SHARED_PREFS_DIR)
        } else {
            context.filesDir?.parentFile?.let { File(it, SHARED_PREFS_DIR) }
        }
    }

    private fun dbJournalSizeBytes(): Long {
        val dbName = DatabaseModule.DATABASE_NAME
        val wal = context.getDatabasePath("$dbName-wal")
        val shm = context.getDatabasePath("$dbName-shm")
        return (if (wal.exists()) wal.length() else 0L) +
            (if (shm.exists()) shm.length() else 0L)
    }

    private fun checkpointDatabase() {
        try {
            tigerDatabase.openHelper.writableDatabase
                .query("PRAGMA wal_checkpoint(TRUNCATE)")
                ?.use { it.moveToFirst() }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            // Best-effort WAL compaction; non-fatal if DB is closed or mocked in unit tests.
        }
    }

    private fun measureDirectory(dir: File?, excluded: File? = null): DirStats {
        if (dir == null || !dir.exists()) return DirStats(0L, 0)
        val excludedCanonical = excluded?.absolutePath
        var bytes = 0L
        var fileCount = 0
        val files = dir.listFiles() ?: return DirStats(0L, 0)
        for (file in files) {
            if (excludedCanonical != null && file.absolutePath == excludedCanonical) continue
            if (file.isDirectory) {
                val child = measureDirectory(file, excluded)
                bytes += child.bytes
                fileCount += child.fileCount
            } else {
                bytes += file.length()
                fileCount++
            }
        }
        return DirStats(bytes, fileCount)
    }

    private fun deleteDirectoryContents(dir: File?, excluded: File? = null): Boolean {
        if (dir == null || !dir.exists()) return false
        val excludedCanonical = excluded?.absolutePath
        var success = true
        val files = dir.listFiles() ?: return false
        for (file in files) {
            if (excludedCanonical != null && file.absolutePath == excludedCanonical) continue
            val deleted = if (file.isDirectory) {
                deleteDirectoryContents(file, excluded) && file.delete()
            } else {
                file.delete()
            }
            if (!deleted) success = false
        }
        return success
    }

    private companion object {
        const val IMAGE_CACHE_DIR = "image_cache"
        const val SHARED_PREFS_DIR = "shared_prefs"
    }
}
