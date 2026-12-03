package dev.harshpanchal.hlsplayer.ui.nav

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import dev.harshpanchal.hlsplayer.AppContainer
import dev.harshpanchal.hlsplayer.PlayRequest
import dev.harshpanchal.hlsplayer.ui.catalog.CatalogScreen
import dev.harshpanchal.hlsplayer.ui.catalog.CatalogViewModel
import dev.harshpanchal.hlsplayer.ui.player.PlayerScreen

object Routes {
    const val CATALOG = "catalog"
    const val PLAYER_PATTERN = "player/{videoId}?autoplayS={autoplayS}"
    const val ARG_VIDEO_ID = "videoId"
    const val ARG_AUTOPLAY_S = "autoplayS"

    fun player(videoId: String, autoplaySeconds: Int? = null): String =
        "player/${Uri.encode(videoId)}?autoplayS=${autoplaySeconds ?: -1}"
}

@Composable
fun HlsApp(
    container: AppContainer,
    playRequest: PlayRequest?,
    onPlayRequestConsumed: () -> Unit,
) {
    val navController = rememberNavController()

    // Deep link: replace anything above the catalog with the requested player.
    LaunchedEffect(playRequest) {
        if (playRequest != null) {
            navController.navigate(Routes.player(playRequest.videoId, playRequest.autoplaySeconds)) {
                popUpTo(Routes.CATALOG)
                launchSingleTop = true
            }
            onPlayRequestConsumed()
        }
    }

    NavHost(navController = navController, startDestination = Routes.CATALOG) {
        composable(Routes.CATALOG) { entry ->
            val vm = viewModel<CatalogViewModel>(
                factory = viewModelFactory { initializer { CatalogViewModel(container.repository) } },
            )
            CatalogScreen(
                viewModel = vm,
                onPlay = { id ->
                    // Ignore taps that arrive while a transition is already running.
                    if (entry.isResumed()) {
                        navController.navigate(Routes.player(id)) { launchSingleTop = true }
                    }
                },
            )
        }
        composable(
            route = Routes.PLAYER_PATTERN,
            arguments = listOf(
                navArgument(Routes.ARG_VIDEO_ID) { type = NavType.StringType },
                navArgument(Routes.ARG_AUTOPLAY_S) {
                    type = NavType.IntType
                    defaultValue = -1
                },
            ),
        ) { entry ->
            val videoId = entry.arguments?.getString(Routes.ARG_VIDEO_ID).orEmpty()
            val autoplayS = entry.arguments?.getInt(Routes.ARG_AUTOPLAY_S, -1) ?: -1
            PlayerScreen(
                videoId = videoId,
                autoplaySeconds = autoplayS,
                container = container,
                onBack = { if (entry.isResumed()) navController.popBackStack() },
                onFinished = { navController.popBackStack() },
            )
        }
    }
}

private fun LifecycleOwner.isResumed(): Boolean =
    lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
