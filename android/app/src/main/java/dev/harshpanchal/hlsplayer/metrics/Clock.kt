package dev.harshpanchal.hlsplayer.metrics

/** Time source for [PlaybackMetrics]; injected so tests can control time. */
interface Clock {
    fun nowMs(): Long
}

/** Monotonic clock for production use (unaffected by wall-clock changes). */
object MonotonicClock : Clock {
    override fun nowMs(): Long = System.nanoTime() / 1_000_000L
}
