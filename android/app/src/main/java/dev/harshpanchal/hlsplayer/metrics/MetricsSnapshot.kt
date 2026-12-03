package dev.harshpanchal.hlsplayer.metrics

/** Immutable view of the playback metrics at one point in time. */
data class MetricsSnapshot(
    /** Time from play request to first rendered frame, or -1 if not yet known. */
    val startupMs: Long = -1L,
    /** Declared bitrate of the current video variant (Format.bitrate), not measured throughput. */
    val bitrateKbps: Int = 0,
    val width: Int = 0,
    val height: Int = 0,
    val switches: Int = 0,
    val rebuffers: Int = 0,
    val rebufferMs: Long = 0L,
    val dropped: Int = 0,
    /** Time spent actually playing (closed intervals only; see PlaybackMetrics.onPlaybackStopped). */
    val playedMs: Long = 0L,
    /** Last bandwidth estimate in kbps, or -1 if none was reported. */
    val estKbps: Long = -1L,
)

/** Values from Media3's PlaybackStatsListener, logged as a cross-check. -1 means unset. */
data class CrossCheck(
    val joinMs: Long = -1L,
    val rebuffers: Int = -1,
    val rebufferMs: Long = -1L,
)
