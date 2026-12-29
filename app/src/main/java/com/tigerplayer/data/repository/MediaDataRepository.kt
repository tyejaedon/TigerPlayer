package com.tigerplayer.data.repository

import android.util.Log
import com.tigerplayer.data.local.dao.TigerDao
import com.tigerplayer.data.local.entity.ArtistCacheEntity
import com.tigerplayer.data.local.entity.PlaylistTrackCrossRef
import com.tigerplayer.data.model.AudioTrack
import com.tigerplayer.data.remote.api.LastFmApi
import com.tigerplayer.data.remote.api.SpotifyApiService
import com.tigerplayer.data.remote.model.LastFmImage
import com.tigerplayer.data.remote.model.SpotifyArtistDetail
import com.tigerplayer.data.remote.model.SpotifyTrack
import com.tigerplayer.utils.ArtistUtils
import com.tigerplayer.utils.MusicMetadataSearch.cleanSearchTerm
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

data class ArtistDetails(
    val name: String?,
    val imageUrl: String?,
    val bio: String?,
    val genres: List<String> = emptyList(),
    val localPlayCount: Int = 0,
    val minutesListened: Int = 0,
    // Local library popularity share: artist minutes / lifetime minutes * 100.
    val listeningSharePercent: Float = 0f
)

@Singleton
class MediaDataRepository @Inject constructor(
    private val tigerDao: TigerDao,
    private val spotifyApiService: SpotifyApiService,
    private val authManager: SpotifyAuthManager,
    private val lastFmApi: LastFmApi,
    private val audioRepository: AudioRepository,
    private val deezerRepository: DeezerRepository
) {

    @OptIn(ExperimentalCoroutinesApi::class)
    fun getArtistDetails(artistName: String): Flow<ArtistDetails> {
        val cleanArtist = ArtistUtils.getBaseArtist(artistName).trim()
        val cacheKey = cleanArtist.lowercase()

        if (cleanArtist.isBlank() || cleanArtist.equals("<unknown>", ignoreCase = true)) {
            return flowOf(ArtistDetails(cleanArtist, null, "Unknown entity."))
        }

        return tigerDao.getArtistCache(cacheKey).flatMapLatest { cachedData ->
            flow {
                // Gather temporal stats directly from the local records
                val localCount = tigerDao.getArtistPlayCount(cleanArtist)
                val localMinutes = tigerDao.getArtistMinutesListened(cleanArtist)
                val lifetimeMinutes = ((tigerDao.getTotalListeningTimeMs().first() ?: 0L) / 60_000L)
                    .toInt()
                    .coerceAtLeast(0)
                val listeningSharePercent = calculateListeningSharePercent(
                    artistMinutes = localMinutes,
                    lifetimeMinutes = lifetimeMinutes
                )

                if (cachedData != null) {
                    emit(ArtistDetails(
                        name = cleanArtist,
                        imageUrl = cachedData.imageUrl,
                        bio = cachedData.bio,
                        genres = cachedData.genres?.split(",")?.filter { it.isNotBlank() } ?: emptyList(),
                        localPlayCount = localCount,
                        minutesListened = localMinutes,
                        listeningSharePercent = listeningSharePercent
                    ))
                }

                // A cached image equal to the local album art is the last-resort fallback, not a
                // genuine portrait. Older builds persisted it permanently for artists with no
                // Spotify login, so treat it as stale and retry the remote sources (issue #285).
                val localArtwork = if (cachedData?.imageUrl != null) {
                    tigerDao.getLocalArtworkForArtist(cleanArtist)
                } else null
                val isAlbumArtFallback = cachedData?.imageUrl != null && cachedData.imageUrl == localArtwork

                if (cachedData == null || cachedData.imageUrl == null || isAlbumArtFallback) {
                    val freshDetails = try {
                        coroutineScope {
                            val spotifyDeferred = async {
                                val token = authManager.getValidToken()
                                if (token.isNotEmpty()) {
                                    // Request a handful of candidates (not just 1) so we can pick the
                                    // one that actually matches the requested name, rather than blindly
                                    // trusting Spotify's relevance/popularity-ranked top hit — which for
                                    // short or partial names is frequently a *different, more popular*
                                    // artist (issue: wrong artist image/bio surfacing).
                                    val response = spotifyApiService.searchArtist(
                                        token = "Bearer $token",
                                        query = cleanArtist,
                                        limit = 5
                                    )
                                    if (response.isSuccessful) {
                                        response.body()?.artists?.items.orEmpty()
                                            .firstOrNull { isSameArtist(it.name, cleanArtist) }
                                    } else null
                                } else null
                            }

                            val lastFmDeferred = async {
                                try {
                                    val response = lastFmApi.getArtistInfo(artistName = cleanArtist)
                                    if (response.isSuccessful) {
                                        // autocorrect=1 can silently substitute an unrelated artist for a
                                        // fuzzy/misspelled query. Reject the result if the name it actually
                                        // resolved to doesn't match what we asked for.
                                        response.body()?.artist
                                            ?.takeIf { isSameArtist(it.name, cleanArtist) }
                                    } else null
                                } catch (e: Exception) {
                                    if (e is CancellationException) throw e
                                    null
                                }
                            }

                            val deezerDeferred = async {
                                try {
                                    deezerRepository.findArtistInfo(cleanArtist)
                                        ?.takeIf { isSameArtist(it.name, cleanArtist) }
                                } catch (e: Exception) {
                                    if (e is CancellationException) throw e
                                    null
                                }
                            }

                            val spotifyDetail = spotifyDeferred.await()
                            val lastFmArtist = lastFmDeferred.await()
                            val deezerArtist = deezerDeferred.await()

                            if (spotifyDetail != null || lastFmArtist != null || deezerArtist != null) {
                                var imageUrl = spotifyDetail?.images?.firstOrNull()?.url
                                if (imageUrl.isNullOrBlank()) imageUrl = deezerArtist?.imageUrl
                                if (imageUrl.isNullOrBlank()) imageUrl = lastFmArtist?.image?.getBestImage()
                                if (isAlbumArtFallback && (imageUrl.isNullOrBlank() || imageUrl == localArtwork)) {
                                    // Still no genuine portrait. Rewriting the identical fallback row
                                    // would re-trigger the Room flow and loop back into this fetch.
                                    return@coroutineScope null
                                }
                                if (imageUrl.isNullOrBlank()) imageUrl = tigerDao.getLocalArtworkForArtist(cleanArtist)

                                val genreList = spotifyDetail?.genres?.takeIf { it.isNotEmpty() }
                                    ?: lastFmArtist?.tags?.tag?.mapNotNull { it.name }
                                    ?: emptyList()

                                val finalBio = lastFmArtist?.bio?.summary?.let {
                                    if (it.isNotBlank()) it.substringBefore("<a href").trim() else null
                                } ?: spotifyDetail?.let { buildSyntheticBio(it) } ?: "No records found."

                                val details = ArtistDetails(
                                    name = spotifyDetail?.name ?: deezerArtist?.name ?: lastFmArtist?.name ?: cleanArtist,
                                    imageUrl = imageUrl,
                                    bio = finalBio,
                                    genres = genreList,
                                    localPlayCount = localCount,
                                    minutesListened = localMinutes,
                                    listeningSharePercent = listeningSharePercent
                                )

                                tigerDao.insertArtistCache(
                                    ArtistCacheEntity(
                                        artistName = cacheKey,
                                        imageUrl = imageUrl,
                                        bio = finalBio,
                                        genres = genreList.joinToString(",")
                                    )
                                )
                                details
                            } else if (cachedData == null) {
                                val voidBio = "Lore not found in the grand archives."
                                tigerDao.insertArtistCache(
                                    ArtistCacheEntity(
                                        artistName = cacheKey,
                                        imageUrl = null,
                                        bio = voidBio,
                                        genres = ""
                                    )
                                )
                                ArtistDetails(
                                    name = cleanArtist,
                                    imageUrl = null,
                                    bio = voidBio,
                                    localPlayCount = localCount,
                                    minutesListened = localMinutes,
                                    listeningSharePercent = listeningSharePercent
                                )
                            } else null
                        }
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        null
                    }
                    freshDetails?.let { emit(it) }
                }
            }
        }.distinctUntilChanged().flowOn(Dispatchers.IO)
    }

    private fun calculateListeningSharePercent(artistMinutes: Int, lifetimeMinutes: Int): Float {
        if (artistMinutes <= 0 || lifetimeMinutes <= 0) return 0f
        return ((artistMinutes.toFloat() / lifetimeMinutes.toFloat()) * 100f)
            .coerceIn(0f, 100f)
    }

    /**
     * Identity guard for the Dual-Oracle fetch: both Spotify's fuzzy search and Last.fm's
     * autocorrect can resolve a query to a *different* artist entirely. Comparing raw strings
     * with `equals(ignoreCase = true)` is too strict (accents, punctuation), so both names are
     * normalized to bare lowercase alphanumerics before comparing. This is the guard that
     * prevents one artist's image/bio from being cached under a different artist's key.
     */
    private fun isSameArtist(candidateName: String?, requestedName: String): Boolean {
        val normalizedCandidate = normalizeArtistNameForComparison(candidateName)
        val normalizedRequested = normalizeArtistNameForComparison(requestedName)
        return normalizedCandidate.isNotEmpty() && normalizedCandidate == normalizedRequested
    }

    private fun normalizeArtistNameForComparison(name: String?): String {
        if (name.isNullOrBlank()) return ""
        val withoutDiacritics = java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFD)
            .replace(DIACRITICS_REGEX, "")
        return withoutDiacritics.lowercase().replace(NON_ALPHANUMERIC_REGEX, "")
    }

    private fun List<LastFmImage>.getBestImage(): String? {
        return this.filter { !it.url.orEmpty().contains(LASTFM_PLACEHOLDER_HASH) }
            .let { filtered ->
                filtered.find { it.size == "mega" }?.url
                    ?: filtered.find { it.size == "extralarge" }?.url
                    ?: filtered.find { it.size == "large" }?.url
                    ?: filtered.firstOrNull()?.url
            }
    }

    private fun buildSyntheticBio(artist: SpotifyArtistDetail): String {
        val genreText = artist.genres?.take(2)?.joinToString(", ")?.uppercase() ?: "VARIOUS STYLES"
        val renown = when {
            (artist.popularity ?: 0) > 80 -> "A LEGENDARY FIGURE"
            (artist.popularity ?: 0) > 50 -> "A RENOWNED MASTER"
            else -> "AN EMERGING FORCE"
        }
        return "Known in the archives as $renown of $genreText."
    }

    suspend fun clearArtistCache() {
        tigerDao.clearArtistCache()
    }

    fun getHighResAlbumArt(title: String, artist: String, album: String): Flow<String?> = flow {
        val token = authManager.getValidToken()
        val spotifyUrl = if (token.isNotEmpty()) {
            try {
                val cleanTitle = cleanSearchTerm(title)
                val cleanArtist = cleanSearchTerm(artist)
                val cleanAlbum = cleanSearchTerm(album)

                // 1. SURGICAL SEARCH QUERY: track:"Title" artist:"Artist" album:"Album"
                val strictQuery = "track:\"$cleanTitle\" artist:\"$cleanArtist\" album:\"$cleanAlbum\""
                val response = spotifyApiService.searchTrack("Bearer $token", strictQuery)

                if (response.isSuccessful) {
                    val trackItem = response.body()?.tracks?.items?.firstOrNull()

                    if (isMatchingTrack(trackItem, cleanTitle, cleanArtist)) {
                        trackItem?.album?.images?.firstOrNull()?.url
                    } else {
                        // FALLBACK QUERY: If the exact album metadata is too noisy, search strictly by Track & Artist.
                        val fallbackQuery = "track:\"$cleanTitle\" artist:\"$cleanArtist\""
                        val fallbackResponse = spotifyApiService.searchTrack("Bearer $token", fallbackQuery)

                        if (fallbackResponse.isSuccessful) {
                            val fallbackTrack = fallbackResponse.body()?.tracks?.items?.firstOrNull()
                            if (isMatchingTrack(fallbackTrack, cleanTitle, cleanArtist)) {
                                fallbackTrack?.album?.images?.firstOrNull()?.url
                            } else null
                        } else null
                    }
                } else {
                    null
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e("MediaRepo", "Strict Album Art search failed: ${e.message}")
                null
            }
        } else {
            null
        }

        val highResUrl = spotifyUrl ?: deezerRepository.findHighResAlbumArt(title, artist, album)
        emit(highResUrl)
    }.flowOn(Dispatchers.IO)

    private fun isMatchingTrack(track: SpotifyTrack?, cleanTitle: String, cleanArtist: String): Boolean {
        if (track == null) return false
        val matchTitle = track.name.equals(cleanTitle, ignoreCase = true)
        val matchArtist = track.artists.any { it.name.equals(cleanArtist, ignoreCase = true) }
        return matchTitle && matchArtist
    }

    suspend fun getInfinitePlayRecommendations(
        anchorTrack: AudioTrack,
        limit: Int = 12,
        seedTracks: List<AudioTrack> = listOf(anchorTrack),
        catalogSnapshot: List<AudioTrack>? = null,
        excludedIds: Set<String> = emptySet(),
        sessionSkippedIds: Set<String> = emptySet()
    ): List<AudioTrack> = withContext(Dispatchers.IO) {
        val localTracks = catalogSnapshot ?: audioRepository.getCachedLocalTracks().firstOrNull().orEmpty()
        if (localTracks.isEmpty()) return@withContext emptyList()

        val trackLookup = localTracks.associateBy {
            recommendationKey(it.title, it.artist)
        }
        val effectiveSeeds = seedTracks.ifEmpty { listOf(anchorTrack) }
        val baseArtist = ArtistUtils.getBaseArtist(anchorTrack.artist)

        val onlineScores = mutableMapOf<String, Double>()
        fun boostScore(trackId: String, value: Double) {
            val existing = onlineScores[trackId] ?: 0.0
            onlineScores[trackId] = maxOf(existing, value)
        }

        kotlinx.coroutines.coroutineScope {
            val spotifyDeferred = this.async {
                kotlinx.coroutines.withTimeoutOrNull(2_500L) {
                    try {
                        val token = authManager.getValidToken()
                        if (token.isBlank()) return@withTimeoutOrNull emptyList()
                        val bearer = "Bearer $token"
                        val query = "track:\"${cleanSearchTerm(anchorTrack.title)}\" artist:\"${cleanSearchTerm(anchorTrack.artist)}\""
                        val seedResponse = spotifyApiService.searchTrack(
                            token = bearer,
                            query = query,
                            limit = 1
                        )
                        val seedTrack = seedResponse.body()?.tracks?.items?.firstOrNull()
                        val seedArtistId = seedTrack?.artists?.firstOrNull()?.id
                            ?: spotifyApiService
                                .searchArtist(token = bearer, query = cleanSearchTerm(anchorTrack.artist), limit = 1)
                                .body()?.artists?.items?.firstOrNull()?.id

                        val recs = spotifyApiService.getRecommendations(
                            bearerToken = bearer,
                            seedTracks = seedTrack?.id,
                            seedArtists = if (seedTrack == null) seedArtistId else null,
                            limit = (limit * 2).coerceAtMost(50)
                        ).body()?.tracks.orEmpty()

                        if (recs.isNotEmpty() || seedArtistId == null) {
                            recs
                        } else {
                            spotifyApiService
                                .getArtistTopTracks(bearerToken = bearer, artistId = seedArtistId)
                                .body()?.tracks.orEmpty()
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w("MediaRepo", "Infinite Play Spotify fetch failed: ${e.message}")
                        emptyList()
                    }
                }.orEmpty()
            }

            val deezerDeferred = this.async {
                kotlinx.coroutines.withTimeoutOrNull(2_500L) {
                    try {
                        deezerRepository.findArtistTopTracksByName(
                            artistName = baseArtist,
                            limit = (limit * 2).coerceAtMost(30)
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w("MediaRepo", "Infinite Play Deezer fetch failed: ${e.message}")
                        emptyList()
                    }
                }.orEmpty()
            }

            val lastFmDeferred = this.async {
                kotlinx.coroutines.withTimeoutOrNull(2_500L) {
                    try {
                        lastFmApi.getSimilarTracks(
                            trackName = cleanSearchTerm(anchorTrack.title),
                            artistName = baseArtist,
                            limit = (limit * 3).coerceAtMost(100)
                        ).body()?.similarTracks?.track.orEmpty()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w("MediaRepo", "Infinite Play Last.fm fetch failed: ${e.message}")
                        emptyList()
                    }
                }.orEmpty()
            }

            spotifyDeferred.await().forEach { item ->
                trackLookup[recommendationKey(item.name, item.artists.firstOrNull()?.name.orEmpty())]
                    ?.let { boostScore(it.id, 1.0) }
            }
            deezerDeferred.await().forEach { item ->
                trackLookup[recommendationKey(item.title, item.artist?.name.orEmpty())]
                    ?.let { boostScore(it.id, 0.75) }
            }
            lastFmDeferred.await().forEach { item ->
                trackLookup[recommendationKey(item.name.orEmpty(), item.artist?.name.orEmpty())]
                    ?.let { boostScore(it.id, 0.85) }
            }
        }

        val artistGenres = try {
            tigerDao.getAllArtistCache().firstOrNull().orEmpty()
                .associate { entry ->
                    com.tigerplayer.engine.playback.RecommendationRanker.normalizeArtistKey(entry.artistName) to
                        com.tigerplayer.engine.playback.RecommendationRanker.parseGenreSet(entry.genres)
                }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyMap()
        }

        val recentCutoffMs = System.currentTimeMillis() - (6L * 60L * 60L * 1000L)
        val recentlyPlayedIds = try {
            tigerDao.getAllHistorySync()
                .asSequence()
                .filter { it.timestamp >= recentCutoffMs }
                .map { it.trackId }
                .toHashSet()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptySet()
        }

        val daylistTrackIds = try {
            val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
            val segment = when (hour) {
                in 5..11 -> "MORNING"
                in 12..17 -> "AFTERNOON"
                in 18..22 -> "EVENING"
                else -> "NIGHT"
            }
            val sinceMillis = System.currentTimeMillis() - (30L * 24L * 60L * 60L * 1000L)
            tigerDao.getNeonDaylistTracks(segment, sinceMillis, limit * 3)
                .firstOrNull().orEmpty()
                .mapTo(HashSet()) { it.id }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptySet()
        }

        val context = com.tigerplayer.engine.playback.RadioSeedContext(
            seedTracks = effectiveSeeds,
            excludedTrackIds = excludedIds,
            recentlyPlayedIds = recentlyPlayedIds,
            sessionSkippedIds = sessionSkippedIds,
            artistGenres = artistGenres,
            daylistTrackIds = daylistTrackIds,
            onlineScores = onlineScores
        )

        com.tigerplayer.engine.playback.RecommendationRanker.rank(
            candidates = localTracks,
            context = context,
            limit = limit
        )
    }

    private fun recommendationKey(title: String, artist: String): String {
        val cleanTitle = cleanSearchTerm(title).lowercase().trim()
        val cleanArtist = ArtistUtils.getBaseArtist(artist).lowercase().trim()
        return "$cleanArtist::$cleanTitle"
    }
    // ==========================================
    // --- GRIMOIRE MANAGEMENT (Playlists) ---
    // ==========================================

    suspend fun deletePlaylist(playlistId: Long): Boolean {
        return try {
            val rowsDeleted = tigerDao.deletePlaylist(playlistId)
            rowsDeleted > 0
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("MediaRepo", "Failed to destroy the grimoire: ${e.message}")
            false
        }
    }

    suspend fun renamePlaylist(playlistId: Long, newName: String): Boolean {
        return try {
            val rowsUpdated = tigerDao.renamePlaylist(playlistId, newName)
            rowsUpdated > 0
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("MediaRepo", "Failed to rename the grimoire: ${e.message}")
            false
        }
    }

    suspend fun updatePlaylistOrder(playlistId: Long, trackIdsInOrder: List<String>): Boolean {
        return try {
            trackIdsInOrder.forEachIndexed { index, trackId ->
                tigerDao.updatePlaylistTrackPosition(
                    playlistId = playlistId,
                    trackId = trackId,
                    position = index
                )
            }
            true
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("MediaRepo", "Failed to reorder the grimoire tracks: ${e.message}")
            false
        }
    }

    suspend fun updatePlaylistArtwork(playlistId: Long, artworkUri: String): Boolean {
        return try {
            val rowsUpdated = tigerDao.updatePlaylistArtwork(playlistId, artworkUri)
            rowsUpdated > 0
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("MediaRepo", "Failed to bind new sigil to grimoire: ${e.message}")
            false
        }
    }

    suspend fun removeTrackFromPlaylist(playlistId: Long, trackId: String): Boolean {
        return try {
            tigerDao.removeTrackFromPlaylist(playlistId, trackId) > 0
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("MediaRepo", "Failed to banish track from grimoire: ${e.message}")
            false
        }
    }

    suspend fun addMultipleTracksToPlaylist(playlistId: Long, trackIds: List<String>): Boolean {
        return try {
            val crossRefs = trackIds.map { trackId ->
                PlaylistTrackCrossRef(
                    playlistId = playlistId,
                    trackId = trackId,
                    dateAdded = System.currentTimeMillis()
                )
            }
            tigerDao.insertPlaylistTrackCrossRefs(crossRefs)
            true
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("MediaRepo", "Failed to batch import chants: ${e.message}")
            false
        }
    }

    private companion object {
        val DIACRITICS_REGEX = Regex("\\p{Mn}+")
        val NON_ALPHANUMERIC_REGEX = Regex("[^a-z0-9]")
        const val LASTFM_PLACEHOLDER_HASH = "2a96cbd8b46e442fc41c2b86b821562f"
    }
}
