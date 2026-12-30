package com.tigerplayer.data.remote.api

import com.google.gson.annotations.SerializedName
import com.tigerplayer.data.repository.PkceGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.lang.reflect.Modifier

@RunWith(RobolectricTestRunner::class)
class ApiDtoSerializationTest {

    private val dtoClasses = listOf(
        SubsonicResponseWrapper::class.java,
        SubsonicResponseData::class.java,
        SubsonicRandomSongsNode::class.java,
        SubsonicPlaylistsNode::class.java,
        SubsonicSinglePlaylistNode::class.java,
        RemotePlaylist::class.java,
        RemoteTrack::class.java,
        SubsonicError::class.java,
        YouTubeSearchResponse::class.java,
        YouTubeSearchItem::class.java,
        YouTubeId::class.java,
        YouTubeSnippet::class.java,
        YouTubeThumbnails::class.java,
        YouTubeThumbnail::class.java,
        NeteaseSearchResponse::class.java,
        NeteaseSearchResult::class.java,
        NeteaseSong::class.java,
        NeteaseArtist::class.java,
        NeteaseAlbum::class.java,
        NeteaseLyricResponse::class.java,
        NeteaseLyricObject::class.java,
        ITunesSearchResponse::class.java,
        ITunesResult::class.java
    )

    @Test
    fun allApiDtosCarrySerializedNameOnEveryField() {
        for (clazz in dtoClasses) {
            val instanceFields = clazz.declaredFields.filterNot {
                Modifier.isStatic(it.modifiers) || it.isSynthetic
            }
            assertTrue("${clazz.simpleName} should declare at least one field", instanceFields.isNotEmpty())
            for (field in instanceFields) {
                assertTrue(
                    "${clazz.simpleName}.${field.name} must carry @SerializedName for R8 safety",
                    field.isAnnotationPresent(SerializedName::class.java)
                )
            }
        }
    }

    @Test
    fun pkceGenerateStateIsUrlSafeAndUnique() {
        val first = PkceGenerator.generateState()
        val second = PkceGenerator.generateState()

        assertEquals(43, first.length)
        assertTrue(first.matches(Regex("^[A-Za-z0-9_-]+$")))
        assertNotEquals(first, second)
    }
}
