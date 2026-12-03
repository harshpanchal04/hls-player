package dev.harshpanchal.hlsplayer.metrics

/**
 * Pure-Kotlin playback metrics collector. No Android dependencies. Every method that depends on
 * time takes it as an argument, in one consistent millisecond time base (the caller uses
 * elapsed-realtime, which is what Media3's EventTime.realtimeMs reports).
 * Not thread-safe: call from a single thread (the player's application thread).
 *
 * Definitions:
 * - startup: first frame rendered minus first play request.
 * - bitrate switch: a video format change whose bitrate differs from the previous format.
 *   The first format is never a switch.
 * - rebuffer: a BUFFERING that starts once playback is steady (first frame rendered and a
 *   READY seen), and is not caused by a seek. Its duration runs until the next READY, or until
 *   [onPlaybackStopped] closes it (ended, idle, or summary time).
 */
class PlaybackMetrics {

    private var playRequestedAtMs = UNSET
    private var startupMs = -1L

    private var firstFrameRendered = false
    private var ready = false
    private var steady = false

    private var hasFormat = false
    private var bitrateBps = 0
    private var width = 0
    private var height = 0

    private var switches = 0
    private var rebuffers = 0
    private var rebufferMs = 0L
    private var dropped = 0
    private var estKbps = -1L

    private var buffering = false
    private var bufferingIsRebuffer = false
    private var bufferingStartedAtMs = 0L

    private var playingSinceMs = UNSET
    private var playedMs = 0L

    private var seekMarkedAtMs = UNSET

    /** First call wins; later calls do not reset startup timing. */
    fun onPlayRequested(nowMs: Long) {
        if (playRequestedAtMs == UNSET) playRequestedAtMs = nowMs
    }

    fun onFirstFrameRendered(nowMs: Long) {
        if (firstFrameRendered) return
        firstFrameRendered = true
        if (playRequestedAtMs != UNSET) startupMs = nowMs - playRequestedAtMs
        if (ready) steady = true
    }

    fun onVideoFormatChanged(bitrateBps: Int, width: Int, height: Int) {
        if (hasFormat && bitrateBps != this.bitrateBps) switches++
        hasFormat = true
        this.bitrateBps = bitrateBps
        this.width = width
        this.height = height
    }

    /**
     * Marks that the next buffering is caused by a seek. In Media3 1.4 a seek from READY masks the
     * state to BUFFERING immediately, so the mark is normally consumed at once; it expires after
     * [SEEK_WINDOW_MS] as a safety net when no BUFFERING follows. A seek during an open buffering
     * interval changes nothing: the interval keeps its classification.
     */
    fun onSeekStarted(nowMs: Long) {
        if (buffering) return
        seekMarkedAtMs = nowMs
    }

    fun onBufferingStarted(nowMs: Long) {
        if (buffering) return
        val seekInduced = seekMarkedAtMs != UNSET && nowMs - seekMarkedAtMs <= SEEK_WINDOW_MS
        seekMarkedAtMs = UNSET
        buffering = true
        ready = false
        bufferingStartedAtMs = nowMs
        bufferingIsRebuffer = steady && !seekInduced
        if (bufferingIsRebuffer) rebuffers++
    }

    fun onReady(nowMs: Long) {
        closeBuffering(nowMs)
        ready = true
        if (firstFrameRendered) steady = true
    }

    /**
     * Playback ended, went idle, or is being summarised: closes any open buffering interval
     * (adding its elapsed time if it was a rebuffer) and any open playing interval.
     */
    fun onPlaybackStopped(nowMs: Long) {
        closeBuffering(nowMs)
        ready = false
        closePlaying(nowMs)
    }

    fun onIsPlayingChanged(isPlaying: Boolean, nowMs: Long) {
        if (isPlaying) {
            if (playingSinceMs == UNSET) playingSinceMs = nowMs
        } else {
            closePlaying(nowMs)
        }
    }

    fun onBandwidthEstimate(bitrateEstimateBps: Long) {
        estKbps = bitrateEstimateBps / 1000
    }

    fun onDroppedFrames(count: Int) {
        if (count > 0) dropped += count
    }

    /** Sets the dropped total from an authoritative source (decoder counters); never lowers it. */
    fun onDroppedFramesTotal(total: Int) {
        if (total > dropped) dropped = total
    }

    fun snapshot(): MetricsSnapshot = MetricsSnapshot(
        startupMs = startupMs,
        bitrateKbps = bitrateBps / 1000,
        width = width,
        height = height,
        switches = switches,
        rebuffers = rebuffers,
        rebufferMs = rebufferMs,
        dropped = dropped,
        playedMs = playedMs,
        estKbps = estKbps,
    )

    private fun closeBuffering(nowMs: Long) {
        if (!buffering) return
        if (bufferingIsRebuffer) rebufferMs += nowMs - bufferingStartedAtMs
        buffering = false
        bufferingIsRebuffer = false
    }

    private fun closePlaying(nowMs: Long) {
        if (playingSinceMs == UNSET) return
        playedMs += nowMs - playingSinceMs
        playingSinceMs = UNSET
    }

    companion object {
        const val SEEK_WINDOW_MS = 2_000L
        private const val UNSET = -1L
    }
}
