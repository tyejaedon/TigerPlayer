package com.tigerplayer.data.remote.model

import androidx.annotation.Keep
import com.google.gson.annotations.SerializedName

@Keep
data class WikipediaSummaryResponse(
    @SerializedName("title") val title: String? = null,
    @SerializedName("extract") val extract: String? = null,
    @SerializedName("type") val type: String? = null,
    @SerializedName("description") val description: String? = null
)
