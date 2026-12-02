package dev.harshpanchal.hlsplayer.ui.player

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.harshpanchal.hlsplayer.data.Video
import dev.harshpanchal.hlsplayer.data.VideoRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface PlayerUiState {
    data object Loading : PlayerUiState
    data class Ready(val video: Video, val startPositionMs: Long) : PlayerUiState
    data class Error(val message: String) : PlayerUiState
}

/**
 * Loads the video and its saved progress, and persists progress.
 *
 * @param saveScope scope for PUT calls; should outlive this ViewModel so the save issued while the
 *   screen closes is not cancelled.
 * @param measurementMode true for deep links with autoplay_s: start from 0 and never write progress,
 *   so repeated measurement runs are comparable and do not touch the demo user's history.
 */
class PlayerViewModel(
    private val videoId: String,
    private val repository: VideoRepository,
    private val saveScope: CoroutineScope,
    private val measurementMode: Boolean = false,
) : ViewModel() {

    private val _uiState = MutableStateFlow<PlayerUiState>(PlayerUiState.Loading)
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _uiState.value = PlayerUiState.Loading
            try {
                val video = repository.getCatalog().firstOrNull { it.id == videoId }
                _uiState.value = if (video == null) {
                    PlayerUiState.Error("Video \"$videoId\" not found")
                } else {
                    PlayerUiState.Ready(video, if (measurementMode) 0L else resumePosition(video))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "load failed", e)
                _uiState.value = PlayerUiState.Error(e.message ?: "Could not reach the server")
            }
        }
    }

    private suspend fun resumePosition(video: Video): Long {
        val saved = try {
            repository.getProgress(video.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "progress fetch failed, starting from 0", e)
            null
        } ?: return 0L
        val duration = if (video.durationMs > 0L) video.durationMs else saved.durationMs
        return ResumePolicy.resumePositionMs(saved.positionMs, duration)
    }

    /** Fire-and-forget PUT. Failures are logged, never thrown. */
    fun saveProgress(positionMs: Long, durationMs: Long) {
        if (measurementMode || durationMs <= 0L || positionMs < 0L) return
        val position = positionMs.coerceAtMost(durationMs)
        saveScope.launch {
            try {
                repository.saveProgress(videoId, position, durationMs)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "progress save failed", e)
            }
        }
    }

    private companion object {
        const val TAG = "PlayerViewModel"
    }
}
