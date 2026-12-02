package dev.harshpanchal.hlsplayer.ui.player

object ResumePolicy {
    const val MIN_RESUME_MS = 5_000L
    const val END_MARGIN_MS = 10_000L

    /**
     * Position to start from, or 0 to start at the beginning. Resume only when at least
     * [MIN_RESUME_MS] in and more than [END_MARGIN_MS] before the end. If the duration is unknown
     * (<= 0) only the lower bound applies.
     */
    fun resumePositionMs(positionMs: Long, durationMs: Long): Long {
        if (positionMs < MIN_RESUME_MS) return 0L
        if (durationMs > 0L && positionMs >= durationMs - END_MARGIN_MS) return 0L
        return positionMs
    }
}
