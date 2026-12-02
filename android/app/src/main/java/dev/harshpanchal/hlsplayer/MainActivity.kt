package dev.harshpanchal.hlsplayer

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import dev.harshpanchal.hlsplayer.ui.nav.HlsApp
import dev.harshpanchal.hlsplayer.ui.theme.HlsPlayerTheme

class MainActivity : ComponentActivity() {

    private val pendingPlay = mutableStateOf<PlayRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Only handle the launch intent on a fresh start, not after recreation.
        if (savedInstanceState == null) pendingPlay.value = parse(intent)
        addOnNewIntentListener { newIntent -> pendingPlay.value = parse(newIntent) }

        val container = (application as HlsPlayerApp).container
        setContent {
            HlsPlayerTheme {
                HlsApp(
                    container = container,
                    playRequest = pendingPlay.value,
                    onPlayRequestConsumed = { pendingPlay.value = null },
                )
            }
        }
    }

    private fun parse(intent: Intent?): PlayRequest? =
        if (intent?.action == Intent.ACTION_VIEW) DeepLinkParser.parse(intent.data?.toString()) else null
}
