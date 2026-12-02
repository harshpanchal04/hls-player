package dev.harshpanchal.hlsplayer.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Video(
    val id: String,
    val title: String,
    @SerialName("hls_url") val hlsUrl: String,
    @SerialName("duration_ms") val durationMs: Long = 0L,
    @SerialName("thumbnail_url") val thumbnailUrl: String? = null,
)

@Serializable
data class ProgressBody(
    @SerialName("position_ms") val positionMs: Long,
    @SerialName("duration_ms") val durationMs: Long,
)

@Serializable
data class Progress(
    @SerialName("video_id") val videoId: String,
    @SerialName("position_ms") val positionMs: Long,
    @SerialName("duration_ms") val durationMs: Long = 0L,
)
