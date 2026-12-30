package com.tigerplayer.data.remote.api

import androidx.annotation.Keep
import com.google.gson.annotations.SerializedName
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Query
import retrofit2.http.QueryMap

interface NavidromeApiService {

    // 1. The Ping: Ritual verification
    @GET("rest/ping.view")
    suspend fun ping(
        @QueryMap authParams: Map<String, String>,
        @Query("f") format: String = "json"
    ): Response<SubsonicResponseWrapper>

    // 2. The Great Archive Fetch: Grabs up to 500 songs for the Unified Library
    @GET("rest/getRandomSongs.view")
    suspend fun getRandomSongs(
        @QueryMap authParams: Map<String, String>,
        @Query("size") size: Int = 500,
        @Query("f") format: String = "json"
    ): Response<SubsonicResponseWrapper>

    // 3. Fetch all remote playlists
    @GET("rest/getPlaylists.view")
    suspend fun getPlaylists(
        @QueryMap authParams: Map<String, String>,
        @Query("f") format: String = "json"
    ): Response<SubsonicResponseWrapper>

    // 4. Fetch tracks inside a remote playlist
    @GET("rest/getPlaylist.view")
    suspend fun getPlaylistTracks(
        @QueryMap authParams: Map<String, String>,
        @Query("id") playlistId: String,
        @Query("f") format: String = "json"
    ): Response<SubsonicResponseWrapper>
}

// --- SUBSONIC JSON DATA MODELS ---

@Keep
data class SubsonicResponseWrapper(
    @SerializedName("subsonic-response")
    val subsonicResponse: SubsonicResponseData
)

@Keep
data class SubsonicResponseData(
    @SerializedName("status") val status: String,
    @SerializedName("version") val version: String,
    @SerializedName("playlists") val playlists: SubsonicPlaylistsNode?,
    @SerializedName("playlist") val playlist: SubsonicSinglePlaylistNode?,
    @SerializedName("randomSongs") val randomSongs: SubsonicRandomSongsNode?, // <--- NEW: Added for bulk fetch
    @SerializedName("error") val error: SubsonicError?
)

// NEW: Data node for getRandomSongs
@Keep
data class SubsonicRandomSongsNode(
    @SerializedName("song") val song: List<RemoteTrack>
)

@Keep
data class SubsonicPlaylistsNode(
    @SerializedName("playlist") val playlist: List<RemotePlaylist>
)

@Keep
data class SubsonicSinglePlaylistNode(
    @SerializedName("entry") val entry: List<RemoteTrack>
)

@Keep
data class RemotePlaylist(
    @SerializedName("id") val id: String,
    @SerializedName("name") val name: String,
    @SerializedName("songCount") val songCount: Int,
    @SerializedName("duration") val duration: Int,
    @SerializedName("created") val created: String
)

@Keep
data class RemoteTrack(
    @SerializedName("id") val id: String,
    @SerializedName("title") val title: String,
    @SerializedName("album") val album: String,
    @SerializedName("artist") val artist: String,
    @SerializedName("track") val track: Int,
    @SerializedName("duration") val duration: Int,
    @SerializedName("suffix") val suffix: String,
    @SerializedName("bitRate") val bitRate: Int,
    @SerializedName("year") val year: Int?,

    @SerializedName("coverArt")
    val coverArtId: String?,    // CRITICAL: Used for the getCoverArt.view endpoint
    @SerializedName("albumId") val albumId: String?,
    @SerializedName("genre") val genre: String?,
    @SerializedName("size") val size: Long?
)

@Keep
data class SubsonicError(
    @SerializedName("code") val code: Int,
    @SerializedName("message") val message: String
)