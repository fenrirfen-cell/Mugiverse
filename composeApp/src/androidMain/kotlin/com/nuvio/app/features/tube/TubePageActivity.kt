package com.nuvio.app.features.tube

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.view.WindowCompat
import kotlinx.serialization.json.Json

/** A channel or a playlist in Tube. It stands on top of the video you came from, so Back brings you there again. */
class TubePageActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val channel = intent.getStringExtra(CHANNEL)?.let { runCatching { json.decodeFromString(TubeChannel.serializer(), it) }.getOrNull() }
        val list = intent.getStringExtra(LIST)?.let { runCatching { json.decodeFromString(TubePlaylist.serializer(), it) }.getOrNull() }
        if ((channel == null && list == null) || !TubeBridge.available) { finish(); return }
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).apply { isAppearanceLightStatusBars = false; isAppearanceLightNavigationBars = false }
        TubeStore.ensureLoaded()
        TubeFeed.ensureLoaded()
        setContent {
            if (channel != null) TubeChannelScreen(channel, { finish() }) { play(it, emptyList()) }
            else if (list != null) TubePlaylistScreen(list, { finish() }, ::play)
        }
    }

    private fun play(video: TubeVideo, queue: List<TubeVideo>) {
        TubeQueue.videos = queue
        // a video that's still open under this page changes to this one
        startActivity(TubeWatchActivity.intent(this, video).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
    }

    companion object {
        private const val CHANNEL = "channel"
        private const val LIST = "list"
        private val json = Json { ignoreUnknownKeys = true }

        fun intent(context: Context, channel: TubeChannel): Intent = Intent(context, TubePageActivity::class.java).putExtra(CHANNEL, json.encodeToString(TubeChannel.serializer(), channel))
        fun intent(context: Context, list: TubePlaylist): Intent = Intent(context, TubePageActivity::class.java).putExtra(LIST, json.encodeToString(TubePlaylist.serializer(), list))
    }
}
