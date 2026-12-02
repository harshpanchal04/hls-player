package dev.harshpanchal.hlsplayer.data

/** No auth in this demo: every request uses this fixed user id. */
const val DEMO_USER = "demo"

interface VideoRepository {
    suspend fun getCatalog(): List<Video>

    /** Saved progress for one video, or null if none exists (HTTP 404). */
    suspend fun getProgress(videoId: String): Progress?

    /** Unfinished videos, newest first. */
    suspend fun getContinueWatching(): List<Progress>

    suspend fun saveProgress(videoId: String, positionMs: Long, durationMs: Long)
}
