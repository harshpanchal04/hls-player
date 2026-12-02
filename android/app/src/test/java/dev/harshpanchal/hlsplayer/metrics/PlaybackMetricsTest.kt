package dev.harshpanchal.hlsplayer.metrics

import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class PlaybackMetricsTest {

    private class FakeClock(var now: Long = 1_000L) : Clock {
        override fun nowMs(): Long = now
        fun advance(ms: Long) {
            now += ms
        }
    }

    private lateinit var clock: FakeClock
    private lateinit var metrics: PlaybackMetrics

    @Before
    fun setUp() {
        clock = FakeClock()
        metrics = PlaybackMetrics(clock)
    }

    /** Initial buffering, READY, then first frame: playback is now steady. */
    private fun startPlayback() {
        metrics.onPlayRequested()
        metrics.onBufferingStarted()
        clock.advance(400)
        metrics.onReady()
        metrics.onFirstFrameRendered()
    }

    @Test
    fun startupIsFirstFrameMinusPlayRequested() {
        metrics.onPlayRequested()
        clock.advance(750)
        metrics.onFirstFrameRendered()
        assertEquals(750L, metrics.snapshot().startupMs)
    }

    @Test
    fun startupIsMinusOneUntilFirstFrame() {
        metrics.onPlayRequested()
        clock.advance(100)
        assertEquals(-1L, metrics.snapshot().startupMs)
    }

    @Test
    fun secondPlayRequestDoesNotResetStartup() {
        metrics.onPlayRequested()
        clock.advance(300)
        metrics.onPlayRequested()
        clock.advance(200)
        metrics.onFirstFrameRendered()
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
        metrics.onPlayRequested()
        metrics.onBufferingStarted()
        clock.advance(500)
        metrics.onReady()
        metrics.onFirstFrameRendered()
        val s = metrics.snapshot()
        assertEquals(0, s.rebuffers)
        assertEquals(0L, s.rebufferMs)
    }

    @Test
    fun bufferingBeforeFirstFrameIsNotARebufferEvenAfterReady() {
        metrics.onPlayRequested()
        metrics.onBufferingStarted()
        metrics.onReady()
        // Stalls again before any frame was rendered.
        metrics.onBufferingStarted()
        clock.advance(300)
        metrics.onReady()
        assertEquals(0, metrics.snapshot().rebuffers)
    }

    @Test
    fun seekInducedBufferingIsNotARebuffer() {
        startPlayback()
        metrics.onSeekStarted()
        metrics.onBufferingStarted()
        clock.advance(800)
        metrics.onReady()
        val s = metrics.snapshot()
        assertEquals(0, s.rebuffers)
        assertEquals(0L, s.rebufferMs)
    }

    @Test
    fun bufferingAfterSeekIsCountedOnceSeekIsConsumed() {
        startPlayback()
        metrics.onSeekStarted()
        metrics.onBufferingStarted()
        metrics.onReady()
        clock.advance(10_000)
        metrics.onBufferingStarted()
        clock.advance(250)
        metrics.onReady()
        val s = metrics.snapshot()
        assertEquals(1, s.rebuffers)
        assertEquals(250L, s.rebufferMs)
    }

    @Test
    fun staleSeekMarkExpires() {
        startPlayback()
        metrics.onSeekStarted() // seek inside the buffer: no BUFFERING follows
        clock.advance(PlaybackMetrics.SEEK_WINDOW_MS + 1)
        metrics.onBufferingStarted()
        clock.advance(100)
        metrics.onReady()
        assertEquals(1, metrics.snapshot().rebuffers)
    }

    @Test
    fun rebufferCountAndDurationAccumulate() {
        startPlayback()

        clock.advance(5_000)
        metrics.onBufferingStarted()
        clock.advance(1_200)
        metrics.onReady()

        clock.advance(8_000)
        metrics.onBufferingStarted()
        clock.advance(300)
        metrics.onReady()

        val s = metrics.snapshot()
        assertEquals(2, s.rebuffers)
        assertEquals(1_500L, s.rebufferMs)
    }

    @Test
    fun rebufferWorksWhenReadyArrivesBeforeFirstFrame() {
        metrics.onPlayRequested()
        metrics.onBufferingStarted()
        metrics.onReady()
        clock.advance(50)
        metrics.onFirstFrameRendered()

        clock.advance(2_000)
        metrics.onBufferingStarted()
        clock.advance(400)
        metrics.onReady()

        val s = metrics.snapshot()
        assertEquals(1, s.rebuffers)
        assertEquals(400L, s.rebufferMs)
    }

    @Test
    fun duplicateBufferingEventDoesNotDoubleCount() {
        startPlayback()
        metrics.onBufferingStarted()
        metrics.onBufferingStarted()
        clock.advance(100)
        metrics.onReady()
        assertEquals(1, metrics.snapshot().rebuffers)
    }

    @Test
    fun droppedFramesAccumulate() {
        metrics.onDroppedFrames(3)
        metrics.onDroppedFrames(4)
        metrics.onDroppedFrames(0)
        assertEquals(7, metrics.snapshot().dropped)
    }

    @Test
    fun summaryReflectsEverything() {
        metrics.onPlayRequested()
        metrics.onBufferingStarted()
        clock.advance(600)
        metrics.onReady()
        metrics.onVideoFormatChanged(800_000, 640, 360)
        metrics.onFirstFrameRendered()
        clock.advance(3_000)
        metrics.onVideoFormatChanged(2_500_000, 1280, 720)
        clock.advance(2_000)
        metrics.onBufferingStarted()
        clock.advance(700)
        metrics.onReady()
        metrics.onDroppedFrames(5)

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
            ),
            metrics.snapshot(),
        )
    }
}
