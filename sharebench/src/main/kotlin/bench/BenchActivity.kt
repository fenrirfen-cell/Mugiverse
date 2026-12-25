@file:OptIn(androidx.media3.common.util.UnstableApi::class)
package bench

import android.content.Context
import android.os.Bundle
import android.util.Log
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.ui.PlayerView
import com.mugiverse.community.share.ShareBench
import com.mugiverse.community.share.ShowStage
import com.nuvio.app.features.player.PlayerShareStage
import com.nuvio.app.features.player.PlayerSound
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class BenchActivity : ComponentActivity() {
    private val scope = CoroutineScope(Dispatchers.Main.immediate)
    private val words = MutableStateFlow("")
    private var drawn = 0

    private fun open(sound: PlayerSound): ExoPlayer {
        val f = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink = sound.wrap(DefaultAudioSink.Builder(context).build())
        }
        return ExoPlayer.Builder(this).setRenderersFactory(f).build().apply {
            setMediaItem(MediaItem.fromUri("android.resource://$packageName/${resources.getIdentifier("bench", "raw", "bench")}"))
            repeatMode = Player.REPEAT_MODE_OFF
            addListener(object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) { Log.e("BENCH", "player error $error") }
                override fun onRenderedFirstFrame() { drawn++; Log.i("BENCH", "player drew a first frame ($drawn)") }
            })
            prepare(); play()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val root = FrameLayout(this)
        setContentView(root)
        val view = PlayerView(this).apply { useController = false }
        root.addView(view, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        val small = FrameLayout(this)
        root.addView(small, FrameLayout.LayoutParams(640, 360, android.view.Gravity.BOTTOM or android.view.Gravity.END))
        scope.launch {
            val sound = PlayerSound()
            var player = open(sound)
            view.player = player
            delay(2500)
            sound.party = { at, samples, count, rate -> ear(at, samples, count, rate) }
            var stage = PlayerShareStage(player, view, sound, words, false)
            val bench = ShareBench(this@BenchActivity, scope)
            bench.start(small)
            delay(1000); Log.i("BENCH", "STEP the show comes on the stage")
            ShowStage.player.value = stage
            repeat(12) { delay(1000); sound.check(player.currentPosition); bench.line("play", player.currentPosition) }
            words.value = "We should turn back now."
            delay(500); bench.line("words", player.currentPosition)
            Log.i("BENCH", "STEP pause"); player.pause(); repeat(3) { delay(1000); bench.line("paused", player.currentPosition) }
            Log.i("BENCH", "STEP someone joins while paused"); bench.rejoin(); repeat(4) { delay(1000); bench.line("joined", player.currentPosition) }
            Log.i("BENCH", "STEP play"); player.play(); repeat(6) { delay(1000); bench.line("again", player.currentPosition) }
            Log.i("BENCH", "STEP skip"); player.seekTo(40_000); repeat(5) { delay(1000); bench.line("skipped", player.currentPosition) }
            Log.i("BENCH", "STEP another player (next episode)")
            stage.leave(); ShowStage.player.compareAndSet(stage, null); player.release()
            delay(1500); bench.line("none", 0)
            val sound2 = PlayerSound(); player = open(sound2); view.player = player
            stage = PlayerShareStage(player, view, sound2, words, false); ShowStage.player.value = stage
            repeat(7) { delay(1000); bench.line("second", player.currentPosition) }
            Log.i("BENCH", "STEP stop sharing"); val before = drawn; bench.stop(); delay(3000)
            Log.i("BENCH", "after stop: playing=${player.isPlaying} drew again=${drawn > before} views=${(view.findViewById<android.view.ViewGroup>(androidx.media3.ui.R.id.exo_content_frame)).childCount}")
            shot("after"); Log.i("BENCH", "STEP share once more")
            val b2 = ShareBench(this@BenchActivity, scope); small.removeAllViews(); b2.start(small)
            repeat(6) { delay(1000); b2.line("twice", player.currentPosition) }
            stage.leave(); ShowStage.player.value = null; player.release(); b2.stop()
            delay(2500); Log.i("BENCH", "DONE")
        }
    }

    private var lastBeep = -1.0
    /** Where the beeps sit according to the party's ear: must be on whole seconds. */
    private fun ear(at: Double, s: FloatArray, count: Int, rate: Int) {
        for (i in 0 until count) if (kotlin.math.abs(s[i]) > 0.05f) {
            val ms = at + i * 1000.0 / rate
            if (ms - lastBeep > 500 || ms < lastBeep - 500) { Log.i("BENCH", "ear: beep at %.1f ms".format(ms)); }
            lastBeep = ms
        }
    }
    private suspend fun shot(name: String) = withContext(Dispatchers.IO) { Log.i("BENCH", "SHOT $name") }
}
