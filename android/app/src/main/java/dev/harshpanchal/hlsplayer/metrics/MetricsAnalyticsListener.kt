package dev.harshpanchal.hlsplayer.metrics

import android.util.Log
import androidx.media3.common.Format
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.analytics.AnalyticsListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Thin adapter from Media3 callbacks to [PlaybackMetrics]. All timestamps come from
 * EventTime.realtimeMs (elapsed realtime). Logs one HLSMETRIC line per change and exposes the
 * latest snapshot for the stats overlay.
 */
@OptIn(UnstableApi::class)
class MetricsAnalyticsListener(
    private val videoId: String,
    private val metrics: PlaybackMetrics,
    private val sink: (String) -> Unit = { Log.i(MetricsLogFormat.TAG, it) },
) : AnalyticsListener {

    private val _snapshot = MutableStateFlow(metrics.snapshot())
    val snapshot: StateFlow<MetricsSnapshot> = _snapshot.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)

    /** Error code name of the last playback error, or null. */
    val error: StateFlow<String?> = _error.asStateFlow()

    private var playRequestLogged = false
    private var summaryLogged = false

    /** Call right before playWhenReady = true, with SystemClock.elapsedRealtime(). */
    fun playRequested(nowMs: Long) {
        if (playRequestLogged) return
        playRequestLogged = true
        metrics.onPlayRequested(nowMs)
        emit("play_requested")
    }

    fun clearError() {
        _error.value = null
    }

    override fun onRenderedFirstFrame(
        eventTime: AnalyticsListener.EventTime,
        output: Any,
        renderTimeMs: Long,
    ) {
        metrics.onFirstFrameRendered(eventTime.realtimeMs)
        emit("first_frame")
    }

    override fun onVideoInputFormatChanged(
        eventTime: AnalyticsListener.EventTime,
        format: Format,
        decoderReuseEvaluation: DecoderReuseEvaluation?,
    ) {
        // Format.bitrate already falls back from peak to average bitrate.
        metrics.onVideoFormatChanged(maxOf(format.bitrate, 0), maxOf(format.width, 0), maxOf(format.height, 0))
        emit("format_changed")
    }

    override fun onPlaybackStateChanged(eventTime: AnalyticsListener.EventTime, state: Int) {
        val now = eventTime.realtimeMs
        when (state) {
            Player.STATE_BUFFERING -> {
                metrics.onBufferingStarted(now)
                emit("buffering_start")
            }
            Player.STATE_READY -> {
                metrics.onReady(now)
                emit("ready")
            }
            Player.STATE_ENDED -> {
                metrics.onPlaybackStopped(now)
                emit("ended")
            }
            Player.STATE_IDLE -> {
                metrics.onPlaybackStopped(now)
                emit("idle")
            }
        }
    }

    override fun onIsPlayingChanged(eventTime: AnalyticsListener.EventTime, isPlaying: Boolean) {
        metrics.onIsPlayingChanged(isPlaying, eventTime.realtimeMs)
        _snapshot.value = metrics.snapshot()
    }

    override fun onBandwidthEstimate(
        eventTime: AnalyticsListener.EventTime,
        totalLoadTimeMs: Int,
        totalBytesLoaded: Long,
        bitrateEstimate: Long,
    ) {
        // Frequent; update state for the overlay but do not log a line per estimate.
        metrics.onBandwidthEstimate(bitrateEstimate)
        _snapshot.value = metrics.snapshot()
    }

    override fun onDroppedVideoFrames(
        eventTime: AnalyticsListener.EventTime,
        droppedFrames: Int,
        elapsedMs: Long,
    ) {
        metrics.onDroppedFrames(droppedFrames)
        emit("dropped_frames")
    }

    override fun onPositionDiscontinuity(
        eventTime: AnalyticsListener.EventTime,
        oldPosition: Player.PositionInfo,
        newPosition: Player.PositionInfo,
        reason: Int,
    ) {
        if (reason == Player.DISCONTINUITY_REASON_SEEK) {
            metrics.onSeekStarted(eventTime.realtimeMs)
            emit("seek")
        }
    }

    override fun onPlayerError(eventTime: AnalyticsListener.EventTime, error: PlaybackException) {
        val code = error.errorCodeName
        _error.value = code
        emit("error", " code=$code")
    }

    /**
     * Closes open intervals and logs the final summary line once; later calls are ignored.
     *
     * @param droppedFrames authoritative dropped-frame total from the decoder counters, if known
     * @param completed true only when a measurement run reached its target playback time
     */
    fun logSummary(
        nowMs: Long,
        completed: Boolean,
        droppedFrames: Int? = null,
        crossCheck: CrossCheck = CrossCheck(),
    ) {
        if (summaryLogged) return
        summaryLogged = true
        metrics.onPlaybackStopped(nowMs)
        if (droppedFrames != null) metrics.onDroppedFramesTotal(droppedFrames)
        val snap = metrics.snapshot()
        _snapshot.value = snap
        sink(MetricsLogFormat.summary(videoId, snap, completed, crossCheck))
    }

    private fun emit(event: String, tail: String = "") {
        val snap = metrics.snapshot()
        _snapshot.value = snap
        sink(MetricsLogFormat.line(event, videoId, snap, tail))
    }
}
