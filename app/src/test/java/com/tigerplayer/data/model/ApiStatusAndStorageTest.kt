package com.tigerplayer.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ApiStatusAndStorageTest {

    @Test
    fun `isConfiguredBuildKey rejects blanks and placeholders and accepts real keys`() {
        assertFalse(isConfiguredBuildKey(null))
        assertFalse(isConfiguredBuildKey(""))
        assertFalse(isConfiguredBuildKey("   "))
        assertFalse(isConfiguredBuildKey("MISSING_ID"))
        assertFalse(isConfiguredBuildKey("missing_api_key"))
        assertFalse(isConfiguredBuildKey("PLACEHOLDER"))
        assertFalse(isConfiguredBuildKey("YOUR_KEY_HERE"))
        assertFalse(isConfiguredBuildKey("NULL"))
        assertTrue(isConfiguredBuildKey("abc123configured"))
    }

    @Test
    fun `ApiEndpointStatus defaults to UNCONFIGURED only when keyRequired and missing`() {
        val missingKey = ApiEndpointStatus(
            id = "spotify",
            name = "Spotify",
            category = "Streaming",
            endpointHost = "api.spotify.com",
            keyRequired = true,
            isConfigured = false
        )
        val publicApi = ApiEndpointStatus(
            id = "lrclib",
            name = "LRCLIB",
            category = "Lyrics",
            endpointHost = "lrclib.net",
            keyRequired = false,
            isConfigured = true
        )
        assertEquals(ApiHealthState.UNCONFIGURED, missingKey.healthState)
        assertEquals(ApiHealthState.UNKNOWN, publicApi.healthState)
    }

    @Test
    fun `StorageBreakdown separates measured disk bytes from estimated row footprints`() {
        val breakdown = StorageBreakdown(
            artwork = StorageCategoryInfo(StorageCategory.ARTWORK, sizeBytes = 1000L, isEstimated = false),
            otherCache = StorageCategoryInfo(StorageCategory.OTHER_CACHE, sizeBytes = 500L, isEstimated = false),
            externalCache = StorageCategoryInfo(StorageCategory.EXTERNAL_CACHE, sizeBytes = 250L, isEstimated = false),
            lyrics = StorageCategoryInfo(StorageCategory.LYRICS, sizeBytes = 3500L, itemCount = 1, isEstimated = true),
            artists = StorageCategoryInfo(StorageCategory.ARTISTS, sizeBytes = 2000L, itemCount = 1, isEstimated = true),
            waveforms = StorageCategoryInfo(StorageCategory.WAVEFORMS, sizeBytes = 1500L, itemCount = 1, isEstimated = true),
            databaseMain = StorageCategoryInfo(StorageCategory.DATABASE_MAIN, sizeBytes = 4000L, isPurgeable = false),
            databaseJournal = StorageCategoryInfo(StorageCategory.DATABASE_JOURNAL, sizeBytes = 1000L, isPurgeable = false),
            appFiles = StorageCategoryInfo(StorageCategory.APP_FILES, sizeBytes = 2000L, isPurgeable = false)
        )

        assertEquals(8750L, breakdown.totalPurgeableBytes)
        assertEquals(8750L, breakdown.totalMeasuredDiskBytes)
        assertTrue(breakdown.lyrics.isEstimated)
        assertTrue(breakdown.artists.isEstimated)
        assertTrue(breakdown.waveforms.isEstimated)
        assertFalse(breakdown.artwork.isEstimated)
        assertFalse(breakdown.databaseMain.isEstimated)
    }
}
