package dev.harshpanchal.hlsplayer

import java.net.URI

/** A request to open the player, from a `hlsplayer://play/{videoId}?autoplay_s=N` deep link. */
data class PlayRequest(val videoId: String, val autoplaySeconds: Int?)

object DeepLinkParser {
    /** Returns null for anything that is not a well-formed play link. */
    fun parse(data: String?): PlayRequest? {
        if (data.isNullOrBlank()) return null
        val uri = try {
            URI(data)
        } catch (e: Exception) {
            return null
        }
        if (uri.scheme != "hlsplayer" || uri.host != "play") return null
        val videoId = uri.path?.removePrefix("/")?.takeIf { it.isNotEmpty() && !it.contains('/') }
            ?: return null
        val autoplay = uri.rawQuery
            ?.split('&')
            ?.map { it.split('=', limit = 2) }
            ?.firstOrNull { it.size == 2 && it[0] == "autoplay_s" }
            ?.get(1)
            ?.toIntOrNull()
            ?.takeIf { it > 0 }
        return PlayRequest(videoId, autoplay)
    }
}
