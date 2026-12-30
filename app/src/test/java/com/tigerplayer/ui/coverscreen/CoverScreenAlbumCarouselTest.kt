package com.tigerplayer.ui.coverscreen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverScreenAlbumCarouselTest {

    @Test
    fun `resolveCarouselIndex returns exact index when anchorId matches after reorder`() {
        val ids = listOf("album_c", "album_a", "album_b")
        assertEquals(2, resolveCarouselIndex(ids = ids, anchorId = "album_b", fallbackIndex = 0))
        assertEquals(0, resolveCarouselIndex(ids = ids, anchorId = "album_c", fallbackIndex = 2))
    }

    @Test
    fun `resolveCarouselIndex clamps fallbackIndex when anchorId is missing`() {
        val ids = listOf("album_a", "album_b", "album_c")
        assertEquals(2, resolveCarouselIndex(ids = ids, anchorId = "album_deleted", fallbackIndex = 99))
        assertEquals(0, resolveCarouselIndex(ids = ids, anchorId = "album_deleted", fallbackIndex = -5))
        assertEquals(1, resolveCarouselIndex(ids = ids, anchorId = null, fallbackIndex = 1))
    }

    @Test
    fun `resolveCarouselIndex returns zero for empty list`() {
        assertEquals(0, resolveCarouselIndex(ids = emptyList(), anchorId = "album_a", fallbackIndex = 4))
    }

    @Test
    fun `extractCarouselInitial normalizes letters digits and falls back to hash`() {
        assertEquals("A", extractCarouselInitial("after hours"))
        assertEquals("2", extractCarouselInitial("  2001"))
        assertEquals("T", extractCarouselInitial("...The Dark Side"))
        assertEquals("#", extractCarouselInitial("   "))
        assertEquals("#", extractCarouselInitial("!!!"))
    }

    @Test
    fun `scrubberFractionToIndex clamps fractions and handles small lists`() {
        assertEquals(0, scrubberFractionToIndex(-0.5f, 10))
        assertEquals(0, scrubberFractionToIndex(0f, 10))
        assertEquals(5, scrubberFractionToIndex(0.5f, 10))
        assertEquals(9, scrubberFractionToIndex(1f, 10))
        assertEquals(9, scrubberFractionToIndex(1.8f, 10))
        assertEquals(0, scrubberFractionToIndex(0.7f, 1))
        assertEquals(0, scrubberFractionToIndex(0.7f, 0))
    }

    @Test
    fun `scrubberProgressToIndex maps 1-based TalkBack progress safely`() {
        assertEquals(0, scrubberProgressToIndex(-1f, 5))
        assertEquals(0, scrubberProgressToIndex(0f, 5))
        assertEquals(0, scrubberProgressToIndex(1f, 5))
        assertEquals(1, scrubberProgressToIndex(2.4f, 5))
        assertEquals(2, scrubberProgressToIndex(2.6f, 5))
        assertEquals(2, scrubberProgressToIndex(3f, 5))
        assertEquals(4, scrubberProgressToIndex(5f, 5))
        assertEquals(4, scrubberProgressToIndex(99f, 5))
        assertEquals(0, scrubberProgressToIndex(Float.NaN, 5))
        assertEquals(0, scrubberProgressToIndex(Float.NEGATIVE_INFINITY, 5))
        assertEquals(4, scrubberProgressToIndex(Float.POSITIVE_INFINITY, 5))
        assertEquals(0, scrubberProgressToIndex(3f, 1))
        assertEquals(0, scrubberProgressToIndex(2f, 0))
    }

    @Test
    fun `planCarouselAnchorSync restores anchor before emitting after search clear and reload`() {
        val searchCleared = planCarouselAnchorSync(
            itemIds = listOf("a", "b", "c"),
            initialAnchorId = "c",
            currentPage = 0,
            settledPage = 0,
            isSearchFiltered = false,
            isScrollInProgress = false
        )
        assertTrue(searchCleared.shouldSyncOrPersist)
        assertEquals(2, searchCleared.restoreTargetIndex)
        assertFalse(searchCleared.waitForIdleBeforePersisting)
        assertEquals(2, searchCleared.initialBaselineIndex)
        assertFalse(
            shouldEmitSettledAnchor(
                settledPage = 2,
                isScrollInProgress = false,
                lastEmittedPage = searchCleared.initialBaselineIndex,
                itemCount = 3
            )
        )

        val prependedReload = planCarouselAnchorSync(
            itemIds = listOf("z", "a", "b", "c"),
            initialAnchorId = "c",
            currentPage = 2,
            settledPage = 2,
            isSearchFiltered = false,
            isScrollInProgress = false
        )
        assertEquals(3, prependedReload.restoreTargetIndex)
        assertEquals(3, prependedReload.initialBaselineIndex)
    }

    @Test
    fun `planCarouselAnchorSync waits for idle mid-drag and avoids overwriting missing partial-load anchor`() {
        val midDrag = planCarouselAnchorSync(
            itemIds = listOf("a", "b", "c"),
            initialAnchorId = "c",
            currentPage = 1,
            settledPage = 0,
            isSearchFiltered = false,
            isScrollInProgress = true
        )
        assertTrue(midDrag.shouldSyncOrPersist)
        assertNull(midDrag.restoreTargetIndex)
        assertTrue(midDrag.waitForIdleBeforePersisting)
        assertFalse(shouldEmitSettledAnchor(1, isScrollInProgress = true, lastEmittedPage = 0, itemCount = 3))
        assertTrue(shouldEmitSettledAnchor(1, isScrollInProgress = false, lastEmittedPage = 0, itemCount = 3))

        val partialLoad = planCarouselAnchorSync(
            itemIds = listOf("a", "b"),
            initialAnchorId = "c",
            currentPage = 0,
            settledPage = 0,
            isSearchFiltered = false,
            isScrollInProgress = false
        )
        assertTrue(partialLoad.shouldSyncOrPersist)
        assertNull(partialLoad.restoreTargetIndex)
        assertFalse(
            shouldEmitSettledAnchor(
                settledPage = 0,
                isScrollInProgress = false,
                lastEmittedPage = partialLoad.initialBaselineIndex,
                itemCount = 2
            )
        )

        val filtered = planCarouselAnchorSync(
            itemIds = listOf("a"),
            initialAnchorId = "c",
            currentPage = 0,
            settledPage = 0,
            isSearchFiltered = true,
            isScrollInProgress = false
        )
        assertFalse(filtered.shouldSyncOrPersist)

        val empty = planCarouselAnchorSync(
            itemIds = emptyList(),
            initialAnchorId = "c",
            currentPage = 0,
            settledPage = 0,
            isSearchFiltered = false,
            isScrollInProgress = false
        )
        assertFalse(empty.shouldSyncOrPersist)
        assertFalse(shouldEmitSettledAnchor(0, isScrollInProgress = false, lastEmittedPage = -1, itemCount = 0))

        val alreadyAligned = planCarouselAnchorSync(
            itemIds = listOf("a", "b", "c"),
            initialAnchorId = "c",
            currentPage = 2,
            settledPage = 2,
            isSearchFiltered = false,
            isScrollInProgress = false
        )
        assertTrue(alreadyAligned.shouldSyncOrPersist)
        assertNull(alreadyAligned.restoreTargetIndex)
        assertEquals(2, alreadyAligned.initialBaselineIndex)
    }

    @Test
    fun `coverScreenAlbumKey separates same-named albums and delimiter edge cases`() {
        val queen = coverScreenAlbumKey("Greatest Hits", "Queen")
        val dylan = coverScreenAlbumKey("Greatest Hits", "Bob Dylan")
        val queenFeat = coverScreenAlbumKey("greatest hits", "Queen feat. David Bowie")
        val underscoreA = coverScreenAlbumKey("a_b", "c")
        val underscoreB = coverScreenAlbumKey("a", "b_c")

        assertNotEquals(queen, dylan)
        assertEquals(queen, queenFeat)
        assertNotEquals(underscoreA, underscoreB)
    }

    @Test
    fun `coverScreenAlbumKey uses albumArtist to prevent featured-artist splits`() {
        val mainTrack = coverScreenAlbumKey("Igor", "Tyler, The Creator", albumArtist = "Tyler, The Creator")
        val featTrack = coverScreenAlbumKey("Igor", "Playboi Carti & Tyler, The Creator", albumArtist = "Tyler, The Creator")
        val otherAlbum = coverScreenAlbumKey("Igor", "Different Artist", albumArtist = "Different Artist")

        assertEquals(mainTrack, featTrack)
        assertNotEquals(mainTrack, otherAlbum)
    }

    @Test
    fun `resolveCoverScreenAlbumTarget prefers artist match and falls back safely`() {
        val queen = CoverScreenAlbum(id = "album_q", artistName = "Queen", name = "Greatest Hits", trackCount = 2)
        val dylan = CoverScreenAlbum(id = "album_d", artistName = "Bob Dylan", name = "Greatest Hits", trackCount = 2)
        val albums = listOf(dylan, queen)

        assertEquals(queen, resolveCoverScreenAlbumTarget("Greatest Hits", "Queen feat. David Bowie", albums))
        assertEquals(dylan, resolveCoverScreenAlbumTarget("Greatest Hits", null, albums))
        assertEquals(dylan, resolveCoverScreenAlbumTarget("  greatest hits  ", " ", albums))

        val nonMatchingArtist = resolveCoverScreenAlbumTarget("Greatest Hits", "Queen", listOf(dylan))
        assertNotEquals(dylan, nonMatchingArtist)
        assertEquals("Queen", nonMatchingArtist.artistName)
        assertEquals("album_${coverScreenAlbumKey("Greatest Hits", "Queen")}", nonMatchingArtist.id)

        val unloaded = resolveCoverScreenAlbumTarget("Greatest Hits", "Queen", emptyList())
        assertEquals("Queen", unloaded.artistName)
        assertEquals("album_${coverScreenAlbumKey("Greatest Hits", "Queen")}", unloaded.id)
    }
}
