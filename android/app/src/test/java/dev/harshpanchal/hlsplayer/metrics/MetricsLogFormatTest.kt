package dev.harshpanchal.hlsplayer.metrics

import org.junit.Assert.assertEquals
import org.junit.Test

class MetricsLogFormatTest {
    private val snap = MetricsSnapshot(
        startupMs = 640, bitrateKbps = 2500, width = 1280, height = 720,
        switches = 2, rebuffers = 1, rebufferMs = 900, dropped = 4,
        playedMs = 59_800, estKbps = 4100,
    )

    @Test
    fun eventLineKeepsTheOriginalKeys() {
        assertEquals(
            "HLSMETRIC event=ready video=bbb startup_ms=640 bitrate_kbps=2500 height=720 " +
                "switches=2 rebuffers=1 rebuffer_ms=900 dropped=4",
            MetricsLogFormat.line("ready", "bbb", snap),
        )
    }

    @Test
    fun summaryAddsPlayedCompletedEstimateAndCrossCheck() {
        assertEquals(
            "HLSMETRIC event=summary video=bbb startup_ms=640 bitrate_kbps=2500 height=720 " +
                "switches=2 rebuffers=1 rebuffer_ms=900 dropped=4 played_ms=59800 completed=true " +
                "est_kbps=4100 ps_join_ms=610 ps_rebuffers=1 ps_rebuffer_ms=880",
            MetricsLogFormat.summary("bbb", snap, completed = true, crossCheck = CrossCheck(610, 1, 880)),
        )
    }

    @Test
    fun summaryDefaultsMarkUnsetValuesAsMinusOne() {
        assertEquals(
            "HLSMETRIC event=summary video=a_b startup_ms=-1 bitrate_kbps=0 height=0 " +
                "switches=0 rebuffers=0 rebuffer_ms=0 dropped=0 played_ms=0 completed=false " +
                "est_kbps=-1 ps_join_ms=-1 ps_rebuffers=-1 ps_rebuffer_ms=-1",
            MetricsLogFormat.summary("a b", MetricsSnapshot(), completed = false),
        )
    }

    @Test
    fun errorLineCarriesCode() {
        assertEquals(
            "HLSMETRIC event=error video=bbb startup_ms=-1 bitrate_kbps=0 height=0 " +
                "switches=0 rebuffers=0 rebuffer_ms=0 dropped=0 code=ERROR_CODE_IO_UNSPECIFIED",
            MetricsLogFormat.line("error", "bbb", MetricsSnapshot(), " code=ERROR_CODE_IO_UNSPECIFIED"),
        )
    }
}
