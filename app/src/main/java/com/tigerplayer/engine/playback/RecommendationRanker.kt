package com.tigerplayer.engine.playback

import com.tigerplayer.data.model.AudioTrack
import com.tigerplayer.utils.ArtistUtils
import kotlin.math.abs

/**
 * Multi-signal context used by [RecommendationRanker] to rank Session Radio candidates.
 */
data class RadioSeedContext(
    val seedTracks: List<AudioTrack> = emptyList(),
    val excludedTrackIds: Set<String> = emptySet(),
    val recentlyPlayedIds: Set<String> = emptySet(),
    val sessionSkippedIds: Set<String> = emptySet(),
    val skippedArtistKeys: Set<String> = emptySet(),
    val artistGenres: Map<String, Set<String>> = emptyMap(),
    val daylistTrackIds: Set<String> = emptySet(),
    val onlineScores: Map<String, Double> = emptyMap()
)

/**
 * Pure, deterministic multi-signal ranker for TigerPlayer's Infinite Play / Session Radio.
 */
object RecommendationRanker {

    const val MIN_NON_INTERLUDE_DURATION_MS = 60_000L
    const val EARLY_SKIP_THRESHOLD_MS = 15_000L
    const val MAX_TRACKS_PER_ARTIST_PER_BATCH = 2
    const val MIN_ARTIST_SPACING = 3

    /**
     * Selects up to [maxSeeds] distinct tracks walking backward from [currentIndex],
     * preferring full-length tracks over short intros/interludes.
     */
    fun selectSeedTracks(
        queue: List<AudioTrack>,
        currentIndex: Int,
        maxSeeds: Int = 3
    ): List<AudioTrack> {
        if (queue.isEmpty() || maxSeeds <= 0) return emptyList()
        val safeStart = currentIndex.coerceIn(0, queue.lastIndex)
        val seenIds = HashSet<String>()
        val preferred = ArrayList<AudioTrack>(maxSeeds)

        for (i in safeStart downTo 0) {
            val candidate = queue[i]
            val isLongEnough = candidate.durationMs == 0L || candidate.durationMs >= MIN_NON_INTERLUDE_DURATION_MS
            if (isLongEnough && seenIds.add(candidate.id)) {
                preferred.add(candidate)
                if (preferred.size == maxSeeds) break
            }
        }
        return if (preferred.isNotEmpty()) preferred else listOf(queue[safeStart])
    }

    /**
     * Ranks [candidates] for Session Radio using online similarity boosts, genre/era overlap,
     * liked & daylist mood signals, recent-play / early-skip penalties, and artist diversity caps.
     */
    fun rank(
        candidates: List<AudioTrack>,
        context: RadioSeedContext,
        limit: Int
    ): List<AudioTrack> {
        if (candidates.isEmpty() || limit <= 0) return emptyList()

        val seedIds = context.seedTracks.mapTo(HashSet()) { it.id }
        val seedArtistKeys = context.seedTracks
            .map { normalizeArtistKey(it.artist) }
            .filter { it.isNotBlank() }
            .toHashSet()
        val seedGenres = seedArtistKeys
            .flatMap { context.artistGenres[it].orEmpty() }
            .map { it.trim().lowercase() }
            .filter { it.isNotBlank() }
            .toHashSet()
        val seedYears = context.seedTracks
            .mapNotNull { parseYear(it.year) }

        val scored = candidates
            .asSequence()
            .distinctBy { it.id }
            .filterNot { it.id in seedIds }
            .filterNot { it.id in context.excludedTrackIds }
            .filterNot { it.id.startsWith("spotify:") }
            .map { track ->
                ScoredCandidate(
                    track = track,
                    artistKey = normalizeArtistKey(track.artist),
                    score = scoreCandidate(track, context, seedArtistKeys, seedGenres, seedYears)
                )
            }
            .sortedWith(
                compareByDescending<ScoredCandidate> { it.score }
                    .thenBy { it.track.id }
            )
            .toList()

        return applyDiversity(scored, limit)
    }

    fun scoreCandidate(
        candidate: AudioTrack,
        context: RadioSeedContext,
        seedArtistKeys: Set<String>,
        seedGenres: Set<String>,
        seedYears: List<Int>
    ): Double {
        var score = 0.0
        val artistKey = normalizeArtistKey(candidate.artist)

        // 1. Online similarity boost (Spotify / Last.fm / Deezer)
        val onlineBoost = context.onlineScores[candidate.id] ?: 0.0
        score += onlineBoost.coerceIn(0.0, 2.0) * 4.0

        // 2. Artist family affinity
        if (artistKey.isNotBlank() && artistKey in seedArtistKeys) {
            score += 1.8
        }

        // 3. Genre overlap ratio
        if (seedGenres.isNotEmpty() && artistKey.isNotBlank()) {
            val candidateGenres = context.artistGenres[artistKey].orEmpty()
            if (candidateGenres.isNotEmpty()) {
                val overlapCount = candidateGenres.count { it.trim().lowercase() in seedGenres }
                if (overlapCount > 0) {
                    val ratio = overlapCount.toDouble() / seedGenres.size.coerceAtLeast(1)
                    score += 1.0 + ratio * 2.0
                }
            }
        }

        // 4. Release era proximity
        val candidateYear = parseYear(candidate.year)
        if (candidateYear != null && seedYears.isNotEmpty()) {
            val minDiff = seedYears.minOf { abs(it - candidateYear) }
            score += when {
                minDiff <= 3 -> 1.0
                minDiff <= 7 -> 0.5
                minDiff <= 12 -> 0.2
                else -> 0.0
            }
        }

        // 5. User affinity & time-of-day mood
        if (candidate.isLiked) score += 1.1
        if (candidate.id in context.daylistTrackIds) score += 0.9

        // 6. Negative signals
        if (candidate.id in context.recentlyPlayedIds) score -= 3.5
        if (candidate.id in context.sessionSkippedIds) score -= 6.0
        if (artistKey.isNotBlank() && artistKey in context.skippedArtistKeys) score -= 2.0

        return score
    }

    private fun applyDiversity(
        scored: List<ScoredCandidate>,
        limit: Int
    ): List<AudioTrack> {
        val selected = ArrayList<AudioTrack>(limit)
        val selectedIds = HashSet<String>()
        val artistCounts = HashMap<String, Int>()
        val lastArtistPos = HashMap<String, Int>()
        val remaining = ArrayList(scored)

        // First pass: honor both per-batch artist cap and spacing window.
        val iterator = remaining.iterator()
        while (selected.size < limit && iterator.hasNext()) {
            val item = iterator.next()
            val key = item.artistKey
            val count = artistCounts[key] ?: 0
            val lastPos = lastArtistPos[key]
            val violatesCap = key.isNotBlank() && count >= MAX_TRACKS_PER_ARTIST_PER_BATCH
            val violatesSpacing = key.isNotBlank() && lastPos != null && (selected.size - lastPos) < MIN_ARTIST_SPACING

            if (!violatesCap && !violatesSpacing) {
                selected.add(item.track)
                selectedIds.add(item.track.id)
                if (key.isNotBlank()) {
                    artistCounts[key] = count + 1
                    lastArtistPos[key] = selected.size - 1
                }
                iterator.remove()
            }
        }

        // Second pass: relax spacing (still honoring cap) if we haven't filled limit.
        if (selected.size < limit) {
            val secondIter = remaining.iterator()
            while (selected.size < limit && secondIter.hasNext()) {
                val item = secondIter.next()
                val key = item.artistKey
                val count = artistCounts[key] ?: 0
                if (key.isBlank() || count < MAX_TRACKS_PER_ARTIST_PER_BATCH) {
                    selected.add(item.track)
                    selectedIds.add(item.track.id)
                    if (key.isNotBlank()) artistCounts[key] = count + 1
                    secondIter.remove()
                }
            }
        }

        // Third pass: backfill remaining slots from highest-scored candidates if catalog is small.
        if (selected.size < limit) {
            for (item in remaining) {
                if (selected.size >= limit) break
                if (selectedIds.add(item.track.id)) {
                    selected.add(item.track)
                }
            }
        }

        return selected
    }

    fun normalizeArtistKey(artist: String): String =
        ArtistUtils.getBaseArtist(artist).trim().lowercase()

    fun parseGenreSet(genresCsv: String?): Set<String> {
        if (genresCsv.isNullOrBlank()) return emptySet()
        return genresCsv.split(',')
            .map { it.trim().lowercase() }
            .filter { it.isNotBlank() }
            .toHashSet()
    }

    private fun parseYear(year: String?): Int? {
        if (year.isNullOrBlank()) return null
        return Regex("\\d{4}").find(year)?.value?.toIntOrNull()
    }

    private data class ScoredCandidate(
        val track: AudioTrack,
        val artistKey: String,
        val score: Double
    )
}
