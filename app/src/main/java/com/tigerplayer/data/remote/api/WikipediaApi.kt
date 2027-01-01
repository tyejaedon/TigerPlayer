package com.tigerplayer.data.remote.api

import com.tigerplayer.data.remote.model.WikipediaSummaryResponse
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Path

interface WikipediaApi {

    @GET("api/rest_v1/page/summary/{title}")
    suspend fun getSummary(
        @Path("title") title: String,
        @Header("User-Agent") userAgent: String = "TigerPlayer/2.9 (Android)"
    ): Response<WikipediaSummaryResponse>
}
