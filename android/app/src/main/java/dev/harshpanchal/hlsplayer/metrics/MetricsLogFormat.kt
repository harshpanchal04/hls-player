package dev.harshpanchal.hlsplayer.metrics

/** Formats the single-line, key=value HLSMETRIC log record that scripts parse. */
object MetricsLogFormat {
    const val TAG = "HLSMETRIC"

    /** [tail] is appended verbatim and must start with a space (for example " code=X"). */
    fun line(event: String, videoId: String, s: MetricsSnapshot, tail: String = ""): String {
        val safeVideo = videoId.replace(Regex("\\s+"), "_")
        return "$TAG event=$event video=$safeVideo startup_ms=${s.startupMs} " +
            "bitrate_kbps=${s.bitrateKbps} height=${s.height} switches=${s.switches} " +
            "rebuffers=${s.rebuffers} rebuffer_ms=${s.rebufferMs} dropped=${s.dropped}" + tail
    }

    /**
     * The summary line adds played_ms, completed, est_kbps and the PlaybackStatsListener
     * cross-check. completed is true only when a measurement run reached its target playback time.
     */
    fun summary(
        videoId: String,
        s: MetricsSnapshot,
        completed: Boolean,
        crossCheck: CrossCheck = CrossCheck(),
    ): String = line(
        "summary", videoId, s,
        " played_ms=${s.playedMs} completed=$completed est_kbps=${s.estKbps}" +
            " ps_join_ms=${crossCheck.joinMs} ps_rebuffers=${crossCheck.rebuffers}" +
            " ps_rebuffer_ms=${crossCheck.rebufferMs}",
    )
}
