package dev.harshpanchal.hlsplayer

import dev.harshpanchal.hlsplayer.data.Progress
import dev.harshpanchal.hlsplayer.data.Video
import dev.harshpanchal.hlsplayer.data.VideoRepository
import kotlinx.coroutines.CompletableDeferred

class FakeVideoRepository : VideoRepository {
    data class Saved(val videoId: String, val positionMs: Long, val durationMs: Long)

    var catalog: List<Video> = emptyList()
    var continueWatching: List<Progress> = emptyList()
    var progressById: Map<String, Progress> = emptyMap()

    var catalogError: Throwable? = null
    var continueWatchingError: Throwable? = null
    var progressError: Throwable? = null
    var saveError: Throwable? = null

    /** When set, saveProgress suspends until it completes. */
    var saveGate: CompletableDeferred<Unit>? = null

    val saved = mutableListOf<Saved>()
    var catalogCalls = 0

    override suspend fun getCatalog(): List<Video> {
        catalogCalls++
        catalogError?.let { throw it }
        return catalog
    }

    override suspend fun getProgress(videoId: String): Progress? {
        progressError?.let { throw it }
        return progressById[videoId]
    }

    override suspend fun getContinueWatching(): List<Progress> {
        continueWatchingError?.let { throw it }
        return continueWatching
    }

    override suspend fun saveProgress(videoId: String, positionMs: Long, durationMs: Long) {
        saveGate?.await()
        saveError?.let { throw it }
        saved += Saved(videoId, positionMs, durationMs)
    }
}
