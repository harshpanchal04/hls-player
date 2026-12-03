package dev.harshpanchal.hlsplayer.metrics

import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class PlaybackMetricsTest {

    private lateinit var metrics: PlaybackMetrics
    private var now = 1_000L

    private fun advance(ms: Long) {
        now += ms
    }

    @Before
    fun setUp() {
        metrics = PlaybackMetrics()
        now = 1_000L
    }

    /** Initial buffering, READY, then first frame: playback is now steady. */
    private fun startPlayback() {
        metrics.onPlayRequested(now)
        metrics.onBufferingStarted(now)
        advance(400)
        metrics.onReady(now)
        metrics.onFirstFrameRendered(now)
    }

    @Test
    fun startupIsFirstFrameMinusPlayRequested() {
        metrics.onPlayRequested(now)
        advance(750)
        metrics.onFirstFrameRendered(now)
        assertEquals(750L, metrics.snapshot().startupMs)
    }

    @Test
    fun startupIsMinusOneUntilFirstFrame() {
        metrics.onPlayRequested(now)
        advance(100)
        assertEquals(-1L, metrics.snapshot().startupMs)
    }

    @Test
    fun secondPlayRequestDoesNotResetStartup() {
        metrics.onPlayRequested(now)
        advance(300)
        metrics.onPlayRequested(now)
        advance(200)
        metrics.onFirstFrameRendered(now)
        assertEquals(500L, metrics.snapshot().startupMs)
    }

    @Test
    fun firstFormatIsNotASwitch() {
        metrics.onVideoFormatChanged(800_000, 640, 360)
        val s = metrics.snapshot()
        assertEquals(0, s.switches)
        assertEquals(800, s.bitrateKbps)
        assertEquals(360, s.height)
        assertEquals(640, s.width)
    }

    @Test
    fun sameBitrateIsNotASwitch() {
        metrics.onVideoFormatChanged(800_000, 640, 360)
        metrics.onVideoFormatChanged(800_000, 640, 360)
        assertEquals(0, metrics.snapshot().switches)
    }

    @Test
    fun differentBitrateIsASwitch() {
        metrics.onVideoFormatChanged(800_000, 640, 360)
        metrics.onVideoFormatChanged(2_500_000, 1280, 720)
        metrics.onVideoFormatChanged(800_000, 640, 360)
        val s = metrics.snapshot()
        assertEquals(2, s.switches)
        assertEquals(800, s.bitrateKbps)
    }

    @Test
    fun initialBufferingIsNotARebuffer() {
        metrics.onPlayRequested(now)
        metrics.onBufferingStarted(now)
        advance(500)
        metrics.onReady(now)
        metrics.onFirstFrameRendered(now)
        val s = metrics.snapshot()
        assertEquals(0, s.rebuffers)
        assertEquals(0L, s.rebufferMs)
    }

    @Test
    fun bufferingBeforeFirstFrameIsNotARebufferEvenAfterReady() {
        metrics.onPlayRequested(now)
        metrics.onBufferingStarted(now)
        metrics.onReady(now)
        // Stalls again before any frame was rendered.
        metrics.onBufferingStarted(now)
        advance(300)
        metrics.onReady(now)
        assertEquals(0, metrics.snapshot().rebuffers)
    }

    @Test
    fun firstFrameBeforeReadyStillMakesPlaybackSteady() {
        metrics.onPlayRequested(now)
        metrics.onBufferingStarted(now)
        advance(100)
        metrics.onFirstFrameRendered(now) // first frame arrives while still BUFFERING
        advance(50)
        metrics.onReady(now)

        advance(2_000)
        metrics.onBufferingStarted(now)
        advance(400)
        metrics.onReady(now)

        val s = metrics.snapshot()
        assertEquals(1, s.rebuffers)
        assertEquals(400L, s.rebufferMs)
    }

    @Test
    fun seekInducedBufferingIsNotARebuffer() {
        startPlayback()
        metrics.onSeekStarted(now)
        metrics.onBufferingStarted(now)
        advance(800)
        metrics.onReady(now)
        val s = metrics.snapshot()
        assertEquals(0, s.rebuffers)
        assertEquals(0L, s.rebufferMs)
    }

    @Test
    fun bufferingAfterSeekIsCountedOnceSeekIsConsumed() {
        startPlayback()
        metrics.onSeekStarted(now)
        metrics.onBufferingStarted(now)
        metrics.onReady(now)
        advance(10_000)
        metrics.onBufferingStarted(now)
        advance(250)
        metrics.onReady(now)
        val s = metrics.snapshot()
        assertEquals(1, s.rebuffers)
        assertEquals(250L, s.rebufferMs)
    }

    @Test
    fun staleSeekMarkExpires() {
        startPlayback()
        // Safety net: Media3 1.4 masks seekTo from READY to BUFFERING immediately, so the mark is
        // normally consumed at once. If no BUFFERING follows, the mark must not swallow a later stall.
        metrics.onSeekStarted(now)
        advance(PlaybackMetrics.SEEK_WINDOW_MS + 1)
        metrics.onBufferingStarted(now)
        advance(100)
        metrics.onReady(now)
        assertEquals(1, metrics.snapshot().rebuffers)
    }

    @Test
    fun seekDuringRebufferKeepsOneRebufferWithFullDuration() {
        startPlayback()
        advance(5_000)
        metrics.onBufferingStarted(now) // rebuffer 1
        advance(300)
        metrics.onSeekStarted(now) // user seeks while stalled: same interval, nothing new
        advance(700)
        metrics.onReady(now)
        val s = metrics.snapshot()
        assertEquals(1, s.rebuffers)
        assertEquals(1_000L, s.rebufferMs)

        // The seek did not leave a mark behind that would hide the next real stall.
        advance(100)
        metrics.onBufferingStarted(now)
        advance(50)
        metrics.onReady(now)
        assertEquals(2, metrics.snapshot().rebuffers)
    }

    @Test
    fun rebufferCountAndDurationAccumulate() {
        startPlayback()

        advance(5_000)
        metrics.onBufferingStarted(now)
        advance(1_200)
        metrics.onReady(now)

        advance(8_000)
        metrics.onBufferingStarted(now)
        advance(300)
        metrics.onReady(now)

        val s = metrics.snapshot()
        assertEquals(2, s.rebuffers)
        assertEquals(1_500L, s.rebufferMs)
    }

    @Test
    fun rebufferWorksWhenReadyArrivesBeforeFirstFrame() {
        metrics.onPlayRequested(now)
        metrics.onBufferingStarted(now)
        metrics.onReady(now)
        advance(50)
        metrics.onFirstFrameRendered(now)

        advance(2_000)
        metrics.onBufferingStarted(now)
        advance(400)
        metrics.onReady(now)

        val s = metrics.snapshot()
        assertEquals(1, s.rebuffers)
        assertEquals(400L, s.rebufferMs)
    }

    @Test
    fun duplicateBufferingEventDoesNotDoubleCount() {
        startPlayback()
        metrics.onBufferingStarted(now)
        metrics.onBufferingStarted(now)
        advance(100)
        metrics.onReady(now)
        assertEquals(1, metrics.snapshot().rebuffers)
    }

    @Test
    fun summaryTakenMidStallIncludesElapsedStallTime() {
        startPlayback()
        advance(3_000)
        metrics.onBufferingStarted(now)
        advance(1_800)
        metrics.onPlaybackStopped(now) // what logSummary does before snapshotting
        val s = metrics.snapshot()
        assertEquals(1, s.rebuffers)
        assertEquals(1_800L, s.rebufferMs)
    }

    @Test
    fun endedClosesStallAndEndedTimeIsExcluded() {
        startPlayback()
        advance(1_000)
        metrics.onBufferingStarted(now) // rebuffer 1
        advance(100)
        metrics.onPlaybackStopped(now) // ENDED
        advance(5_000) // time spent ended: must not count
        metrics.onBufferingStarted(now) // rebuffer 2 (replay)
        advance(200)
        metrics.onReady(now)
        val s = metrics.snapshot()
        assertEquals(2, s.rebuffers)
        assertEquals(300L, s.rebufferMs)
    }

    @Test
    fun stoppedDuringInitialBufferingAddsNothing() {
        metrics.onPlayRequested(now)
        metrics.onBufferingStarted(now)
        advance(900)
        metrics.onPlaybackStopped(now)
        val s = metrics.snapshot()
        assertEquals(0, s.rebuffers)
        assertEquals(0L, s.rebufferMs)
    }

    @Test
    fun playedMsAccumulatesClosedPlayingIntervals() {
        metrics.onIsPlayingChanged(true, now)
        advance(4_000)
        metrics.onIsPlayingChanged(false, now)
        advance(1_000)
        metrics.onIsPlayingChanged(true, now)
        advance(2_000)
        metrics.onPlaybackStopped(now)
        assertEquals(6_000L, metrics.snapshot().playedMs)
    }

    @Test
    fun droppedFramesAccumulateAndTotalNeverLowersCount() {
        metrics.onDroppedFrames(3)
        metrics.onDroppedFrames(4)
        metrics.onDroppedFrames(0)
        assertEquals(7, metrics.snapshot().dropped)
        metrics.onDroppedFramesTotal(5)
        assertEquals(7, metrics.snapshot().dropped)
        metrics.onDroppedFramesTotal(12)
        assertEquals(12, metrics.snapshot().dropped)
    }

    @Test
    fun bandwidthEstimateIsReportedInKbps() {
        assertEquals(-1L, metrics.snapshot().estKbps)
        metrics.onBandwidthEstimate(3_500_000)
        assertEquals(3_500L, metrics.snapshot().estKbps)
    }

    @Test
    fun summaryReflectsEverything() {
        metrics.onPlayRequested(now)
        metrics.onBufferingStarted(now)
        advance(600)
        metrics.onReady(now)
        metrics.onVideoFormatChanged(800_000, 640, 360)
        metrics.onFirstFrameRendered(now)
        metrics.onIsPlayingChanged(true, now)
        advance(3_000)
        metrics.onVideoFormatChanged(2_500_000, 1280, 720)
        advance(2_000)
        metrics.onBufferingStarted(now)
        metrics.onIsPlayingChanged(false, now)
        advance(700)
        metrics.onReady(now)
        metrics.onDroppedFrames(5)
        metrics.onBandwidthEstimate(4_000_000)
        metrics.onPlaybackStopped(now)

        assertEquals(
            MetricsSnapshot(
                startupMs = 600L,
                bitrateKbps = 2_500,
                width = 1280,
                height = 720,
                switches = 1,
                rebuffers = 1,
                rebufferMs = 700L,
                dropped = 5,
                playedMs = 5_000L,
                estKbps = 4_000L,
            ),
            metrics.snapshot(),
        )
    }
}
