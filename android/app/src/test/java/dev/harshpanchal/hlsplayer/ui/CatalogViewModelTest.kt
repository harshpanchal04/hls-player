package dev.harshpanchal.hlsplayer.ui

import dev.harshpanchal.hlsplayer.FakeVideoRepository
import dev.harshpanchal.hlsplayer.MainDispatcherRule
import dev.harshpanchal.hlsplayer.data.Progress
import dev.harshpanchal.hlsplayer.data.Video
import dev.harshpanchal.hlsplayer.ui.catalog.CatalogUiState
import dev.harshpanchal.hlsplayer.ui.catalog.CatalogViewModel
import dev.harshpanchal.hlsplayer.ui.catalog.buildContinueWatching
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.IOException

class CatalogViewModelTest {
    @get:Rule
    val mainRule = MainDispatcherRule()

    private val a = Video("a", "Video A", "http://h/a.m3u8", 100_000, null)
    private val b = Video("b", "Video B", "http://h/b.m3u8", 200_000, "http://h/b.jpg")
    private val repo = FakeVideoRepository().apply { catalog = listOf(a, b) }

    @Test
    fun startsInLoading() = runTest(mainRule.dispatcher) {
        val vm = CatalogViewModel(repo)
        assertTrue(vm.uiState.value is CatalogUiState.Loading)
        advanceUntilIdle()
    }

    @Test
    fun loadsCatalogAndJoinsContinueWatchingById() = runTest(mainRule.dispatcher) {
        repo.continueWatching = listOf(
            Progress("b", 50_000, 200_000),
            Progress("missing", 1_000, 5_000),
            Progress("a", 20_000, 100_000),
        )
        val vm = CatalogViewModel(repo)
        advanceUntilIdle()

        val state = vm.uiState.value as CatalogUiState.Content
        assertEquals(listOf(a, b), state.catalog)
        assertEquals(listOf("b", "a"), state.continueWatching.map { it.video.id })
        assertEquals(0.25f, state.continueWatching[0].fraction, 0.0001f)
        assertEquals(0.2f, state.continueWatching[1].fraction, 0.0001f)
    }

    @Test
    fun catalogFailureShowsErrorNotCrash() = runTest(mainRule.dispatcher) {
        repo.catalogError = IOException("offline")
        val vm = CatalogViewModel(repo)
        advanceUntilIdle()
        val state = vm.uiState.value
        assertTrue(state is CatalogUiState.Error)
        assertEquals("offline", (state as CatalogUiState.Error).message)
    }

    @Test
    fun continueWatchingFailureStillShowsCatalog() = runTest(mainRule.dispatcher) {
        repo.continueWatchingError = IOException("boom")
        val vm = CatalogViewModel(repo)
        advanceUntilIdle()
        val state = vm.uiState.value as CatalogUiState.Content
        assertEquals(2, state.catalog.size)
        assertTrue(state.continueWatching.isEmpty())
    }

    @Test
    fun retryRecoversAfterError() = runTest(mainRule.dispatcher) {
        repo.catalogError = IOException("offline")
        val vm = CatalogViewModel(repo)
        advanceUntilIdle()
        assertTrue(vm.uiState.value is CatalogUiState.Error)

        repo.catalogError = null
        vm.retry()
        advanceUntilIdle()
        assertTrue(vm.uiState.value is CatalogUiState.Content)
    }

    @Test
    fun silentRefreshKeepsContentWhenBackendGoesDown() = runTest(mainRule.dispatcher) {
        val vm = CatalogViewModel(repo)
        advanceUntilIdle()
        assertTrue(vm.uiState.value is CatalogUiState.Content)

        repo.catalogError = IOException("offline")
        vm.refresh()
        advanceUntilIdle()
        assertTrue(vm.uiState.value is CatalogUiState.Content)
    }

    @Test
    fun unknownDurationInProgressFallsBackToCatalogDuration() {
        val items = buildContinueWatching(listOf(a), listOf(Progress("a", 50_000, 0)))
        assertEquals(100_000L, items.single().durationMs)
        assertEquals(0.5f, items.single().fraction, 0.0001f)
    }
}
