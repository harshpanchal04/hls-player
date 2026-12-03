package dev.harshpanchal.hlsplayer.ui.player

import android.content.Context
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.PlaybackStatsListener
import dev.harshpanchal.hlsplayer.data.Video
import dev.harshpanchal.hlsplayer.metrics.CrossCheck
import dev.harshpanchal.hlsplayer.metrics.MetricsAnalyticsListener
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
    val metrics = PlaybackMetrics()
    val analytics = MetricsAnalyticsListener(video.id, metrics)

    // Cross-check only: Media3's own session statistics, logged next to our numbers.
    private val platformStats = PlaybackStatsListener(/* keepHistory = */ false, /* callback = */ null)

    val player: ExoPlayer = ExoPlayer.Builder(context.applicationContext).build()

    private var released = false
    private var lastPositionMs = 0L
    private var lastDurationMs = 0L

    init {
        player.setAudioAttributes(AudioAttributes.DEFAULT, /* handleAudioFocus = */ true)
        player.setHandleAudioBecomingNoisy(true)
        player.addAnalyticsListener(analytics)
        player.addAnalyticsListener(platformStats)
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
        // Startup is measured from here, on the same clock base as EventTime.realtimeMs.
        analytics.playRequested(SystemClock.elapsedRealtime())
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

    /** Re-prepares after a playback error. */
    fun retry() {
        if (released) return
        analytics.clearError()
        player.prepare()
    }

    /** @param completed true only when a measurement run reached its target playback time. */
    fun release(completed: Boolean = false) {
        if (released) return
        positionMs()
        durationMs()
        released = true

        val dropped = player.videoDecoderCounters?.let {
            it.ensureUpdated()
            it.droppedBufferCount
        }
        val stats = platformStats.combinedPlaybackStats
        val crossCheck = CrossCheck(
            joinMs = stats.meanJoinTimeMs.let { if (it == C.TIME_UNSET) -1L else it },
            rebuffers = stats.totalRebufferCount,
            rebufferMs = stats.totalRebufferTimeMs,
        )
        analytics.logSummary(SystemClock.elapsedRealtime(), completed, dropped, crossCheck)
        player.release()
    }
}
