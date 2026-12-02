package dev.harshpanchal.hlsplayer.metrics

/** Formats the single-line, key=value HLSMETRIC log record that scripts parse. */
object MetricsLogFormat {
    const val TAG = "HLSMETRIC"

    fun line(event: String, videoId: String, s: MetricsSnapshot): String {
        val safeVideo = videoId.replace(Regex("\\s+"), "_")
        return "$TAG event=$event video=$safeVideo startup_ms=${s.startupMs} " +
            "bitrate_kbps=${s.bitrateKbps} height=${s.height} switches=${s.switches} " +
            "rebuffers=${s.rebuffers} rebuffer_ms=${s.rebufferMs} dropped=${s.dropped}"
    }
}
