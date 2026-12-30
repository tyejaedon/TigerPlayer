package com.tigerplayer.data.remote.api

import androidx.annotation.Keep
import com.google.gson.annotations.SerializedName
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Query

/**
 * Public Web API for Netease Cloud Music.
 * Does not require encryption or auth for basic searching and lyrics.
 */
interface NeteaseApi {

    @GET("api/search/get/web")
    suspend fun search(
        @Query("s") query: String,
        @Query("type") type: Int = 1, // 1 = song
        @Query("offset") offset: Int = 0,
        @Query("limit") limit: Int = 10
    ): Response<NeteaseSearchResponse>

    @GET("api/song/lyric")
    suspend fun getLyrics(
        @Query("id") songId: Long,
        @Query("lv") lv: Int = 1, // Standard lrc
        @Query("kv") kv: Int = 1, // Karaoke (not used usually)
        @Query("tv") tv: Int = -1, // Translations
        @Query("rv") rv: Int = 1  // Romanization
    ): Response<NeteaseLyricResponse>
}

@Keep
data class NeteaseSearchResponse(
    @SerializedName("code") val code: Int,
    @SerializedName("result") val result: NeteaseSearchResult?
)

@Keep
data class NeteaseSearchResult(
    @SerializedName("songs") val songs: List<NeteaseSong>?
)

@Keep
data class NeteaseSong(
    @SerializedName("id") val id: Long,
    @SerializedName("name") val name: String,
    @SerializedName("artists") val artists: List<NeteaseArtist>?,
    @SerializedName("album") val album: NeteaseAlbum?,
    @SerializedName("duration") val duration: Long?
)

@Keep
data class NeteaseArtist(
    @SerializedName("name") val name: String
)

@Keep
data class NeteaseAlbum(
    @SerializedName("name") val name: String
)

@Keep
data class NeteaseLyricResponse(
    @SerializedName("code") val code: Int,
    @SerializedName("lrc") val lrc: NeteaseLyricObject?,
    @SerializedName("tlyric") val tlyric: NeteaseLyricObject?, // Translation
    @SerializedName("romalrc") val romalrc: NeteaseLyricObject? // Romanization
)

@Keep
data class NeteaseLyricObject(
    @SerializedName("lyric") val lyric: String?
)
