package dev.harshpanchal.hlsplayer.ui

import dev.harshpanchal.hlsplayer.FakeVideoRepository
import dev.harshpanchal.hlsplayer.MainDispatcherRule
import dev.harshpanchal.hlsplayer.data.Progress
import dev.harshpanchal.hlsplayer.data.Video
import dev.harshpanchal.hlsplayer.ui.player.PlayerUiState
import dev.harshpanchal.hlsplayer.ui.player.PlayerViewModel
import dev.harshpanchal.hlsplayer.ui.player.ResumePolicy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.IOException

class PlayerViewModelTest {
    @get:Rule
    val mainRule = MainDispatcherRule()

    private val duration = 120_000L
    private val video = Video("v", "Video", "http://h/v.m3u8", duration, null)
    private val repo = FakeVideoRepository().apply { catalog = listOf(video) }

    private fun newVm(measurement: Boolean = false) = PlayerViewModel(
        videoId = "v",
        repository = repo,
        saveScope = CoroutineScope(mainRule.dispatcher),
        measurementMode = measurement,
    )

    private fun savedAt(positionMs: Long) {
        repo.progressById = mapOf("v" to Progress("v", positionMs, duration))
    }

    // Pure policy

    @Test
    fun policyBoundaries() {
        assertEquals(0L, ResumePolicy.resumePositionMs(4_999, duration))
        assertEquals(5_000L, ResumePolicy.resumePositionMs(5_000, duration))
        assertEquals(109_999L, ResumePolicy.resumePositionMs(109_999, duration))
        assertEquals(0L, ResumePolicy.resumePositionMs(110_000, duration))
        assertEquals(0L, ResumePolicy.resumePositionMs(duration, duration))
    }

    @Test
    fun policyWithUnknownDurationOnlyChecksLowerBound() {
        assertEquals(0L, ResumePolicy.resumePositionMs(4_000, 0))
        assertEquals(60_000L, ResumePolicy.resumePositionMs(60_000, 0))
    }

    // ViewModel

    @Test
    fun resumesFromSavedPositionInsideWindow() = runTest(mainRule.dispatcher) {
        savedAt(42_000)
        val vm = newVm()
        advanceUntilIdle()
        val state = vm.uiState.value as PlayerUiState.Ready
        assertEquals(42_000L, state.startPositionMs)
        assertEquals(video, state.video)
    }

    @Test
    fun startsAtZeroWhenSavedPositionTooEarly() = runTest(mainRule.dispatcher) {
        savedAt(3_000)
        val vm = newVm()
        advanceUntilIdle()
        assertEquals(0L, (vm.uiState.value as PlayerUiState.Ready).startPositionMs)
    }

    @Test
    fun startsAtZeroWhenSavedPositionNearEnd() = runTest(mainRule.dispatcher) {
        savedAt(duration - 5_000)
        val vm = newVm()
        advanceUntilIdle()
        assertEquals(0L, (vm.uiState.value as PlayerUiState.Ready).startPositionMs)
    }

    @Test
    fun startsAtZeroWhenNoSavedProgress() = runTest(mainRule.dispatcher) {
        val vm = newVm()
        advanceUntilIdle()
        assertEquals(0L, (vm.uiState.value as PlayerUiState.Ready).startPositionMs)
    }

    @Test
    fun progressFetchFailureStillPlaysFromStart() = runTest(mainRule.dispatcher) {
        repo.progressError = IOException("boom")
        val vm = newVm()
        advanceUntilIdle()
        assertEquals(0L, (vm.uiState.value as PlayerUiState.Ready).startPositionMs)
    }

    @Test
    fun unknownVideoIsAnError() = runTest(mainRule.dispatcher) {
        repo.catalog = emptyList()
        val vm = newVm()
        advanceUntilIdle()
        assertTrue(vm.uiState.value is PlayerUiState.Error)
    }

    @Test
    fun catalogFailureIsAnError() = runTest(mainRule.dispatcher) {
        repo.catalogError = IOException("offline")
        val vm = newVm()
        advanceUntilIdle()
        assertTrue(vm.uiState.value is PlayerUiState.Error)
    }

    @Test
    fun saveProgressPutsToRepository() = runTest(mainRule.dispatcher) {
        val vm = newVm()
        advanceUntilIdle()
        vm.saveProgress(30_000, duration)
        advanceUntilIdle()
        assertEquals(listOf(FakeVideoRepository.Saved("v", 30_000, duration)), repo.saved)
    }

    @Test
    fun saveFailureIsSwallowed() = runTest(mainRule.dispatcher) {
        repo.saveError = IOException("offline")
        val vm = newVm()
        advanceUntilIdle()
        vm.saveProgress(30_000, duration)
        advanceUntilIdle() // must not throw
        assertTrue(repo.saved.isEmpty())
    }

    @Test
    fun saveClampsPositionAndIgnoresInvalidDuration() = runTest(mainRule.dispatcher) {
        val vm = newVm()
        advanceUntilIdle()
        vm.saveProgress(150_000, duration)
        vm.saveProgress(10_000, 0)
        advanceUntilIdle()
        assertEquals(listOf(FakeVideoRepository.Saved("v", duration, duration)), repo.saved)
    }

    @Test
    fun measurementModeNeverResumesAndNeverSaves() = runTest(mainRule.dispatcher) {
        savedAt(42_000)
        val vm = newVm(measurement = true)
        advanceUntilIdle()
        assertEquals(0L, (vm.uiState.value as PlayerUiState.Ready).startPositionMs)
        vm.saveProgress(30_000, duration)
        advanceUntilIdle()
        assertTrue(repo.saved.isEmpty())
    }

    @Test
    fun nextPlayerStartsFromLastSavedPositionNotTheOriginalOne() = runTest(mainRule.dispatcher) {
        savedAt(42_000)
        val vm = newVm()
        advanceUntilIdle()
        assertEquals(42_000L, vm.startPositionMs())

        vm.saveProgress(75_000, duration)
        assertEquals(75_000L, vm.startPositionMs())

        // Finished: restart from the beginning rather than the last 10 s.
        vm.saveProgress(duration, duration)
        assertEquals(0L, vm.startPositionMs())
        advanceUntilIdle()
    }

    @Test
    fun measurementModeAlwaysStartsAtZero() = runTest(mainRule.dispatcher) {
        savedAt(42_000)
        val vm = newVm(measurement = true)
        advanceUntilIdle()
        vm.saveProgress(75_000, duration)
        assertEquals(0L, vm.startPositionMs())
    }

    @Test
    fun savesAreSerialisedInCallOrder() = runTest(mainRule.dispatcher) {
        val gate = CompletableDeferred<Unit>()
        repo.saveGate = gate
        val vm = newVm()
        advanceUntilIdle()

        vm.saveProgress(10_000, duration)
        vm.saveProgress(20_000, duration)
        advanceUntilIdle()
        assertTrue(repo.saved.isEmpty()) // first PUT is in flight, second waits for it

        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf(10_000L, 20_000L), repo.saved.map { it.positionMs })
    }
}
