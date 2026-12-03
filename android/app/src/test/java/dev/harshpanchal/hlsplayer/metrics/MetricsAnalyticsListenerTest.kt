package dev.harshpanchal.hlsplayer.metrics

import androidx.media3.common.Format
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.analytics.AnalyticsListener
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(UnstableApi::class)
class MetricsAnalyticsListenerTest {

    private val lines = mutableListOf<String>()
    private lateinit var listener: MetricsAnalyticsListener

    @Before
    fun setUp() {
        lines.clear()
        listener = MetricsAnalyticsListener("bbb", PlaybackMetrics()) { lines += it }
    }

    private fun at(ms: Long) = AnalyticsListener.EventTime(
        ms, Timeline.EMPTY, 0, null, 0L, Timeline.EMPTY, 0, null, 0L, 0L,
    )

    private fun position() = Player.PositionInfo(null, 0, null, null, 0, 0L, 0L, -1, -1)

    private fun discontinuity(ms: Long, reason: Int) =
        listener.onPositionDiscontinuity(at(ms), position(), position(), reason)

    /** Initial buffering, READY, first frame: playback is steady. */
    private fun startPlayback() {
        listener.playRequested(0)
        listener.onPlaybackStateChanged(at(0), Player.STATE_BUFFERING)
        listener.onPlaybackStateChanged(at(400), Player.STATE_READY)
        listener.onRenderedFirstFrame(at(400), Any(), 400)
    }

    @Test
    fun stateMappingEmitsOneEventPerState() {
        listener.onPlaybackStateChanged(at(0), Player.STATE_BUFFERING)
        listener.onPlaybackStateChanged(at(10), Player.STATE_READY)
        listener.onPlaybackStateChanged(at(20), Player.STATE_ENDED)
        listener.onPlaybackStateChanged(at(30), Player.STATE_IDLE)
        assertEquals(4, lines.size)
        assertTrue(lines[0].contains("event=buffering_start"))
        assertTrue(lines[1].contains("event=ready"))
        assertTrue(lines[2].contains("event=ended"))
        assertTrue(lines[3].contains("event=idle"))
    }

    @Test
    fun startupUsesEventTimeRealtime() {
        listener.playRequested(1_000)
        listener.onRenderedFirstFrame(at(1_750), Any(), 1_750)
        assertTrue(lines.last().contains("event=first_frame"))
        assertTrue(lines.last().contains("startup_ms=750"))
    }

    @Test
    fun seekReasonMarksNextBufferingAsSeek() {
        startPlayback()
        discontinuity(10_000, Player.DISCONTINUITY_REASON_SEEK)
        listener.onPlaybackStateChanged(at(10_000), Player.STATE_BUFFERING)
        assertTrue(lines.last().contains("rebuffers=0"))
    }

    @Test
    fun autoTransitionDiscontinuityDoesNotMarkASeek() {
        startPlayback()
        discontinuity(10_000, Player.DISCONTINUITY_REASON_AUTO_TRANSITION)
        listener.onPlaybackStateChanged(at(10_000), Player.STATE_BUFFERING)
        assertTrue(lines.last().contains("rebuffers=1"))
    }

    @Test
    fun endedClosesOpenStall() {
        startPlayback()
        listener.onPlaybackStateChanged(at(5_000), Player.STATE_BUFFERING)
        listener.onPlaybackStateChanged(at(5_300), Player.STATE_ENDED)
        assertTrue(lines.last().contains("rebuffer_ms=300"))
    }

    @Test
    fun summaryIsEmittedOnceAndIncludesOpenStall() {
        startPlayback()
        listener.onPlaybackStateChanged(at(5_000), Player.STATE_BUFFERING)
        listener.logSummary(6_000, completed = false, droppedFrames = 9)
        listener.logSummary(7_000, completed = true)
        val summaries = lines.filter { it.contains("event=summary") }
        assertEquals(1, summaries.size)
        assertTrue(summaries[0].contains("rebuffer_ms=1000"))
        assertTrue(summaries[0].contains("dropped=9"))
        assertTrue(summaries[0].contains("completed=false"))
    }

    @Test
    fun bitrateComesFromFormatBitrate() {
        val peak = Format.Builder().setPeakBitrate(2_500_000).setWidth(1280).setHeight(720).build()
        listener.onVideoInputFormatChanged(at(0), peak, null)
        assertTrue(lines.last().contains("bitrate_kbps=2500"))
        assertTrue(lines.last().contains("height=720"))

        val average = Format.Builder().setAverageBitrate(800_000).setWidth(640).setHeight(360).build()
        listener.onVideoInputFormatChanged(at(1), average, null)
        assertTrue(lines.last().contains("bitrate_kbps=800"))
        assertTrue(lines.last().contains("switches=1"))
    }

    @Test
    fun bandwidthEstimateReachesSnapshotAndSummary() {
        listener.onBandwidthEstimate(at(0), 100, 1_000, 3_200_000)
        assertEquals(3_200L, listener.snapshot.value.estKbps)
        listener.logSummary(10, completed = true)
        assertTrue(lines.last().contains("est_kbps=3200"))
    }

    @Test
    fun errorIsLoggedWithCodeNameAndExposed() {
        assertNull(listener.error.value)
        val e = PlaybackException("boom", null, PlaybackException.ERROR_CODE_IO_UNSPECIFIED)
        listener.onPlayerError(at(0), e)
        assertEquals("ERROR_CODE_IO_UNSPECIFIED", listener.error.value)
        assertTrue(lines.last().contains("event=error"))
        assertTrue(lines.last().endsWith("code=ERROR_CODE_IO_UNSPECIFIED"))
        listener.clearError()
        assertNull(listener.error.value)
    }
}
