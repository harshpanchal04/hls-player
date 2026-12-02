package dev.harshpanchal.hlsplayer.metrics

import android.util.Log
import androidx.media3.common.Format
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.analytics.AnalyticsListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Thin adapter from Media3 callbacks to [PlaybackMetrics]. Logs one HLSMETRIC line per change and
 * exposes the latest snapshot for the stats overlay.
 */
@OptIn(UnstableApi::class)
class MetricsAnalyticsListener(
    private val videoId: String,
    private val metrics: PlaybackMetrics,
    private val sink: (String) -> Unit = { Log.i(MetricsLogFormat.TAG, it) },
) : AnalyticsListener {

    private val _snapshot = MutableStateFlow(metrics.snapshot())
    val snapshot: StateFlow<MetricsSnapshot> = _snapshot.asStateFlow()

    private var playRequestLogged = false
    private var summaryLogged = false

    override fun onPlayWhenReadyChanged(
        eventTime: AnalyticsListener.EventTime,
        playWhenReady: Boolean,
        reason: Int,
    ) {
        if (playWhenReady && !playRequestLogged) {
            playRequestLogged = true
            metrics.onPlayRequested()
            emit("play_requested")
        }
    }

    override fun onRenderedFirstFrame(
        eventTime: AnalyticsListener.EventTime,
        output: Any,
        renderTimeMs: Long,
    ) {
        metrics.onFirstFrameRendered()
        emit("first_frame")
    }

    override fun onVideoInputFormatChanged(
        eventTime: AnalyticsListener.EventTime,
        format: Format,
        decoderReuseEvaluation: DecoderReuseEvaluation?,
    ) {
        val bitrate = when {
            format.bitrate > 0 -> format.bitrate
            format.averageBitrate > 0 -> format.averageBitrate
            format.peakBitrate > 0 -> format.peakBitrate
            else -> 0
        }
        metrics.onVideoFormatChanged(bitrate, maxOf(format.width, 0), maxOf(format.height, 0))
        emit("format_changed")
    }

    override fun onPlaybackStateChanged(eventTime: AnalyticsListener.EventTime, state: Int) {
        when (state) {
            Player.STATE_BUFFERING -> {
                metrics.onBufferingStarted()
                emit("buffering_start")
            }
            Player.STATE_READY -> {
                metrics.onReady()
                emit("ready")
            }
        }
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
            metrics.onSeekStarted()
            emit("seek")
        }
    }

    /** Logs the final summary line once; later calls are ignored. */
    fun logSummary() {
        if (summaryLogged) return
        summaryLogged = true
        emit("summary")
    }

    private fun emit(event: String) {
        val snap = metrics.snapshot()
        _snapshot.value = snap
        sink(MetricsLogFormat.line(event, videoId, snap))
    }
}
