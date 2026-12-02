package dev.harshpanchal.hlsplayer.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import retrofit2.HttpException

class VideoRepositoryImpl(
    private val api: ApiService,
    private val json: Json,
    private val userId: String = DEMO_USER,
) : VideoRepository {

    override suspend fun getCatalog(): List<Video> {
        val text = withContext(Dispatchers.IO) { api.getCatalog().use { it.string() } }
        return decodeList(json, text, Video.serializer())
    }

    override suspend fun getProgress(videoId: String): Progress? {
        val response = api.getProgress(userId, videoId)
        return when {
            response.code() == 404 -> null
            response.isSuccessful -> response.body()
            else -> throw HttpException(response)
        }
    }

    override suspend fun getContinueWatching(): List<Progress> {
        val text = withContext(Dispatchers.IO) { api.listProgress(userId).use { it.string() } }
        return decodeList(json, text, Progress.serializer())
    }

    override suspend fun saveProgress(videoId: String, positionMs: Long, durationMs: Long) {
        val response = api.putProgress(userId, videoId, ProgressBody(positionMs, durationMs))
        if (!response.isSuccessful) throw HttpException(response)
    }
}

/** Decodes a JSON array; blank input or a JSON `null` yields an empty list. */
fun <T> decodeList(json: Json, text: String, serializer: KSerializer<T>): List<T> {
    val trimmed = text.trim()
    if (trimmed.isEmpty() || trimmed == "null") return emptyList()
    return json.decodeFromString(ListSerializer(serializer), trimmed)
}
