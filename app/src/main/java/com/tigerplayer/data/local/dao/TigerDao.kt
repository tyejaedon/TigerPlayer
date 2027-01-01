package com.tigerplayer.data.local.dao

import androidx.room.*
import com.tigerplayer.data.local.entity.ArtistCacheEntity
import com.tigerplayer.data.local.entity.CachedTrackEntity
import com.tigerplayer.data.local.entity.LyricsCacheEntity
import com.tigerplayer.data.local.entity.PlaybackHistoryEntity
import com.tigerplayer.data.local.entity.PlaylistTrackCrossRef
import com.tigerplayer.data.local.entity.WaveformCacheEntity
import com.tigerplayer.data.model.TrackFingerprint
import kotlinx.coroutines.flow.Flow

/**
 * 📊 ANALYTICAL DATA MODELS
 */
data class ArtistStats(
    val artistName: String,
    val playCount: Int,
    val totalListeningMs: Long,
    val imageUrl: String? = null
)

data class TrackStats(
    val trackId: String,
    val title: String,
    val artist: String,
    val imageUrl: String?,
    val playCount: Int
)

data class ArtistSummary(
    val name: String,
    val trackCount: Int,
    val albumCount: Int,
    val genres: String?,
    val imageUrl: String?,
    val bio: String?
)

data class SonicFootprintStats(
    val acoustic: Long,
    val electronic: Long,
    val bassHeavy: Long,
    val vocal: Long,
    val atmospheric: Long,
    val total: Long
)

/**
 * 🐅 TIGER DAO: THE ARCHIVE ENGINE
 * Optimized for high-frequency audio processing and real-time statistics.
 */
@Dao
@JvmSuppressWildcards
abstract class TigerDao {

    // ==========================================
    // --- 1. THE CHRONICLES (Playback History) ---
    // ==========================================

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertHistory(history: PlaybackHistoryEntity): Long

    @Query("SELECT * FROM playback_history ORDER BY timestamp DESC LIMIT 60")
    abstract fun getRecentTracks(): Flow<List<PlaybackHistoryEntity>>

    @Query("SELECT * FROM playback_history WHERE timestamp >= :startTime ORDER BY timestamp DESC LIMIT 60")
    abstract fun getRecentTracks(startTime: Long): Flow<List<PlaybackHistoryEntity>>

    /** Used once at startup to decide whether a stats epoch is needed (issue #80). */
    @Query("SELECT COUNT(*) FROM playback_history")
    abstract suspend fun getHistoryCountSync(): Int

    // --- BACKUP & RESTORE (one-shot reads / destructive writes, used only by BackupManager) ---

    /** One-shot snapshot of the entire history table, for export. Never observed by the UI. */
    @Query("SELECT * FROM playback_history ORDER BY timestamp ASC")
    abstract suspend fun getAllHistorySync(): List<PlaybackHistoryEntity>

    /**
     * Appends restored rows with fresh auto-generated ids (callers must pass `id = 0`).
     * Never used to satisfy normal playback recording — see [insertHistory].
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertHistoryBatch(history: List<PlaybackHistoryEntity>): List<Long>

    /** Wipes every history row. Only ever called for a "replace" restore. */
    @Query("DELETE FROM playback_history")
    abstract suspend fun clearHistory(): Int

    @Query("SELECT COALESCE(SUM(durationListenedMs), 0) FROM playback_history")
    abstract fun getTotalListeningTimeMs(): Flow<Long>

    @Query("SELECT COALESCE(SUM(durationListenedMs), 0) FROM playback_history WHERE timestamp >= :startTime")
    abstract fun getTotalListeningTimeMs(startTime: Long): Flow<Long>

    @Query("SELECT COUNT(*) FROM playback_history WHERE timestamp >= :startTime")
    abstract fun getTrackPlayCount(startTime: Long): Flow<Int>

    @Query("SELECT COUNT(*) FROM playback_history WHERE timestamp >= :startTime AND timestamp < :endTime")
    abstract fun getTrackPlayCountBetween(startTime: Long, endTime: Long): Flow<Int>

    /**
     * Classifies each play into 5 sonic axes and weights every axis by the actual time listened
     * ([PlaybackHistoryEntity.durationListenedMs]) rather than a raw play count, so a 20-second
     * skip no longer counts the same as a 40-minute loop.
     *
     * Prefers curated Last.fm genre tags cached in `artist_cache` (joined by normalized artist
     * name, same shape as [getTopArtists]) over guessing from free-text title/artist/album
     * keywords. The keyword heuristic is used only as a fallback for artists with no cached
     * genre data, since genre tags are considerably more reliable than title substring matches.
     */
    @Query(
        """
        WITH NormalizedHistory AS (
            SELECT
                trim(CASE
                    WHEN instr(lower(artist), ' featuring ') > 0 THEN substr(artist, 1, instr(lower(artist), ' featuring ') - 1)
                    WHEN instr(lower(artist), ' feat. ') > 0 THEN substr(artist, 1, instr(lower(artist), ' feat. ') - 1)
                    WHEN instr(lower(artist), ' feat.') > 0 THEN substr(artist, 1, instr(lower(artist), ' feat.') - 1)
                    WHEN instr(lower(artist), ' ft. ') > 0 THEN substr(artist, 1, instr(lower(artist), ' ft. ') - 1)
                    WHEN instr(lower(artist), ' ft.') > 0 THEN substr(artist, 1, instr(lower(artist), ' ft.') - 1)
                    WHEN instr(lower(artist), ' & ') > 0 THEN substr(artist, 1, instr(lower(artist), ' & ') - 1)
                    WHEN instr(artist, ',') > 0 THEN substr(artist, 1, instr(artist, ',') - 1)
                    WHEN instr(artist, '/') > 0 THEN substr(artist, 1, instr(artist, '/') - 1)
                    WHEN instr(artist, ';') > 0 THEN substr(artist, 1, instr(artist, ';') - 1)
                    ELSE artist
                END) as artistName,
                title, artist, album, durationListenedMs
            FROM playback_history
            WHERE timestamp >= :startTime
        ),
        Classified AS (
            SELECT
                h.durationListenedMs,
                ',' || lower(coalesce(ac.genres, '')) || ',' as genreTags,
                (ac.genres IS NOT NULL AND trim(ac.genres) != '') as hasGenres,
                lower(h.title || ' ' || h.artist || ' ' || h.album) as freeText
            FROM NormalizedHistory h
            LEFT JOIN artist_cache ac ON ac.artistName = lower(trim(h.artistName))
        )
        SELECT
            COALESCE(SUM(
                CASE WHEN (
                    (hasGenres AND (genreTags LIKE '%acoustic%' OR genreTags LIKE '%folk%' OR genreTags LIKE '%unplugged%' OR genreTags LIKE '%singer-songwriter%' OR genreTags LIKE '%singer/songwriter%' OR genreTags LIKE '%americana%'))
                    OR (NOT hasGenres AND (freeText LIKE '%acoustic%' OR freeText LIKE '%unplugged%' OR freeText LIKE '%folk%' OR freeText LIKE '%guitar%' OR freeText LIKE '%singer songwriter%'))
                ) THEN durationListenedMs ELSE 0 END
            ), 0) AS acoustic,
            COALESCE(SUM(
                CASE WHEN (
                    (hasGenres AND (genreTags LIKE '%electro%' OR genreTags LIKE '%edm%' OR genreTags LIKE '%house%' OR genreTags LIKE '%techno%' OR genreTags LIKE '%synth%' OR genreTags LIKE '%trance%' OR genreTags LIKE '%dance%'))
                    OR (NOT hasGenres AND (freeText LIKE '%electro%' OR freeText LIKE '%edm%' OR freeText LIKE '%house%' OR freeText LIKE '%techno%' OR freeText LIKE '%synth%' OR freeText LIKE '%trance%'))
                ) THEN durationListenedMs ELSE 0 END
            ), 0) AS electronic,
            COALESCE(SUM(
                CASE WHEN (
                    (hasGenres AND (genreTags LIKE '%bass%' OR genreTags LIKE '%trap%' OR genreTags LIKE '%drill%' OR genreTags LIKE '%dubstep%' OR genreTags LIKE '%drum and bass%' OR genreTags LIKE '%grime%'))
                    OR (NOT hasGenres AND (freeText LIKE '%bass%' OR freeText LIKE '%trap%' OR freeText LIKE '%drill%' OR freeText LIKE '%808%' OR freeText LIKE '%dubstep%'))
                ) THEN durationListenedMs ELSE 0 END
            ), 0) AS bassHeavy,
            COALESCE(SUM(
                CASE WHEN (
                    (hasGenres AND (genreTags LIKE '%vocal%' OR genreTags LIKE '%soul%' OR genreTags LIKE '%r&b%' OR genreTags LIKE '%gospel%' OR genreTags LIKE '%a cappella%' OR genreTags LIKE '%choir%'))
                    OR (NOT hasGenres AND (freeText LIKE '%vocal%' OR freeText LIKE '%choir%' OR freeText LIKE '%ballad%' OR freeText LIKE '%aria%' OR freeText LIKE '%soul%'))
                ) THEN durationListenedMs ELSE 0 END
            ), 0) AS vocal,
            COALESCE(SUM(
                CASE WHEN (
                    (hasGenres AND (genreTags LIKE '%ambient%' OR genreTags LIKE '%chill%' OR genreTags LIKE '%cinematic%' OR genreTags LIKE '%dream%' OR genreTags LIKE '%lofi%' OR genreTags LIKE '%lo-fi%' OR genreTags LIKE '%post-rock%' OR genreTags LIKE '%shoegaze%'))
                    OR (NOT hasGenres AND (freeText LIKE '%ambient%' OR freeText LIKE '%chill%' OR freeText LIKE '%cinematic%' OR freeText LIKE '%space%' OR freeText LIKE '%dream%' OR freeText LIKE '%lofi%'))
                ) THEN durationListenedMs ELSE 0 END
            ), 0) AS atmospheric,
            COALESCE(SUM(durationListenedMs), 0) AS total
        FROM Classified
    """
    )
    abstract fun getSonicFootprintStats(startTime: Long): Flow<SonicFootprintStats>

    /**
     * IDENTIFY TOP ARTIST
     * Performs a single-pass string cleaning to identify the most played artist.
     * Upgraded with CTE for better performance on large histories.
     */
    @Query(
        """
        WITH NormalizedHistory AS (
            SELECT
                trim(CASE
                    WHEN instr(lower(artist), ' featuring ') > 0 THEN substr(artist, 1, instr(lower(artist), ' featuring ') - 1)
                    WHEN instr(lower(artist), ' feat. ') > 0 THEN substr(artist, 1, instr(lower(artist), ' feat. ') - 1)
                    WHEN instr(lower(artist), ' feat.') > 0 THEN substr(artist, 1, instr(lower(artist), ' feat.') - 1)
                    WHEN instr(lower(artist), ' ft. ') > 0 THEN substr(artist, 1, instr(lower(artist), ' ft. ') - 1)
                    WHEN instr(lower(artist), ' ft.') > 0 THEN substr(artist, 1, instr(lower(artist), ' ft.') - 1)
                    WHEN instr(lower(artist), ' & ') > 0 THEN substr(artist, 1, instr(lower(artist), ' & ') - 1)
                    WHEN instr(artist, ',') > 0 THEN substr(artist, 1, instr(artist, ',') - 1)
                    WHEN instr(artist, '/') > 0 THEN substr(artist, 1, instr(artist, '/') - 1)
                    WHEN instr(artist, ';') > 0 THEN substr(artist, 1, instr(artist, ';') - 1)
                    ELSE artist
                END) as artistName,
                durationListenedMs
            FROM playback_history
            WHERE timestamp >= :startTime
        ),
        FilteredHistory AS (
            SELECT artistName, durationListenedMs
            FROM NormalizedHistory
            WHERE trim(artistName) != ''
              AND lower(trim(artistName)) NOT IN ('unknown', 'unknown artist', '<unknown>', 'various artists')
        )
        SELECT artistName
        FROM FilteredHistory
        GROUP BY artistName
        ORDER BY SUM(durationListenedMs) DESC, COUNT(*) DESC
        LIMIT 1
    """
    )
    abstract fun getTopArtist(startTime: Long = 0L): Flow<String?>

    /**
     * TOP PERFORMERS (WITH CTE OPTIMIZATION)
     * Cleans strings in a temporary view before grouping to save CPU cycles.
     * Fuels the high-density Constellation Galaxy UI.
     */
    @Query(
        """
        WITH NormalizedHistory AS (
            SELECT
                trim(CASE
                    WHEN instr(lower(artist), ' featuring ') > 0 THEN substr(artist, 1, instr(lower(artist), ' featuring ') - 1)
                    WHEN instr(lower(artist), ' feat. ') > 0 THEN substr(artist, 1, instr(lower(artist), ' feat. ') - 1)
                    WHEN instr(lower(artist), ' feat.') > 0 THEN substr(artist, 1, instr(lower(artist), ' feat.') - 1)
                    WHEN instr(lower(artist), ' ft. ') > 0 THEN substr(artist, 1, instr(lower(artist), ' ft. ') - 1)
                    WHEN instr(lower(artist), ' ft.') > 0 THEN substr(artist, 1, instr(lower(artist), ' ft.') - 1)
                    WHEN instr(lower(artist), ' & ') > 0 THEN substr(artist, 1, instr(lower(artist), ' & ') - 1)
                    WHEN instr(artist, ',') > 0 THEN substr(artist, 1, instr(artist, ',') - 1)
                    WHEN instr(artist, '/') > 0 THEN substr(artist, 1, instr(artist, '/') - 1)
                    WHEN instr(artist, ';') > 0 THEN substr(artist, 1, instr(artist, ';') - 1)
                    ELSE artist
                END) as artistName,
                durationListenedMs
            FROM playback_history
            WHERE timestamp >= :startTime
        ),
        FilteredHistory AS (
            SELECT artistName, durationListenedMs
            FROM NormalizedHistory
            WHERE trim(artistName) != ''
              AND lower(trim(artistName)) NOT IN ('unknown', 'unknown artist', '<unknown>', 'various artists')
        )
        SELECT h.artistName, COUNT(*) as playCount, COALESCE(SUM(h.durationListenedMs), 0) as totalListeningMs, ac.imageUrl as imageUrl
        FROM FilteredHistory h
        LEFT JOIN artist_cache ac ON ac.artistName = LOWER(TRIM(h.artistName))
        GROUP BY h.artistName
        ORDER BY totalListeningMs DESC, playCount DESC
        LIMIT :limit
    """
    )
    abstract fun getTopArtists(startTime: Long, limit: Int): Flow<List<ArtistStats>>

    @Query(
        """
        SELECT h.trackId, h.title, h.artist,
               COALESCE(ct.artworkUriString, MAX(h.imageUrl)) as imageUrl,
               COUNT(*) as playCount
        FROM playback_history h
        LEFT JOIN cached_tracks ct ON ct.id = h.trackId
        WHERE h.timestamp >= :startTime
        GROUP BY h.trackId
        ORDER BY playCount DESC
        LIMIT :limit
    """
    )
    abstract fun getTopTracks(startTime: Long, limit: Int): Flow<List<TrackStats>>

    /**
     * HEAVY ROTATION
     * Identifies tracks with high play density in the recent window.
     */
    @Query(
        """
        SELECT h.trackId, h.title, h.artist,
               COALESCE(ct.artworkUriString, MAX(h.imageUrl)) as imageUrl,
               COUNT(*) as playCount
        FROM playback_history h
        LEFT JOIN cached_tracks ct ON ct.id = h.trackId
        WHERE h.timestamp >= :since
        GROUP BY h.trackId
        HAVING playCount >= 2
        ORDER BY playCount DESC
        LIMIT 12
    """
    )
    abstract fun getHeavyRotation(since: Long): Flow<List<TrackStats>>

    /**
     * INDIVIDUAL ARTIST STATS
     * Fetches play count and listening time for a specific artist.
     */
    @Query(
        """
        WITH NormalizedHistory AS (
            SELECT
                trim(CASE
                    WHEN instr(lower(artist), ' featuring ') > 0 THEN substr(artist, 1, instr(lower(artist), ' featuring ') - 1)
                    WHEN instr(lower(artist), ' feat. ') > 0 THEN substr(artist, 1, instr(lower(artist), ' feat. ') - 1)
                    WHEN instr(lower(artist), ' feat.') > 0 THEN substr(artist, 1, instr(lower(artist), ' feat.') - 1)
                    WHEN instr(lower(artist), ' feat ') > 0 THEN substr(artist, 1, instr(lower(artist), ' feat ') - 1)
                    WHEN instr(lower(artist), ' ft. ') > 0 THEN substr(artist, 1, instr(lower(artist), ' ft. ') - 1)
                    WHEN instr(lower(artist), ' ft.') > 0 THEN substr(artist, 1, instr(lower(artist), ' ft.') - 1)
                    WHEN instr(lower(artist), ' ft ') > 0 THEN substr(artist, 1, instr(lower(artist), ' ft ') - 1)
                    WHEN instr(lower(artist), ' with ') > 0 THEN substr(artist, 1, instr(lower(artist), ' with ') - 1)
                    WHEN instr(lower(artist), ' vs. ') > 0 THEN substr(artist, 1, instr(lower(artist), ' vs. ') - 1)
                    WHEN instr(lower(artist), ' vs ') > 0 THEN substr(artist, 1, instr(lower(artist), ' vs ') - 1)
                    WHEN instr(lower(artist), ' x ') > 0 THEN substr(artist, 1, instr(lower(artist), ' x ') - 1)
                    WHEN instr(lower(artist), '(feat') > 0 THEN substr(artist, 1, instr(lower(artist), '(feat') - 1)
                    WHEN instr(lower(artist), '[feat') > 0 THEN substr(artist, 1, instr(lower(artist), '[feat') - 1)
                    WHEN instr(lower(artist), '(ft') > 0 THEN substr(artist, 1, instr(lower(artist), '(ft') - 1)
                    WHEN instr(lower(artist), '[ft') > 0 THEN substr(artist, 1, instr(lower(artist), '[ft') - 1)
                    WHEN instr(lower(artist), ' & ') > 0 THEN substr(artist, 1, instr(lower(artist), ' & ') - 1)
                    WHEN instr(artist, ',') > 0 THEN substr(artist, 1, instr(artist, ',') - 1)
                    WHEN instr(artist, '/') > 0 THEN substr(artist, 1, instr(artist, '/') - 1)
                    WHEN instr(artist, ';') > 0 THEN substr(artist, 1, instr(artist, ';') - 1)
                    WHEN instr(artist, '|') > 0 THEN substr(artist, 1, instr(artist, '|') - 1)
                    ELSE artist
                END) as artistName
            FROM playback_history
        )
        SELECT COUNT(*)
        FROM NormalizedHistory
        WHERE lower(trim(artistName)) = lower(trim(:artistName))
    """
    )
    abstract suspend fun getArtistPlayCount(artistName: String): Int

    @Query(
        """
        WITH NormalizedHistory AS (
            SELECT
                trim(CASE
                    WHEN instr(lower(artist), ' featuring ') > 0 THEN substr(artist, 1, instr(lower(artist), ' featuring ') - 1)
                    WHEN instr(lower(artist), ' feat. ') > 0 THEN substr(artist, 1, instr(lower(artist), ' feat. ') - 1)
                    WHEN instr(lower(artist), ' feat.') > 0 THEN substr(artist, 1, instr(lower(artist), ' feat.') - 1)
                    WHEN instr(lower(artist), ' feat ') > 0 THEN substr(artist, 1, instr(lower(artist), ' feat ') - 1)
                    WHEN instr(lower(artist), ' ft. ') > 0 THEN substr(artist, 1, instr(lower(artist), ' ft. ') - 1)
                    WHEN instr(lower(artist), ' ft.') > 0 THEN substr(artist, 1, instr(lower(artist), ' ft.') - 1)
                    WHEN instr(lower(artist), ' ft ') > 0 THEN substr(artist, 1, instr(lower(artist), ' ft ') - 1)
                    WHEN instr(lower(artist), ' with ') > 0 THEN substr(artist, 1, instr(lower(artist), ' with ') - 1)
                    WHEN instr(lower(artist), ' vs. ') > 0 THEN substr(artist, 1, instr(lower(artist), ' vs. ') - 1)
                    WHEN instr(lower(artist), ' vs ') > 0 THEN substr(artist, 1, instr(lower(artist), ' vs ') - 1)
                    WHEN instr(lower(artist), ' x ') > 0 THEN substr(artist, 1, instr(lower(artist), ' x ') - 1)
                    WHEN instr(lower(artist), '(feat') > 0 THEN substr(artist, 1, instr(lower(artist), '(feat') - 1)
                    WHEN instr(lower(artist), '[feat') > 0 THEN substr(artist, 1, instr(lower(artist), '[feat') - 1)
                    WHEN instr(lower(artist), '(ft') > 0 THEN substr(artist, 1, instr(lower(artist), '(ft') - 1)
                    WHEN instr(lower(artist), '[ft') > 0 THEN substr(artist, 1, instr(lower(artist), '[ft') - 1)
                    WHEN instr(lower(artist), ' & ') > 0 THEN substr(artist, 1, instr(lower(artist), ' & ') - 1)
                    WHEN instr(artist, ',') > 0 THEN substr(artist, 1, instr(artist, ',') - 1)
                    WHEN instr(artist, '/') > 0 THEN substr(artist, 1, instr(artist, '/') - 1)
                    WHEN instr(artist, ';') > 0 THEN substr(artist, 1, instr(artist, ';') - 1)
                    WHEN instr(artist, '|') > 0 THEN substr(artist, 1, instr(artist, '|') - 1)
                    ELSE artist
                END) as artistName,
                durationListenedMs
            FROM playback_history
        )
        SELECT CAST(COALESCE(SUM(durationListenedMs), 0) / 60000 AS INTEGER)
        FROM NormalizedHistory
        WHERE lower(trim(artistName)) = lower(trim(:artistName))
    """
    )
    abstract suspend fun getArtistMinutesListened(artistName: String): Int

    @Query(
        """
        WITH NormalizedHistory AS (
            SELECT
                trim(CASE
                    WHEN instr(lower(artist), ' featuring ') > 0 THEN substr(artist, 1, instr(lower(artist), ' featuring ') - 1)
                    WHEN instr(lower(artist), ' feat. ') > 0 THEN substr(artist, 1, instr(lower(artist), ' feat. ') - 1)
                    WHEN instr(lower(artist), ' feat.') > 0 THEN substr(artist, 1, instr(lower(artist), ' feat.') - 1)
                    WHEN instr(lower(artist), ' feat ') > 0 THEN substr(artist, 1, instr(lower(artist), ' feat ') - 1)
                    WHEN instr(lower(artist), ' ft. ') > 0 THEN substr(artist, 1, instr(lower(artist), ' ft. ') - 1)
                    WHEN instr(lower(artist), ' ft.') > 0 THEN substr(artist, 1, instr(lower(artist), ' ft.') - 1)
                    WHEN instr(lower(artist), ' ft ') > 0 THEN substr(artist, 1, instr(lower(artist), ' ft ') - 1)
                    WHEN instr(lower(artist), ' with ') > 0 THEN substr(artist, 1, instr(lower(artist), ' with ') - 1)
                    WHEN instr(lower(artist), ' vs. ') > 0 THEN substr(artist, 1, instr(lower(artist), ' vs. ') - 1)
                    WHEN instr(lower(artist), ' vs ') > 0 THEN substr(artist, 1, instr(lower(artist), ' vs ') - 1)
                    WHEN instr(lower(artist), ' x ') > 0 THEN substr(artist, 1, instr(lower(artist), ' x ') - 1)
                    WHEN instr(lower(artist), '(feat') > 0 THEN substr(artist, 1, instr(lower(artist), '(feat') - 1)
                    WHEN instr(lower(artist), '[feat') > 0 THEN substr(artist, 1, instr(lower(artist), '[feat') - 1)
                    WHEN instr(lower(artist), '(ft') > 0 THEN substr(artist, 1, instr(lower(artist), '(ft') - 1)
                    WHEN instr(lower(artist), '[ft') > 0 THEN substr(artist, 1, instr(lower(artist), '[ft') - 1)
                    WHEN instr(lower(artist), ' & ') > 0 THEN substr(artist, 1, instr(lower(artist), ' & ') - 1)
                    WHEN instr(artist, ',') > 0 THEN substr(artist, 1, instr(artist, ',') - 1)
                    WHEN instr(artist, '/') > 0 THEN substr(artist, 1, instr(artist, '/') - 1)
                    WHEN instr(artist, ';') > 0 THEN substr(artist, 1, instr(artist, ';') - 1)
                    WHEN instr(artist, '|') > 0 THEN substr(artist, 1, instr(artist, '|') - 1)
                    ELSE artist
                END) as artistName,
                durationListenedMs
            FROM playback_history
        )
        SELECT
            h.artistName as artistName,
            COUNT(*) as playCount,
            COALESCE(SUM(h.durationListenedMs), 0) as totalListeningMs,
            ac.imageUrl as imageUrl
        FROM NormalizedHistory h
        LEFT JOIN artist_cache ac ON ac.artistName = lower(trim(h.artistName))
        WHERE lower(trim(h.artistName)) = lower(trim(:artistName))
        GROUP BY h.artistName
        LIMIT 1
    """
    )
    abstract fun observeArtistStats(artistName: String): Flow<ArtistStats?>

    // ==========================================
    // --- 2. THE METADATA SIGN (Artist Cache) ---
    // ==========================================

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertArtistCache(artist: ArtistCacheEntity): Long

    @Query("SELECT * FROM artist_cache")
    abstract fun getAllArtistCache(): Flow<List<ArtistCacheEntity>>

    @Query("SELECT * FROM artist_cache WHERE artistName = :name LIMIT 1")
    abstract fun getArtistCache(name: String): Flow<ArtistCacheEntity?>

    @Query("SELECT * FROM artist_cache WHERE artistName = :name LIMIT 1")
    abstract suspend fun getArtistCacheSync(name: String): ArtistCacheEntity?

    @Query("DELETE FROM artist_cache")
    abstract suspend fun clearArtistCache(): Int

    // ==========================================
    // --- 3. THE VAULT (Track Caching) ---
    // ==========================================



    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertCachedTracks(tracks: List<CachedTrackEntity>): List<Long>

    @Query("UPDATE cached_tracks SET isLiked = :isLiked WHERE id = :trackId")
    abstract suspend fun updateTrackLikeStatus(trackId: String, isLiked: Boolean): Int

    @Query("SELECT isLiked FROM cached_tracks WHERE id = :trackId LIMIT 1")
    abstract fun observeTrackLikeStatus(trackId: String): Flow<Boolean?>

    @Query("SELECT isLiked FROM cached_tracks WHERE id = :trackId LIMIT 1")
    abstract suspend fun getTrackLikeStatus(trackId: String): Boolean?

    @Query("UPDATE cached_tracks SET artworkUriString = :newUri, artworkLookupFailedAt = 0, artworkLookupAttempts = 0 WHERE id = :trackId")
    abstract suspend fun updateTrackArtworkUri(trackId: String, newUri: String): Int

    @Query("UPDATE cached_tracks SET artworkLookupFailedAt = :failedAt, artworkLookupAttempts = :attempts WHERE id = :trackId")
    abstract suspend fun updateArtworkLookupFailed(trackId: String, failedAt: Long, attempts: Int): Int

    @Query("UPDATE cached_tracks SET hasEmbeddedArtwork = :hasEmbedded WHERE id = :trackId")
    abstract suspend fun updateHasEmbeddedArtwork(trackId: String, hasEmbedded: Boolean): Int

    @Query(
        """
        UPDATE cached_tracks
        SET title = :title,
            artist = :artist,
            album = :album,
            trackNumber = :trackNumber,
            year = :year,
            dateModified = :dateModified,
            hasEmbeddedArtwork = :hasEmbeddedArtwork
        WHERE id = :trackId
        """
    )
    abstract suspend fun updateTrackMetadata(
        trackId: String,
        title: String,
        artist: String,
        album: String,
        trackNumber: Int,
        year: String?,
        dateModified: Long,
        hasEmbeddedArtwork: Boolean
    ): Int

    @Query("SELECT * FROM cached_tracks WHERE id = :id LIMIT 1")
    abstract suspend fun getCachedTrackById(id: String): CachedTrackEntity?

    @Query(
        """
        SELECT h.trackId, h.title, h.artist,
               COALESCE(ct.artworkUriString, MAX(h.imageUrl)) as imageUrl,
               COUNT(*) as playCount
        FROM playback_history h
        LEFT JOIN cached_tracks ct ON ct.id = h.trackId
        GROUP BY h.trackId
        ORDER BY playCount DESC
    """
    )
    abstract fun getAllTracksStats(): Flow<List<TrackStats>>


    // ==========================================
    // --- 3. THE VAULT (Track Caching) ---
    // ==========================================

    @Query("SELECT * FROM cached_tracks ORDER BY title ASC")
    abstract fun getCachedTracks(): Flow<List<CachedTrackEntity>>

    @Query(
        """
        WITH artist_tracks AS (
            SELECT
                trim(CASE
                    WHEN instr(lower(artist), ' featuring ') > 0 THEN substr(artist, 1, instr(lower(artist), ' featuring ') - 1)
                    WHEN instr(lower(artist), ' feat. ') > 0 THEN substr(artist, 1, instr(lower(artist), ' feat. ') - 1)
                    WHEN instr(lower(artist), ' feat.') > 0 THEN substr(artist, 1, instr(lower(artist), ' feat.') - 1)
                    WHEN instr(lower(artist), ' ft. ') > 0 THEN substr(artist, 1, instr(lower(artist), ' ft. ') - 1)
                    WHEN instr(lower(artist), ' ft.') > 0 THEN substr(artist, 1, instr(lower(artist), ' ft.') - 1)
                    WHEN instr(lower(artist), ' & ') > 0 THEN substr(artist, 1, instr(lower(artist), ' & ') - 1)
                    WHEN instr(artist, ',') > 0 THEN substr(artist, 1, instr(artist, ',') - 1)
                    WHEN instr(artist, '/') > 0 THEN substr(artist, 1, instr(artist, '/') - 1)
                    WHEN instr(artist, ';') > 0 THEN substr(artist, 1, instr(artist, ';') - 1)
                    WHEN instr(artist, '|') > 0 THEN substr(artist, 1, instr(artist, '|') - 1)
                    ELSE artist
                END) AS name,
                album
            FROM cached_tracks
        ),
        grouped_artists AS (
            SELECT
                MIN(name) AS name,
                COUNT(*) AS trackCount,
                COUNT(DISTINCT lower(trim(album))) AS albumCount
            FROM artist_tracks
            WHERE name != ''
            GROUP BY lower(name)
        )
        SELECT
            grouped_artists.name AS name,
            grouped_artists.trackCount AS trackCount,
            grouped_artists.albumCount AS albumCount,
            artist_cache.genres AS genres,
            artist_cache.bio AS bio,
            (
                SELECT cached_tracks.artworkUriString
                FROM cached_tracks
                WHERE lower(trim(cached_tracks.artist)) = lower(trim(grouped_artists.name))
                    OR lower(trim(cached_tracks.artist)) LIKE lower(trim(grouped_artists.name)) || ' %'
                    OR lower(trim(cached_tracks.artist)) LIKE lower(trim(grouped_artists.name)) || ',%'
                ORDER BY cached_tracks.dateAdded DESC
                LIMIT 1
            ) AS imageUrl
        FROM grouped_artists
        LEFT JOIN artist_cache ON artist_cache.artistName = lower(trim(grouped_artists.name))
        WHERE :query = ''
            OR instr(lower(grouped_artists.name), lower(:query)) > 0
            OR instr(lower(coalesce(artist_cache.genres, '')), lower(:query)) > 0
        ORDER BY lower(grouped_artists.name)
        LIMIT :limit OFFSET :offset
        """
    )
    abstract fun getArtistPage(query: String, limit: Int, offset: Int): Flow<List<ArtistSummary>>

    @Query(
        """
        WITH filtered_history AS (
            SELECT trackId, timestamp
            FROM playback_history
            WHERE timestamp >= :sinceMillis
              AND (
                (:segment = 'MORNING' AND CAST(strftime('%H', timestamp / 1000, 'unixepoch', 'localtime') AS INTEGER) BETWEEN 5 AND 11)
                OR (:segment = 'AFTERNOON' AND CAST(strftime('%H', timestamp / 1000, 'unixepoch', 'localtime') AS INTEGER) BETWEEN 12 AND 16)
                OR (:segment = 'EVENING' AND CAST(strftime('%H', timestamp / 1000, 'unixepoch', 'localtime') AS INTEGER) BETWEEN 17 AND 21)
                OR (:segment = 'NIGHT' AND (CAST(strftime('%H', timestamp / 1000, 'unixepoch', 'localtime') AS INTEGER) >= 22
                    OR CAST(strftime('%H', timestamp / 1000, 'unixepoch', 'localtime') AS INTEGER) <= 4))
              )
        ),
        ranked AS (
            SELECT
                trackId,
                COUNT(*) AS playCount,
                MAX(timestamp) AS lastPlayed
            FROM filtered_history
            GROUP BY trackId
        )
        SELECT c.*
        FROM cached_tracks c
        LEFT JOIN ranked r ON r.trackId = c.id
        ORDER BY COALESCE(r.playCount, 0) DESC, COALESCE(r.lastPlayed, 0) DESC, c.dateAdded DESC
        LIMIT :limit
    """
    )
    abstract fun getNeonDaylistTracks(
        segment: String,
        sinceMillis: Long,
        limit: Int
    ): Flow<List<CachedTrackEntity>>

    @Query(
        """
        WITH top_artists AS (
            SELECT LOWER(TRIM(artist)) AS artistName
            FROM playback_history
            WHERE timestamp >= :sinceMillis
            GROUP BY LOWER(TRIM(artist))
            ORDER BY COUNT(*) DESC
            LIMIT 3
        ),
        never_played AS (
            SELECT
                c.id,
                c.title,
                c.artist,
                c.album,
                c.uriString,
                c.artworkUriString,
                c.durationMs,
                c.mimeType,
                c.bitrate,
                c.sampleRate,
                c.trackNumber,
                c.year,
                c.dateAdded,
                c.isLiked,
                c.path,
                c.replayGainTrackDb,
                c.replayGainAlbumDb,
                c.replayGainTrackPeak,
                c.replayGainAlbumPeak,
                c.dateModified,
                c.artworkLookupFailedAt,
                c.artworkLookupAttempts,
                c.hasEmbeddedArtwork,
                c.albumArtist,
                CASE
                    WHEN LOWER(TRIM(c.artist)) IN (SELECT artistName FROM top_artists) THEN 0
                    ELSE 1
                END AS priority
            FROM cached_tracks c
            WHERE c.id NOT IN (SELECT DISTINCT trackId FROM playback_history)
        )
        SELECT
            id,
            title,
            artist,
            album,
            uriString,
            artworkUriString,
            durationMs,
            mimeType,
            bitrate,
            sampleRate,
            trackNumber,
            year,
            dateAdded,
            isLiked,
            path,
            replayGainTrackDb,
            replayGainAlbumDb,
            replayGainTrackPeak,
            replayGainAlbumPeak,
            dateModified,
            artworkLookupFailedAt,
            artworkLookupAttempts,
            hasEmbeddedArtwork,
            albumArtist
        FROM never_played
        ORDER BY priority ASC, dateAdded DESC
        LIMIT :limit
    """
    )
    abstract fun getVaultDiscoveryTracks(
        sinceMillis: Long,
        limit: Int
    ): Flow<List<CachedTrackEntity>>

    @Query("SELECT * FROM cached_tracks ORDER BY title ASC")
    abstract suspend fun getCachedTracksSync(): List<CachedTrackEntity>

    /**
     * The cheap identity read used to diff a fresh MediaStore scan against the cache
     * (issue #49). Only `(id, dateModified)` is projected - never the full row - so a
     * cold-start diff against a large library doesn't materialize every field of every track.
     */
    @Query("SELECT id, dateModified FROM cached_tracks")
    abstract suspend fun getCachedTrackFingerprints(): List<TrackFingerprint>

    @Query("SELECT id FROM cached_tracks")
    abstract suspend fun getCachedTrackIdsSync(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun internalInsertCachedTracks(tracks: List<CachedTrackEntity>): List<Long>

    @Query("DELETE FROM cached_tracks WHERE id IN (:ids)")
    abstract suspend fun internalDeleteCachedTracksByIds(ids: List<String>): Int

    /**
     * THE DELTA RECONCILIATION TRANSACTION (issue #49)
     * Replaces the old "wipe the whole table and reinsert everything" reconciliation.
     * Only the rows that are actually new or changed are written, and only the rows that
     * genuinely disappeared from the scan are removed - every unaffected row is left untouched.
     */
    @Transaction
    open suspend fun applyCachedTracksDelta(upserts: List<CachedTrackEntity>, removedIds: List<String>) {
        if (removedIds.isNotEmpty()) {
            internalDeleteCachedTracksByIds(removedIds)
        }
        if (upserts.isNotEmpty()) {
            internalInsertCachedTracks(upserts)
        }
    }

    // ==========================================
    // --- 5. GRIMOIRE MANAGEMENT (Playlists) ---
    // ==========================================

    /**
     * 🔥 THE VISIBILITY FIX: The Missing Retrieval Query
     * You need this in your main DAO to feed the Home/Library screens.
     * Note the 'AS id' to match your Playlist data class.
     */


    @Transaction
    open suspend fun savePlaylistOrder(playlistId: Long, trackIds: List<String>) {
        // Prevent operations on the ghost -1 ID
        if (playlistId <= 0) return

        trackIds.forEachIndexed { index, trackId ->
            updatePlaylistTrackPosition(playlistId, trackId, index)
        }
    }



    // ==========================================
    // --- 4. CONTENT CACHES (Lyrics & Waveforms) ---
    // ==========================================

    @Query("SELECT * FROM lyrics_cache WHERE trackId = :trackId")
    abstract suspend fun getLyricsCache(trackId: String): LyricsCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertLyricsCache(lyrics: LyricsCacheEntity): Long

    @Query("SELECT * FROM waveform_cache WHERE trackId = :trackId LIMIT 1")
    abstract suspend fun getWaveformCache(trackId: String): WaveformCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertWaveformCache(waveform: WaveformCacheEntity)

    @Query("SELECT COUNT(*) FROM waveform_cache")
    abstract suspend fun getWaveformCacheCount(): Int

    @Query("DELETE FROM waveform_cache")
    abstract suspend fun clearWaveformCache(): Int

    @Query("SELECT COUNT(*) FROM artist_cache")
    abstract suspend fun getArtistCacheCount(): Int

    // --- THE VAULT (Track Caching) ---

    @Query("DELETE FROM cached_tracks")
    abstract suspend fun clearTrackCache(): Int

    // ==========================================
    // --- 5. GRIMOIRE MANAGEMENT (Playlists) ---
    // ==========================================




    @Query("DELETE FROM playlists WHERE playlistId = :playlistId")
    abstract suspend fun deletePlaylist(playlistId: Long): Int


    @Query("UPDATE playlists SET name = :newName WHERE playlistId = :playlistId")
    abstract suspend fun renamePlaylist(playlistId: Long, newName: String): Int

    @Query("UPDATE playlists SET artworkUri = :artworkUri WHERE playlistId = :playlistId")
    abstract suspend fun updatePlaylistArtwork(playlistId: Long, artworkUri: String): Int

    @Query("DELETE FROM playlist_track_cross_ref WHERE playlistId = :playlistId AND trackId = :trackId")
    abstract suspend fun removeTrackFromPlaylist(playlistId: Long, trackId: String): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertPlaylistTrackCrossRefs(crossRefs: List<PlaylistTrackCrossRef>): List<Long>

    @Query("UPDATE playlist_track_cross_ref SET position = :position WHERE playlistId = :playlistId AND trackId = :trackId")
    abstract suspend fun updatePlaylistTrackPosition(
        playlistId: Long,
        trackId: String,
        position: Int
    ): Int

    // ==========================================
    // --- 6. SYSTEM MAINTENANCE ---
    // ==========================================

    /**
     * PRUNING RITUAL
     * Prevents the history table from bloating. Deletes everything outside the last 5,000 entries.
     */
    @Query(
        """
        DELETE FROM playback_history
        WHERE id NOT IN (
            SELECT id FROM playback_history
            ORDER BY timestamp DESC
            LIMIT 5000
        )
    """
    )
    abstract suspend fun pruneExcessiveHistory(): Int

    @Query("DELETE FROM playback_history WHERE timestamp <= :cutoffTime")
    abstract suspend fun purgeHistoryBefore(cutoffTime: Long): Int

    @Query(
        """
        SELECT artworkUriString FROM cached_tracks
        WHERE artist = :artistName
        AND artworkUriString IS NOT NULL
        AND artworkUriString != ''
        LIMIT 1
    """
    )
    abstract suspend fun getLocalArtworkForArtist(artistName: String): String?


    // ==========================================
    // --- 4. CONTENT CACHES (Lyrics & Waveforms) ---
    // ==========================================


    // 🔥 THE FIX: Restoring the Lyric Maintenance Rituals
    @Query("UPDATE lyrics_cache SET lastAccessed = :timestamp WHERE trackId = :trackId")
    abstract suspend fun updateLyricsAccessTime(
        trackId: String,
        timestamp: Long = System.currentTimeMillis()
    ): Int

    @Query(
        """
        DELETE FROM lyrics_cache
        WHERE trackId NOT IN (
            SELECT trackId FROM lyrics_cache
            ORDER BY lastAccessed DESC
            LIMIT 2000
        )
    """
    )
    abstract suspend fun enforceLyricsCacheLimit(): Int

    @Query(
        """
        SELECT * FROM cached_tracks
        WHERE id NOT IN (SELECT trackId FROM lyrics_cache)
        ORDER BY dateAdded DESC
        LIMIT :limit
        """
    )
    abstract suspend fun getTracksWithoutLyricsCache(limit: Int): List<CachedTrackEntity>

    @Query("SELECT COUNT(*) FROM lyrics_cache")
    abstract suspend fun getLyricsCacheCount(): Int

    @Query("DELETE FROM lyrics_cache")
    abstract suspend fun clearAllLyrics(): Int

}
