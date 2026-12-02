package dev.harshpanchal.hlsplayer.ui.player

import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import dev.harshpanchal.hlsplayer.data.Video
import dev.harshpanchal.hlsplayer.metrics.MetricsAnalyticsListener
import dev.harshpanchal.hlsplayer.metrics.MonotonicClock
import dev.harshpanchal.hlsplayer.metrics.PlaybackMetrics

/**
 * Owns one ExoPlayer plus its metrics for a single playback. Created by the player screen,
 * released exactly once via [release] (idempotent), which also logs the HLSMETRIC summary line.
 * Must be used from the main thread.
 *
 * @param onPause called when playback is paused or ends, with (positionMs, durationMs).
 */
@OptIn(UnstableApi::class)
class PlayerSession(
    context: Context,
    private val video: Video,
    startPositionMs: Long,
    private val onPause: (positionMs: Long, durationMs: Long) -> Unit,
) {
    val metrics = PlaybackMetrics(MonotonicClock)
    val analytics = MetricsAnalyticsListener(video.id, metrics)

    val player: ExoPlayer = ExoPlayer.Builder(context.applicationContext).build()

    private var released = false
    private var lastPositionMs = 0L
    private var lastDurationMs = 0L

    init {
        player.setAudioAttributes(AudioAttributes.DEFAULT, /* handleAudioFocus = */ true)
        player.setHandleAudioBecomingNoisy(true)
        player.addAnalyticsListener(analytics)
        player.addListener(object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (!playWhenReady) onPause(positionMs(), durationMs())
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) onPause(positionMs(), durationMs())
            }
        })
        player.setMediaItem(MediaItem.fromUri(video.hlsUrl), startPositionMs)
        player.prepare()
        player.playWhenReady = true
    }

    val isPlaying: Boolean get() = !released && player.isPlaying

    fun positionMs(): Long {
        if (!released) lastPositionMs = player.currentPosition
        return lastPositionMs
    }

    fun durationMs(): Long {
        if (!released) {
            val d = player.duration
            lastDurationMs = if (d == C.TIME_UNSET || d <= 0L) video.durationMs else d
        }
        return lastDurationMs
    }

    fun pause() {
        if (!released) player.pause()
    }

    fun release() {
        if (released) return
        positionMs()
        durationMs()
        released = true
        analytics.logSummary()
        player.release()
    }
}
