package com.tigerplayer.data.remote.api

import androidx.annotation.Keep
import com.google.gson.annotations.SerializedName
import retrofit2.http.GET
import retrofit2.http.Query

interface OfficialYouTubeDataSource {
    @GET("youtube/v3/search")
    suspend fun searchVideos(
        @Query("part") part: String = "snippet",
        @Query("q") query: String,
        @Query("type") type: String = "video",
        @Query("maxResults") maxResults: Int = 20,
        @Query("key") apiKey: String
    ): YouTubeSearchResponse
}

@Keep
data class YouTubeSearchResponse(
    @SerializedName("items") val items: List<YouTubeSearchItem>
)

@Keep
data class YouTubeSearchItem(
    @SerializedName("id") val id: YouTubeId,
    @SerializedName("snippet") val snippet: YouTubeSnippet
)

@Keep
data class YouTubeId(
    @SerializedName("videoId") val videoId: String
)

@Keep
data class YouTubeSnippet(
    @SerializedName("title") val title: String,
    @SerializedName("channelTitle") val channelTitle: String,
    @SerializedName("thumbnails") val thumbnails: YouTubeThumbnails
)

@Keep
data class YouTubeThumbnails(
    @SerializedName("default") val default: YouTubeThumbnail,
    @SerializedName("medium") val medium: YouTubeThumbnail,
    @SerializedName("high") val high: YouTubeThumbnail
)

@Keep
data class YouTubeThumbnail(
    @SerializedName("url") val url: String
)
