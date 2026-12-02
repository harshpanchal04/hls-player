package dev.harshpanchal.hlsplayer.metrics

/**
 * Pure-Kotlin playback metrics collector. No Android dependencies; all time comes from [clock].
 * Not thread-safe: call from a single thread (the player's application thread).
 *
 * Definitions:
 * - startup: first frame rendered minus first play request.
 * - bitrate switch: a video format change whose bitrate differs from the previous format.
 *   The first format is never a switch.
 * - rebuffer: a BUFFERING that starts once playback is steady (first frame rendered and a
 *   READY seen), and is not caused by a seek. Its duration runs until the next READY.
 */
class PlaybackMetrics(private val clock: Clock) {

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

    private var buffering = false
    private var bufferingIsRebuffer = false
    private var bufferingStartedAtMs = 0L

    private var seekMarkedAtMs = UNSET

    /** First call wins; later calls (pause then play) do not reset startup timing. */
    fun onPlayRequested() {
        if (playRequestedAtMs == UNSET) playRequestedAtMs = clock.nowMs()
    }

    fun onFirstFrameRendered() {
        if (firstFrameRendered) return
        firstFrameRendered = true
        if (playRequestedAtMs != UNSET) startupMs = clock.nowMs() - playRequestedAtMs
        if (ready) steady = true
    }

    fun onVideoFormatChanged(bitrateBps: Int, width: Int, height: Int) {
        if (hasFormat && bitrateBps != this.bitrateBps) switches++
        hasFormat = true
        this.bitrateBps = bitrateBps
        this.width = width
        this.height = height
    }

    /** Marks that the next buffering is caused by a seek. The mark expires after [SEEK_WINDOW_MS]. */
    fun onSeekStarted() {
        if (buffering) return
        seekMarkedAtMs = clock.nowMs()
    }

    fun onBufferingStarted() {
        if (buffering) return
        val now = clock.nowMs()
        val seekInduced = seekMarkedAtMs != UNSET && now - seekMarkedAtMs <= SEEK_WINDOW_MS
        seekMarkedAtMs = UNSET
        buffering = true
        ready = false
        bufferingStartedAtMs = now
        bufferingIsRebuffer = steady && !seekInduced
        if (bufferingIsRebuffer) rebuffers++
    }

    fun onReady() {
        if (buffering) {
            if (bufferingIsRebuffer) rebufferMs += clock.nowMs() - bufferingStartedAtMs
            buffering = false
            bufferingIsRebuffer = false
        }
        ready = true
        if (firstFrameRendered) steady = true
    }

    fun onDroppedFrames(count: Int) {
        if (count > 0) dropped += count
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
    )

    companion object {
        const val SEEK_WINDOW_MS = 2_000L
        private const val UNSET = -1L
    }
}
