package com.tigerplayer.engine

import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.tigerplayer.data.local.SettingsDataStore
import com.tigerplayer.data.model.AudioTagData
import com.tigerplayer.data.model.AudioTrack
import com.tigerplayer.data.model.BatchTagEditRequest
import com.tigerplayer.data.model.Lyrics
import com.tigerplayer.data.model.TagWriteResult
import com.tigerplayer.data.repository.ArtistDetails
import com.tigerplayer.data.repository.AudioRepository
import com.tigerplayer.data.repository.DeezerRepository
import com.tigerplayer.data.repository.LyricsRepository
import com.tigerplayer.data.repository.MediaDataRepository
import com.tigerplayer.data.source.LocalTagDataSource
import com.tigerplayer.utils.ArtistUtils
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import javax.inject.Inject
import androidx.core.net.toUri
import com.tigerplayer.data.local.dao.TigerDao
import com.tigerplayer.data.local.entity.toAudioTrack
import com.tigerplayer.di.IoDispatcher
import javax.inject.Singleton
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.times
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

internal const val ARTIST_PRESEED_CONCURRENCY = 3
private val ARTIST_PRESEED_TIMEOUT = 5.seconds
private val ARTIST_DETAILS_TIMEOUT = 8.seconds
private val ARTIST_PRESEED_STAGGER = 150.milliseconds

private const val TAG = "MetadataEngine"

/**
 * Manages fetching, caching, and observing artist metadata, album artwork, lyrics,
 * and profile pre-seeding for tracks and artists.
 *
 * `@Singleton` ensures artist cache observation and metadata requests share a consistent state.
 */
@Singleton
class MetadataEngine @Inject constructor(
    private val mediaDataRepository: MediaDataRepository,
    private val lyricsRepository: LyricsRepository,
    private val tigerDao: TigerDao,
    private val audioRepository: AudioRepository,
    private val localTagDataSource: LocalTagDataSource,
    private val settingsDataStore: SettingsDataStore,
    private val deezerRepository: DeezerRepository,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private var autoDownloadJob: Job? = null
    @Volatile private var autoDownloadLyricsEnabled = false
    @Volatile private var isAppInForeground = true

    private val processLifecycleObserver = object : DefaultLifecycleObserver {
        override fun onStart(owner: LifecycleOwner) {
            isAppInForeground = true
            updateAutoDownloadCrawlerState()
        }

        override fun onStop(owner: LifecycleOwner) {
            isAppInForeground = false
            updateAutoDownloadCrawlerState()
        }
    }

    private val _editedTracksFlow = MutableSharedFlow<List<AudioTrack>>(extraBufferCapacity = 4)
    val editedTracksFlow: SharedFlow<List<AudioTrack>> = _editedTracksFlow.asSharedFlow()

    init {
        try {
            val mainLooper = Looper.getMainLooper()
            if (mainLooper != null && Looper.myLooper() == mainLooper) {
                ProcessLifecycleOwner.get().lifecycle.addObserver(processLifecycleObserver)
            } else if (mainLooper != null) {
                Handler(mainLooper).post {
                    runCatching {
                        ProcessLifecycleOwner.get().lifecycle.addObserver(processLifecycleObserver)
                    }
                }
            }
        } catch (_: Exception) {
            // JVM unit test fallback where ProcessLifecycleOwner is not initialized
        }
        scope.launch {
            settingsDataStore.settingsFlow
                .map { it.autoDownloadLyrics }
                .distinctUntilChanged()
                .collect { enabled ->
                    autoDownloadLyricsEnabled = enabled
                    updateAutoDownloadCrawlerState()
                }
        }
    }

    private fun updateAutoDownloadCrawlerState() {
        if (autoDownloadLyricsEnabled && isAppInForeground) {
            startAutoDownloadCrawler()
        } else {
            autoDownloadJob?.cancel()
            autoDownloadJob = null
        }
    }

    private fun startAutoDownloadCrawler() {
        autoDownloadJob?.cancel()
        autoDownloadJob = scope.launch {
            while (isActive) {
                val processed = crawlMissingLyricsBatch(limit = 20)
                if (processed == 0) {
                    delay(15.minutes)
                }
            }
        }
    }

    /**
     * Crawls and downloads lyrics for a batch of local tracks lacking cached lyrics.
     * Respects rate limiting (1 sec per track) and caches both successful and negative lookups.
     * Returns the number of tracks processed.
     */
    suspend fun crawlMissingLyricsBatch(limit: Int = 20): Int {
        val batch = try {
            tigerDao.getTracksWithoutLyricsCache(limit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w(TAG, "Failed to query tracks without lyrics: ${e.message}")
            emptyList()
        }

        if (batch.isEmpty()) return 0

        for (entity in batch) {
            val track = entity.toAudioTrack()
            try {
                lyricsRepository.getLyrics(track).take(1).collect()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Auto-download lyrics failed for track ${track.id}: ${e.message}")
            }
            delay(1000.milliseconds)
        }
        return batch.size
    }

    /** Reactive state flow mapping normalized artist names to their cached [ArtistDetails] from Room. */
    val artistDetails: StateFlow<Map<String, ArtistDetails>> = tigerDao.getAllArtistCache()
        .map { list ->
            list.associate { entity ->
                entity.artistName to ArtistDetails(
                    name = entity.artistName,
                    imageUrl = entity.imageUrl,
                    bio = entity.bio,
                    genres = entity.genres?.split(",")?.filter { it.isNotBlank() } ?: emptyList()
                )
            }
        }
        .stateIn(scope, SharingStarted.Eagerly, emptyMap())

    private val _currentLyrics = MutableStateFlow<Lyrics>(Lyrics.None)
    /** Observable state flow representing the lyrics of the currently playing track. */
    val currentLyrics: StateFlow<Lyrics> = _currentLyrics.asStateFlow()

    private val _currentArtistImageUrl = MutableStateFlow<String?>(null)
    /** Observable state flow representing the artist image URL for the currently playing track. */
    val currentArtistImageUrl: StateFlow<String?> = _currentArtistImageUrl.asStateFlow()

    /**
     * Observes detailed artist profile data including local play counts and listening share percentage.
     */
    fun observeArtistProfile(artistName: String): Flow<ArtistDetails?> {
        val normalizedName = ArtistUtils.getBaseArtist(artistName).trim()
        val normalizedKey = normalizedName.lowercase()

        return combine(
            artistDetails.map { it[normalizedKey] },
            tigerDao.observeArtistStats(normalizedName),
            tigerDao.getTotalListeningTimeMs(0L)
        ) { cachedProfile, stats, lifetimeListeningMs ->
            if (cachedProfile == null && stats == null) {
                return@combine null
            }

            val artistListeningMs = (stats?.totalListeningMs ?: 0L).coerceAtLeast(0L)
            val minutesListened = (artistListeningMs / 60_000L).toInt()
            val listeningSharePercent = if (artistListeningMs > 0L && lifetimeListeningMs > 0L) {
                ((artistListeningMs.toFloat() / lifetimeListeningMs.toFloat()) * 100f).coerceIn(0f, 100f)
            } else {
                0f
            }

            ArtistDetails(
                name = cachedProfile?.name ?: stats?.artistName ?: normalizedName,
                imageUrl = cachedProfile?.imageUrl ?: stats?.imageUrl,
                bio = cachedProfile?.bio,
                genres = cachedProfile?.genres ?: emptyList(),
                localPlayCount = stats?.playCount ?: 0,
                minutesListened = minutesListened,
                listeningSharePercent = listeningSharePercent
            )
        }.distinctUntilChanged()
    }

    /** Clears active track metadata (lyrics and artist image URL). */
    fun clearTrackMetadata() {
        _currentLyrics.value = Lyrics.None
        _currentArtistImageUrl.value = null
    }

    /** Fetches and populates metadata (artist image and lyrics) for the given [track]. */
    @OptIn(FlowPreview::class)
    suspend fun fetchTrackMetadata(track: AudioTrack) {
        coroutineScope {
            launch {
                mediaDataRepository.getArtistDetails(track.artist)
                    .filter { it.imageUrl != null }
                    .take(1)
                    .timeout(3000.milliseconds)
                    .catch {
                        try {
                            emit(mediaDataRepository.getArtistDetails(track.artist).first())
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) { /* Silent fail */ }
                    }
                    .collect { details ->
                        _currentArtistImageUrl.value = details.imageUrl
                    }
            }

            launch {
                lyricsRepository.getLyrics(track).take(1).collect { lyrics ->
                    _currentLyrics.value = lyrics
                }
            }
        }
    }

    /** Fetches an artist profile by name. */
    suspend fun fetchArtistProfile(artistName: String) {
        mediaDataRepository.getArtistDetails(artistName).take(2).collect()
    }

    /** Returns artist details backed by the Room SSOT cache, or null if unavailable within timeout. */
    suspend fun getArtistDetails(artistName: String): ArtistDetails? {
        return withTimeoutOrNull(ARTIST_DETAILS_TIMEOUT) {
            mediaDataRepository.getArtistDetails(artistName).firstOrNull()
        }
    }

    /** Non-destructively refreshes artist profiles for the specified list of artist names. */
    @OptIn(FlowPreview::class)
    suspend fun forceRefreshArtistProfiles(artistNames: List<String>) {
        val normalizedNames = artistNames
            .map { ArtistUtils.getBaseArtist(it).trim() }
            .filter { it.isNotBlank() }
            .distinct()

        if (normalizedNames.isEmpty()) return

        coroutineScope {
            normalizedNames.forEach { name ->
                launch {
                    mediaDataRepository.getArtistDetails(name)
                        .filter { it.imageUrl != null }
                        .take(1)
                        .timeout(4000.milliseconds)
                        .catch {
                            try {
                                emit(mediaDataRepository.getArtistDetails(name).first())
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) { /* Silent fail */ }
                        }
                        .collect()
                }
            }
        }
    }

    /**
     * Resolves artwork for a track by checking:
     * 1. Embedded artwork in the file (preferred over a network round-trip)
     * 2. User setting (fetch high-resolution artwork online)
     * 3. Negative cache: queried at most once per N days with exponential backoff on repeated misses
     *
     * If all preconditions pass, queries Spotify for high-resolution artwork and updates Room cache on hit,
     * or records the negative cache failure on miss.
     */
    suspend fun resolveTrackArtwork(track: AudioTrack): Uri? {
        if (!track.isLocal) return null
        val artworkUriStr = track.artworkUri.toString()
        if (artworkUriStr.startsWith("http://") || artworkUriStr.startsWith("https://")) {
            return null
        }

        // 1. Embedded art preferred over a network round-trip
        if (audioRepository.hasEmbeddedArtwork(track)) {
            return null
        }

        // 2. Setting to disable online artwork fetching entirely
        val isOnlineArtworkEnabled = settingsDataStore.settingsFlow.first().fetchOnlineArtwork
        if (!isOnlineArtworkEnabled) {
            return null
        }

        // 3. Negative cache: queried at most once per N days with backoff on repeated failures
        val cachedTrack = audioRepository.getCachedTrack(track.id)
        val failedAt = cachedTrack?.artworkLookupFailedAt ?: track.artworkLookupFailedAt
        val attempts = cachedTrack?.artworkLookupAttempts ?: track.artworkLookupAttempts
        if (!shouldRetryArtworkLookup(failedAt, attempts)) {
            return null
        }

        // Attempt Spotify high-resolution lookup, falling back to zero-auth Deezer album art
        val highResUri = fetchSpotifyHighResArt(track.title, track.artist, track.album)
            ?: fetchDeezerHighResArt(track.album, track.artist)
        if (highResUri != null) {
            audioRepository.updateTrackArtworkUri(track.id, highResUri.toString())
            return highResUri
        } else {
            audioRepository.recordArtworkLookupFailure(
                trackId = track.id,
                failedAt = System.currentTimeMillis(),
                attempts = attempts + 1
            )
            return null
        }
    }

    /** Fetches high-resolution Spotify album artwork URI for a track. */
    suspend fun fetchSpotifyHighResArt(title: String, artist: String, album: String): Uri? {
        var highResUrl: String? = null
        try {
            mediaDataRepository.getHighResAlbumArt(title, artist, album).collect { url ->
                if (highResUrl == null) highResUrl = url
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("MetadataEngine", "Artwork fetch failed: ${e.message}")
        }
        return highResUrl?.toUri()
    }

    /** Fetches high-resolution Deezer album artwork URI for a track without authentication. */
    suspend fun fetchDeezerHighResArt(album: String, artist: String): Uri? {
        return try {
            deezerRepository.getAlbumArt(album, artist)?.takeIf { it.isNotBlank() }?.toUri()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("MetadataEngine", "Deezer artwork fetch failed: ${e.message}")
            null
        }
    }

    companion object {
        val DEFAULT_RETRY_INTERVAL_MS = 7.days.inWholeMilliseconds
        val MAX_RETRY_INTERVAL_MS = 30.days.inWholeMilliseconds

        /**
         * Evaluates whether an artwork lookup should be retried based on failure timestamp and attempt count.
         * Enforces a base N-day cool-off with exponential backoff on repeated misses.
         */
        fun shouldRetryArtworkLookup(
            failedAt: Long,
            attempts: Int,
            currentTimeMs: Long = System.currentTimeMillis(),
            baseIntervalMs: Long = DEFAULT_RETRY_INTERVAL_MS,
            maxIntervalMs: Long = MAX_RETRY_INTERVAL_MS
        ): Boolean {
            if (failedAt <= 0L) return true
            val shift = (attempts - 1).coerceIn(0, 10)
            val backoffMultiplier = 1L shl shift
            val backoffInterval = (baseIntervalMs * backoffMultiplier).coerceAtMost(maxIntervalMs)
            return (currentTimeMs - failedAt) >= backoffInterval
        }
    }

    /** Reads editable metadata and embedded artwork directly from a local audio file. */
    suspend fun readLocalTrackTags(track: AudioTrack): Result<AudioTagData> =
        localTagDataSource.readTags(track)

    /**
     * Writes metadata edits to one or more local audio files, triggers a targeted rescan/cache
     * sync on success, and notifies active playback observers.
     */
    suspend fun writeLocalTrackTags(
        tracks: List<AudioTrack>,
        edit: BatchTagEditRequest,
        createBackup: Boolean
    ): TagWriteResult {
        val result = localTagDataSource.writeTags(tracks, edit, createBackup)
        if (result is TagWriteResult.Success) {
            val updated = audioRepository.rescanEditedTracks(tracks, result.updatedTagsByTrackId)
            if (updated.isNotEmpty()) {
                _editedTracksFlow.tryEmit(updated)
            }
        }
        return result
    }

    /** Pre-seeds the artist cache in parallel with concurrency limiting for a list of tracks. */
    @OptIn(FlowPreview::class)
    suspend fun preSeedArtistCache(tracks: List<AudioTrack>) {
        if (tracks.isEmpty()) return
        val uniqueArtists = tracks
            .map { ArtistUtils.getBaseArtist(it.artist).trim() }
            .filter { it.isNotBlank() }
            .distinct()
        val semaphore = Semaphore(ARTIST_PRESEED_CONCURRENCY)

        coroutineScope {
            uniqueArtists.forEachIndexed { index, name ->
                launch {
                    delay((index % ARTIST_PRESEED_CONCURRENCY) * ARTIST_PRESEED_STAGGER)
                    semaphore.withPermit {
                        try {
                            withTimeout(ARTIST_PRESEED_TIMEOUT) {
                                mediaDataRepository.getArtistDetails(name)
                                    .take(1)
                                    .collect()
                            }
                        } catch (e: TimeoutCancellationException) {
                            Log.w(TAG, "Pre-seed failed: ${e.message}")
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.w(TAG, "Pre-seed failed: ${e.message}")
                        }
                    }
                }
            }
        }
    }
}
