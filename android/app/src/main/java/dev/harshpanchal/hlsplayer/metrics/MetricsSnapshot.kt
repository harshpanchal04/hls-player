package dev.harshpanchal.hlsplayer.metrics

/** Immutable view of the playback metrics at one point in time. */
data class MetricsSnapshot(
    /** Time from play request to first rendered frame, or -1 if not yet known. */
    val startupMs: Long = -1L,
    val bitrateKbps: Int = 0,
    val width: Int = 0,
    val height: Int = 0,
    val switches: Int = 0,
    val rebuffers: Int = 0,
    val rebufferMs: Long = 0L,
    val dropped: Int = 0,
)
