package com.tigerplayer.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

class NavGraphDecodeTest {

    @Test
    fun safeDecodeNullableUrl_preservesAlreadyDecodedHttpsUrlsAndLiteralPercent() {
        val decoded = "https://example.com/art?q=100%&v=1"
        assertEquals(decoded, safeDecodeNullableUrl(decoded))
    }

    @Test
    fun safeDecodeNullableUrl_decodesEncodedUrls() {
        val encoded = "https%3A%2F%2Fexample.com%2Fcover.jpg"
        assertEquals("https://example.com/cover.jpg", safeDecodeNullableUrl(encoded))
    }

    @Test
    fun safeDecodeNullableUrl_fallsBackOnMalformedPercentEncoding() {
        val malformed = "cover%ZZ.jpg"
        assertEquals(malformed, safeDecodeNullableUrl(malformed))
    }
}
