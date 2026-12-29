package com.tigerplayer.data.model

import androidx.annotation.StringRes
import com.tigerplayer.R
import java.util.Locale

/**
 * Categorization of storage consumers within TigerPlayer.
 */
enum class StorageCategory(val displayName: String, @param:StringRes @get:StringRes val displayNameRes: Int) {
    ARTWORK("Artwork & Images", R.string.storage_cat_artwork),
    OTHER_CACHE("HTTP & Temp Cache", R.string.storage_cat_other_cache),
    EXTERNAL_CACHE("External Cache", R.string.storage_cat_external_cache),
    LYRICS("Synchronized Lyrics", R.string.storage_cat_lyrics),
    ARTISTS("Artist Metadata", R.string.storage_cat_artists),
    WAVEFORMS("Audio Waveforms", R.string.storage_cat_waveforms),
    DATABASE_MAIN("Room Database", R.string.storage_cat_database_main),
    DATABASE_JOURNAL("DB Journal (WAL/SHM)", R.string.storage_cat_database_journal),
    APP_FILES("App Files & DataStore", R.string.storage_cat_app_files),
    SHARED_PREFS("Preferences & Secure Keys", R.string.storage_cat_shared_prefs),
    DATABASE_INTERNAL("Core Database & Settings", R.string.storage_cat_database_internal)
}

/**
 * Storage metrics for a distinct subsystem category.
 */
data class StorageCategoryInfo(
    val category: StorageCategory,
    val sizeBytes: Long,
    val itemCount: Int? = null,
    val isPurgeable: Boolean = true,
    val isEstimated: Boolean = false
) {
    val formattedSize: String
        get() = sizeBytes.formatBytes()
}

/**
 * Aggregate snapshot of TigerPlayer's on-disk storage utilization.
 *
 * Physical disk categories (`artwork`, `otherCache`, `externalCache`, `databaseMain`,
 * `databaseJournal`, `appFiles`, `sharedPrefs`) are mutually exclusive and sum to
 * [totalMeasuredDiskBytes]. Logical Room cache estimates (`lyrics`, `artists`, `waveforms`)
 * reside inside [databaseMain] and are tracked separately via [estimatedPurgeableDbBytes]
 * so purgeable totals can never exceed actual app storage on disk.
 */
data class StorageBreakdown(
    val totalAppSizeBytes: Long = 0L,
    val totalCacheSizeBytes: Long = 0L,
    val artwork: StorageCategoryInfo = StorageCategoryInfo(StorageCategory.ARTWORK, 0L),
    val otherCache: StorageCategoryInfo = StorageCategoryInfo(StorageCategory.OTHER_CACHE, 0L),
    val externalCache: StorageCategoryInfo = StorageCategoryInfo(StorageCategory.EXTERNAL_CACHE, 0L),
    val lyrics: StorageCategoryInfo = StorageCategoryInfo(StorageCategory.LYRICS, 0L, isEstimated = true),
    val artists: StorageCategoryInfo = StorageCategoryInfo(StorageCategory.ARTISTS, 0L, isEstimated = true),
    val waveforms: StorageCategoryInfo = StorageCategoryInfo(StorageCategory.WAVEFORMS, 0L, isEstimated = true),
    val databaseMain: StorageCategoryInfo = StorageCategoryInfo(
        category = StorageCategory.DATABASE_MAIN,
        sizeBytes = 0L,
        isPurgeable = false
    ),
    val databaseJournal: StorageCategoryInfo = StorageCategoryInfo(
        category = StorageCategory.DATABASE_JOURNAL,
        sizeBytes = 0L,
        isPurgeable = false
    ),
    val appFiles: StorageCategoryInfo = StorageCategoryInfo(
        category = StorageCategory.APP_FILES,
        sizeBytes = 0L,
        isPurgeable = false
    ),
    val sharedPrefs: StorageCategoryInfo = StorageCategoryInfo(
        category = StorageCategory.SHARED_PREFS,
        sizeBytes = 0L,
        isPurgeable = false
    ),
    val internalData: StorageCategoryInfo = StorageCategoryInfo(
        category = StorageCategory.DATABASE_INTERNAL,
        sizeBytes = 0L,
        isPurgeable = false
    ),
    val isCalculating: Boolean = false
) {
    val totalPurgeableDiskBytes: Long
        get() = artwork.sizeBytes + otherCache.sizeBytes + externalCache.sizeBytes

    val estimatedPurgeableDbBytes: Long
        get() = lyrics.sizeBytes + artists.sizeBytes + waveforms.sizeBytes

    val hasPurgeableItems: Boolean
        get() = totalPurgeableDiskBytes > 0L ||
            (lyrics.itemCount ?: 0) > 0 ||
            (artists.itemCount ?: 0) > 0 ||
            (waveforms.itemCount ?: 0) > 0 ||
            estimatedPurgeableDbBytes > 0L

    val totalMeasuredDiskBytes: Long
        get() = artwork.sizeBytes + otherCache.sizeBytes + externalCache.sizeBytes +
            databaseMain.sizeBytes + databaseJournal.sizeBytes + appFiles.sizeBytes +
            sharedPrefs.sizeBytes

    val formattedTotalAppSize: String
        get() = totalAppSizeBytes.formatBytes()

    val formattedTotalCacheSize: String
        get() = totalCacheSizeBytes.formatBytes()

    val formattedPurgeableDiskSize: String
        get() = totalPurgeableDiskBytes.formatBytes()

    val formattedEstimatedDbSize: String
        get() = estimatedPurgeableDbBytes.formatBytes()
}

/**
 * Formats a raw byte count into a human-readable string (e.g. "12.45 MB", "512 KB", "0 B").
 */
fun Long.formatBytes(): String {
    if (this <= 0L) return "0 B"
    val kb = this / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
        gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
        mb >= 1.0 -> String.format(Locale.US, "%.2f MB", mb)
        kb >= 1.0 -> String.format(Locale.US, "%.1f KB", kb)
        else -> "$this B"
    }
}
