package dev.harshpanchal.hlsplayer.metrics

import org.junit.Assert.assertEquals
import org.junit.Test

class MetricsLogFormatTest {
    @Test
    fun formatsExactKeyValueLine() {
        val s = MetricsSnapshot(
            startupMs = 640, bitrateKbps = 2500, width = 1280, height = 720,
            switches = 2, rebuffers = 1, rebufferMs = 900, dropped = 4,
        )
        assertEquals(
            "HLSMETRIC event=summary video=bbb startup_ms=640 bitrate_kbps=2500 height=720 " +
                "switches=2 rebuffers=1 rebuffer_ms=900 dropped=4",
            MetricsLogFormat.line("summary", "bbb", s),
        )
    }

    @Test
    fun defaultsBeforeAnyEvent() {
        assertEquals(
            "HLSMETRIC event=play_requested video=a_b startup_ms=-1 bitrate_kbps=0 height=0 " +
                "switches=0 rebuffers=0 rebuffer_ms=0 dropped=0",
            MetricsLogFormat.line("play_requested", "a b", MetricsSnapshot()),
        )
    }
}
