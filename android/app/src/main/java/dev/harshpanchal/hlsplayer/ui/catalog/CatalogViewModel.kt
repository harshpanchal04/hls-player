package dev.harshpanchal.hlsplayer.ui.catalog

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.harshpanchal.hlsplayer.data.Progress
import dev.harshpanchal.hlsplayer.data.Video
import dev.harshpanchal.hlsplayer.data.VideoRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ContinueItem(val video: Video, val positionMs: Long, val durationMs: Long) {
    val fraction: Float
        get() = if (durationMs <= 0L) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
}

sealed interface CatalogUiState {
    data object Loading : CatalogUiState
    data class Content(
        val continueWatching: List<ContinueItem>,
        val catalog: List<Video>,
    ) : CatalogUiState
    data class Error(val message: String) : CatalogUiState
}

/** Joins progress rows with the catalog by id, keeping progress order; unknown ids are dropped. */
fun buildContinueWatching(catalog: List<Video>, progress: List<Progress>): List<ContinueItem> {
    val byId = catalog.associateBy { it.id }
    return progress.mapNotNull { p ->
        val video = byId[p.videoId] ?: return@mapNotNull null
        ContinueItem(
            video = video,
            positionMs = p.positionMs,
            durationMs = if (p.durationMs > 0L) p.durationMs else video.durationMs,
        )
    }
}

class CatalogViewModel(private val repository: VideoRepository) : ViewModel() {

    private val _uiState = MutableStateFlow<CatalogUiState>(CatalogUiState.Loading)
    val uiState: StateFlow<CatalogUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    init {
        load(showLoading = true)
    }

    fun retry() = load(showLoading = true)

    /** Silent reload (e.g. on returning from the player). Ignored while the first load runs. */
    fun refresh() {
        if (_uiState.value is CatalogUiState.Loading) return
        load(showLoading = false)
    }

    private fun load(showLoading: Boolean) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            if (showLoading) _uiState.value = CatalogUiState.Loading
            try {
                val catalog = repository.getCatalog()
                val progress = try {
                    repository.getContinueWatching()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "continue-watching load failed", e)
                    emptyList()
                }
                _uiState.value = CatalogUiState.Content(buildContinueWatching(catalog, progress), catalog)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "catalog load failed", e)
                // A silent refresh keeps showing stale content rather than replacing it with an error.
                if (showLoading || _uiState.value !is CatalogUiState.Content) {
                    _uiState.value = CatalogUiState.Error(e.message ?: "Could not reach the server")
                }
            }
        }
    }

    private companion object {
        const val TAG = "CatalogViewModel"
    }
}
