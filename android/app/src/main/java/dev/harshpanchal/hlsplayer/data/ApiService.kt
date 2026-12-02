package dev.harshpanchal.hlsplayer.data

import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.PUT
import retrofit2.http.Path

/**
 * List endpoints return raw bodies so that a JSON `null` (a Go nil slice) can be treated as an
 * empty list by the repository instead of failing to decode.
 */
interface ApiService {
    @GET("catalog")
    suspend fun getCatalog(): ResponseBody

    @PUT("progress/{user}/{video}")
    suspend fun putProgress(
        @Path("user") user: String,
        @Path("video") video: String,
        @Body body: ProgressBody,
    ): Response<Unit>

    @GET("progress/{user}/{video}")
    suspend fun getProgress(
        @Path("user") user: String,
        @Path("video") video: String,
    ): Response<Progress>

    @GET("progress/{user}")
    suspend fun listProgress(@Path("user") user: String): ResponseBody
}
