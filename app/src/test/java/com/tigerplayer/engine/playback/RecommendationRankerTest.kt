package com.tigerplayer.engine.playback

import android.net.Uri
import com.tigerplayer.data.model.AudioTrack
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecommendationRankerTest {

    private val dummyUri: Uri = mockk(relaxed = true)

    private fun track(
        id: String,
        artist: String = "Artist A",
        year: String? = "2020",
        durationMs: Long = 200_000L,
        isLiked: Boolean = false
    ) = AudioTrack(
        id = id,
        title = "Track $id",
        artist = artist,
        album = "Album $id",
        uri = dummyUri,
        artworkUri = dummyUri,
        durationMs = durationMs,
        mimeType = "audio/mpeg",
        year = year,
        isLiked = isLiked
    )

    @Test
    fun selectSeedTracks_skipsShortInterludesAndReturnsUpToMaxSeeds() {
        val queue = listOf(
            track("1", durationMs = 190_000L),
            track("2", durationMs = 25_000L), // interlude
            track("3", durationMs = 210_000L),
            track("4", durationMs = 15_000L), // outro skit
            track("5", durationMs = 240_000L)
        )

        val seeds = RecommendationRanker.selectSeedTracks(queue, currentIndex = 4, maxSeeds = 3)
        assertEquals(listOf("5", "3", "1"), seeds.map { it.id })
    }

    @Test
    fun selectSeedTracks_fallsBackToCurrentTrackIfAllAreShort() {
        val queue = listOf(track("s1", durationMs = 20_000L), track("s2", durationMs = 15_000L))
        val seeds = RecommendationRanker.selectSeedTracks(queue, currentIndex = 1, maxSeeds = 3)
        assertEquals(listOf("s2"), seeds.map { it.id })
    }

    @Test
    fun rank_boostsGenreEraLikedDaylistAndPenalizesRecentAndSkipped() {
        val seed = track("seed", artist = "Seed Artist", year = "2020")
        val greatMatch = track("great", artist = "Other Artist", year = "2021", isLiked = true)
        val plainMatch = track("plain", artist = "Plain Artist", year = "1995", isLiked = false)
        val recentlyPlayed = track("recent", artist = "Seed Artist", year = "2020", isLiked = true)
        val earlySkipped = track("skipped", artist = "Seed Artist", year = "2020", isLiked = true)
        val spotifyOnly = track("spotify:track:1", artist = "Seed Artist", year = "2020")

        val context = RadioSeedContext(
            seedTracks = listOf(seed),
            recentlyPlayedIds = setOf("recent"),
            sessionSkippedIds = setOf("skipped"),
            artistGenres = mapOf(
                "seed artist" to setOf("synthwave", "electronic"),
                "other artist" to setOf("synthwave", "indie")
            ),
            daylistTrackIds = setOf("great")
        )

        val ranked = RecommendationRanker.rank(
            candidates = listOf(spotifyOnly, earlySkipped, recentlyPlayed, plainMatch, greatMatch),
            context = context,
            limit = 5
        )

        assertFalse(ranked.any { it.id == "spotify:track:1" })
        assertEquals("great", ranked.first().id)
        assertTrue(ranked.indexOfFirst { it.id == "plain" } < ranked.indexOfFirst { it.id == "skipped" })
    }

    @Test
    fun rank_enforcesArtistDiversityCapAndSpacingWhenAlternativesExist() {
        val seed = track("seed", artist = "Seed")
        val candidates = listOf(
            track("a1", artist = "Artist A"),
            track("a2", artist = "Artist A"),
            track("a3", artist = "Artist A"),
            track("b1", artist = "Artist B"),
            track("c1", artist = "Artist C"),
            track("d1", artist = "Artist D"),
            track("e1", artist = "Artist E")
        )
        val context = RadioSeedContext(
            seedTracks = listOf(seed),
            onlineScores = mapOf(
                "a1" to 1.0,
                "a2" to 0.99,
                "a3" to 0.98,
                "b1" to 0.8,
                "c1" to 0.7,
                "d1" to 0.6,
                "e1" to 0.5
            )
        )

        val ranked = RecommendationRanker.rank(candidates, context, limit = 6)

        assertEquals(6, ranked.size)
        val artistACount = ranked.count { it.artist == "Artist A" }
        assertEquals(2, artistACount)
        val indicesOfA = ranked.mapIndexedNotNull { idx, t -> if (t.artist == "Artist A") idx else null }
        assertTrue(indicesOfA[1] - indicesOfA[0] >= RecommendationRanker.MIN_ARTIST_SPACING)
    }

    @Test
    fun rank_backfillsWhenPoolIsSmallerThanDiversityConstraints() {
        val seed = track("seed", artist = "Seed")
        val candidates = listOf(
            track("a1", artist = "Solo"),
            track("a2", artist = "Solo"),
            track("a3", artist = "Solo")
        )
        val ranked = RecommendationRanker.rank(candidates, RadioSeedContext(seedTracks = listOf(seed)), limit = 3)
        assertEquals(3, ranked.size)
    }
}
