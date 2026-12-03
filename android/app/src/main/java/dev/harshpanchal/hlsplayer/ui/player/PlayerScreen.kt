package dev.harshpanchal.hlsplayer.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import dev.harshpanchal.hlsplayer.AppContainer
import dev.harshpanchal.hlsplayer.data.Video
import dev.harshpanchal.hlsplayer.metrics.MetricsSnapshot
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/**
 * @param autoplaySeconds > 0 enables measurement mode: after that many seconds of actual playback
 *   the summary line is logged, the player is released and [onBack] is invoked.
 */
@Composable
fun PlayerScreen(
    videoId: String,
    autoplaySeconds: Int,
    container: AppContainer,
    onBack: () -> Unit,
    onFinished: () -> Unit,
) {
    val measurement = autoplaySeconds > 0
    val viewModel = viewModel<PlayerViewModel>(
        factory = viewModelFactory {
            initializer {
                PlayerViewModel(videoId, container.repository, container.appScope, measurement)
            }
        },
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .systemBarsPadding(),
    ) {
        when (val s = state) {
            PlayerUiState.Loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
            is PlayerUiState.Error -> Column(
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(s.message, color = Color.White)
                Button(onClick = viewModel::load) { Text("Retry") }
                TextButton(onClick = onBack) { Text("Back") }
            }
            is PlayerUiState.Ready -> PlayerContent(
                video = s.video,
                autoplaySeconds = autoplaySeconds,
                viewModel = viewModel,
                onBack = onBack,
                onFinished = onFinished,
            )
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun PlayerContent(
    video: Video,
    autoplaySeconds: Int,
    viewModel: PlayerViewModel,
    onBack: () -> Unit,
    onFinished: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // The player lives in the composition, keyed by video. The activity declares configChanges for
    // rotation, so the composition (and the player) survive rotation. On leaving the screen,
    // DisposableEffect saves progress and releases the player, so nothing leaks.
    val session = remember(video.id) {
        PlayerSession(context, video, viewModel.startPositionMs()) { pos, dur -> viewModel.saveProgress(pos, dur) }
    }

    DisposableEffect(session) {
        onDispose {
            viewModel.saveProgress(session.positionMs(), session.durationMs())
            session.release()
        }
    }

    // Pause when the app goes to the background; the pause listener saves progress.
    DisposableEffect(lifecycleOwner, session) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) session.pause()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Periodic save while playing.
    LaunchedEffect(session) {
        while (isActive) {
            delay(SAVE_INTERVAL_MS)
            if (session.isPlaying) viewModel.saveProgress(session.positionMs(), session.durationMs())
        }
    }

    // Measurement hook: count seconds of real playback, then summarise, release and leave.
    LaunchedEffect(session, autoplaySeconds) {
        if (autoplaySeconds <= 0) return@LaunchedEffect
        val targetMs = autoplaySeconds * 1000L
        // Give-up must stay below the 3*SECS+60 s timeout in scripts/measure.sh.
        val giveUpMs = targetMs * 3 + 30_000L
        var playedMs = 0L
        var waitedMs = 0L
        var completed = false
        while (waitedMs < giveUpMs) {
            delay(TICK_MS)
            waitedMs += TICK_MS
            if (session.analytics.error.value != null) break
            if (session.isPlaying) playedMs += TICK_MS
            if (playedMs >= targetMs) {
                completed = true
                break
            }
        }
        session.release(completed)
        onFinished()
    }

    var showStats by remember { mutableStateOf(false) }
    val snapshot by session.analytics.snapshot.collectAsStateWithLifecycle()

    Box(Modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = session.player
                    useController = true
                    keepScreenOn = true
                    setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                }
            },
            onRelease = { it.player = null },
        )
        Row(
            modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextButton(onClick = { showStats = !showStats }) {
                Text(if (showStats) "Hide stats" else "Stats", color = Color.White)
            }
        }
        val errorCode by session.analytics.error.collectAsStateWithLifecycle()
        errorCode?.let { code ->
            Column(
                modifier = Modifier.align(Alignment.Center).background(Color.Black.copy(alpha = 0.75f)).padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Playback error ($code)", color = Color.White)
                Button(onClick = session::retry) { Text("Retry") }
                TextButton(onClick = onBack) { Text("Back") }
            }
        }
        if (showStats) {
            StatsOverlay(
                snapshot = snapshot,
                modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
            )
        }
    }
}

@Composable
private fun StatsOverlay(snapshot: MetricsSnapshot, modifier: Modifier = Modifier) {
    val startup = if (snapshot.startupMs >= 0) "${snapshot.startupMs} ms" else "-"
    val resolution = if (snapshot.width > 0 && snapshot.height > 0) {
        "${snapshot.width}x${snapshot.height}"
    } else {
        "-"
    }
    Column(
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.65f))
            .padding(10.dp),
    ) {
        val style = MaterialTheme.typography.bodySmall
        Text("Final variant bitrate (declared, kbps): ${snapshot.bitrateKbps}", color = Color.White, style = style)
        Text("Est. bandwidth (kbps): ${if (snapshot.estKbps >= 0) snapshot.estKbps.toString() else "-"}", color = Color.White, style = style)
        Text("Resolution: $resolution", color = Color.White, style = style)
        Text("Startup: $startup", color = Color.White, style = style)
        Text("Bitrate switches: ${snapshot.switches}", color = Color.White, style = style)
        Text("Rebuffers: ${snapshot.rebuffers}", color = Color.White, style = style)
        Text("Rebuffer time: ${snapshot.rebufferMs} ms", color = Color.White, style = style)
        Text("Dropped frames: ${snapshot.dropped}", color = Color.White, style = style)
    }
}

private const val SAVE_INTERVAL_MS = 5_000L
private const val TICK_MS = 250L
