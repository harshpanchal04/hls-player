package dev.harshpanchal.hlsplayer.ui.catalog

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import dev.harshpanchal.hlsplayer.data.Video

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CatalogScreen(viewModel: CatalogViewModel, onPlay: (String) -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current

    // Reload when coming back from the player so "Continue watching" is current.
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold(topBar = { TopAppBar(title = { Text("HLS Player") }) }) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (val s = state) {
                CatalogUiState.Loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                is CatalogUiState.Error -> Column(
                    modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Could not load videos", style = MaterialTheme.typography.titleMedium)
                    Text(s.message, style = MaterialTheme.typography.bodyMedium)
                    Button(onClick = viewModel::retry) { Text("Retry") }
                }
                is CatalogUiState.Content -> CatalogContent(s, onPlay)
            }
        }
    }
}

@Composable
private fun CatalogContent(content: CatalogUiState.Content, onPlay: (String) -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (content.continueWatching.isNotEmpty()) {
            item {
                Text("Continue watching", style = MaterialTheme.typography.titleMedium)
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(content.continueWatching, key = { it.video.id }) { item ->
                        ContinueCard(item, onPlay)
                    }
                }
            }
        }
        item {
            Text("All videos", style = MaterialTheme.typography.titleMedium)
        }
        if (content.catalog.isEmpty()) {
            item { Text("No videos available", style = MaterialTheme.typography.bodyMedium) }
        }
        items(content.catalog, key = { it.id }) { video ->
            VideoRow(video, onPlay)
        }
    }
}

@Composable
private fun ContinueCard(item: ContinueItem, onPlay: (String) -> Unit) {
    Card(modifier = Modifier.width(220.dp).clickable { onPlay(item.video.id) }) {
        Thumbnail(item.video.thumbnailUrl, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
        LinearProgressIndicator(
            progress = { item.fraction },
            modifier = Modifier.fillMaxWidth(),
        )
        Column(Modifier.padding(10.dp)) {
            Text(item.video.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${formatTime(item.positionMs)} / ${formatTime(item.durationMs)}",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun VideoRow(video: Video, onPlay: (String) -> Unit) {
    Card(modifier = Modifier.fillMaxWidth().clickable { onPlay(video.id) }) {
        Row(
            modifier = Modifier.padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Thumbnail(video.thumbnailUrl, Modifier.width(128.dp).aspectRatio(16f / 9f))
            Column {
                Text(video.title, style = MaterialTheme.typography.titleSmall, maxLines = 2)
                if (video.durationMs > 0L) {
                    Text(formatTime(video.durationMs), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun Thumbnail(url: String?, modifier: Modifier) {
    Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant)) {
        if (!url.isNullOrBlank()) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

internal fun formatTime(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L)) / 1000
    val h = totalSeconds / 3600
    val m = (totalSeconds % 3600) / 60
    val s = totalSeconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
