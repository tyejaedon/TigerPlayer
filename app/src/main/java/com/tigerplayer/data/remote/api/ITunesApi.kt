package com.tigerplayer.data.remote.api

import androidx.annotation.Keep
import com.google.gson.annotations.SerializedName

// Wrapper for the iTunes JSON response
@Keep
data class ITunesSearchResponse(
    @SerializedName("results") val results: List<ITunesResult>
)

// Maps the fields iTunes sends back
@Keep
data class ITunesResult(
    @SerializedName("artistName") val artistName: String?,
    @SerializedName("collectionName") val collectionName: String?, // iTunes terminology for "Album"
    @SerializedName("artworkUrl100") val artworkUrl100: String?,  // We upgrade this string to 1000x1000 in the Repository
    @SerializedName("artistLinkUrl") val artistLinkUrl: String?
)

interface ITunesApi {

}