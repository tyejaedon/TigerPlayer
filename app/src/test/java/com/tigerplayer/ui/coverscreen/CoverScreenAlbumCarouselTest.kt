package com.tigerplayer.ui.coverscreen

import org.junit.Assert.assertEquals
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
}
