package com.nuvio.app.features.personalaudio

import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.mugiverse.community.audio.ListenSync
import com.mugiverse.community.audio.TvClock
import com.mugiverse.community.audio.TvState
import com.nuvio.app.features.player.PlayerPlaybackNetworking
import com.nuvio.app.features.player.playbackMediaItemFromUrl
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

/**
 * Personal Audio, plain timing test (owner's go-ahead, Dec 22; the real screens get a mockup first). The TV plays the
 * picture, this phone plays the same video's sound in the language you pick, through your own headphones.
 */
@androidx.annotation.OptIn(UnstableApi::class)
internal class PersonalAudioTestActivity : ComponentActivity(), ListenLink.Events {
    private class Tv(val name: String, val host: String, val port: Int)
    private class Voice(val label: String, val group: Tracks.Group, val index: Int, val on: Boolean)

    private val clock = TvClock()
    private val sync = ListenSync()
    private var link: ListenLink? = null
    private var player: ExoPlayer? = null
    private var tvState: TvState? = null

    private val tvs = mutableStateListOf<Tv>()
    private var status by mutableStateOf("")
    private var linked by mutableStateOf(false)
    private var title by mutableStateOf("")
    private var voices by mutableStateOf<List<Voice>>(emptyList())
    private var headphones by mutableStateOf("")
    private var earlier by mutableStateOf(0)
    private var offBy by mutableStateOf<Long?>(null)

    private val nsd by lazy { getSystemService(Context.NSD_SERVICE) as NsdManager }
    private var discovery: NsdManager.DiscoveryListener? = null
    private val prefs by lazy { getSharedPreferences("mugi_personal_audio", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        volumeControlStream = AudioManager.STREAM_MUSIC
        readHeadphones()
        setContent { MaterialTheme(darkColorScheme()) { Surface(Modifier.fillMaxSize()) { Page() } } }
        lifecycleScope.launch {
            while (isActive) {
                tick()
                delay(100)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(type: String?) = Unit
            override fun onDiscoveryStopped(type: String?) = Unit
            override fun onStartDiscoveryFailed(type: String?, error: Int) = Unit
            override fun onStopDiscoveryFailed(type: String?, error: Int) = Unit
            override fun onServiceLost(info: NsdServiceInfo) { runOnUiThread { tvs.removeAll { it.name == info.serviceName } } }
            override fun onServiceFound(info: NsdServiceInfo) = resolve(info)
        }
        discovery = listener
        runCatching { nsd.discoverServices(ListenLink.SERVICE, NsdManager.PROTOCOL_DNS_SD, listener) }
    }

    override fun onStop() {
        super.onStop()
        discovery?.let { runCatching { nsd.stopServiceDiscovery(it) } }
        discovery = null
    }

    override fun onDestroy() {
        disconnect("")
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    private fun resolve(info: NsdServiceInfo, tries: Int = 0) {
        // older phones look up one at a time
        runCatching {
            nsd.resolveService(info, object : NsdManager.ResolveListener {
                override fun onResolveFailed(i: NsdServiceInfo, error: Int) {
                    if (tries < 5) window.decorView.postDelayed({ resolve(info, tries + 1) }, 600)
                }
                override fun onServiceResolved(i: NsdServiceInfo) {
                    val host = i.host?.hostAddress ?: return
                    runOnUiThread { tvs.removeAll { it.name == i.serviceName }; tvs.add(Tv(i.serviceName, host, i.port)) }
                }
            })
        }
    }

    // ---------------------------------------------------------------- the TV

    private fun connect(host: String, port: Int, code: String) {
        disconnect("Connecting…")
        link = ListenLink(host, port, code, Build.MODEL ?: "Phone", clock, this).also { it.start() }
    }

    private fun disconnect(why: String) {
        link?.close()
        link = null
        linked = false
        dropPlayer()
        tvState = null
        title = ""
        status = why
    }

    override fun connected() { linked = true; status = "Connected. Waiting for the video." }
    override fun dropped() { if (link != null) { tvState = null; player?.pause(); status = "Lost the TV. Trying again…" } }
    override fun over(why: String) = disconnect(if (why == "code") "That code isn't right. Look at the TV again." else "Turned off on the TV.")
    override fun state(state: TvState) { tvState = state }

    override fun media(media: TvMedia) {
        dropPlayer()
        title = media.title
        if (media.local || media.url.isBlank()) {
            status = "The TV is playing this one from itself (a torrent or a file). Pick another source on the TV for this test."
            return
        }
        status = "Opening the sound…"
        val sources = PlayerPlaybackNetworking.createDataSourceFactory(this, media.headers)
        val renderers = DefaultRenderersFactory(this).setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER).setEnableDecoderFallback(true)
        player = ExoPlayer.Builder(this, renderers).setMediaSourceFactory(DefaultMediaSourceFactory(sources)).build().apply {
            setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            // only the sound: the picture is thrown away as it arrives
            trackSelectionParameters = trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true).setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .setPreferredAudioLanguage(prefs.getString("language", null) ?: Locale.getDefault().language).build()
            addListener(object : Player.Listener {
                override fun onTracksChanged(tracks: Tracks) = readVoices(tracks)
                override fun onPlayerError(error: PlaybackException) { status = "The phone couldn't open this source (${error.errorCodeName}). Try another one on the TV." }
                override fun onPlaybackStateChanged(state: Int) { if (state == Player.STATE_READY) status = "Listening" }
            })
            val item: MediaItem = playbackMediaItemFromUrl(media.url).let { i ->
                if (i.localConfiguration?.mimeType == null && media.mime != null) i.buildUpon().setMimeType(media.mime).build() else i
            }
            setMediaItem(item, tvState?.positionMs ?: 0L)
            prepare()
        }
    }

    private fun dropPlayer() {
        player?.release()
        player = null
        sync.reset()
        voices = emptyList()
        offBy = null
    }

    private fun readVoices(tracks: Tracks) {
        voices = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }.flatMap { g ->
            (0 until g.length).filter { g.isTrackSupported(it) }.map { i ->
                val f = g.getTrackFormat(i)
                val language = f.language?.takeIf { it != "und" }?.let { Locale.forLanguageTag(it).displayLanguage.replaceFirstChar { c -> c.uppercase() } }
                Voice(listOfNotNull(language, f.label?.takeIf { it.isNotBlank() && it != language }).joinToString(", ").ifBlank { "Unnamed" }, g, i, g.isTrackSelected(i))
            }
        }
    }

    private fun choose(v: Voice) {
        val p = player ?: return
        v.group.getTrackFormat(v.index).language?.let { prefs.edit().putString("language", it).apply() }
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().setOverrideForType(TrackSelectionOverride(v.group.mediaTrackGroup, v.index)).build()
        sync.reset()
    }

    // ---------------------------------------------------------------- staying on the picture

    private fun tick() {
        val p = player ?: return
        val s = tvState ?: return
        if (!clock.ready || p.playbackState == Player.STATE_IDLE) return
        val now = SystemClock.elapsedRealtime()
        // headphones that play late get their sound earlier
        val target = (s.positionAt(clock.nowMs(now)) + (earlier * s.speed).toLong()).coerceAtLeast(0L)
        if (!s.playing) {
            if (p.playWhenReady) p.pause()
            sync.reset()
            if (abs(p.currentPosition - target) > 150 && p.playbackState == Player.STATE_READY) p.seekTo(target)
            return
        }
        if (!p.playWhenReady) p.play()
        when (val step = sync.step(now, target, p.currentPosition, loading = p.playbackState != Player.STATE_READY || !p.isPlaying, tvSpeed = s.speed)) {
            is ListenSync.Step.Seek -> p.seekTo(step.toMs)
            is ListenSync.Step.Speed -> p.setPlaybackSpeed(step.rate)
            ListenSync.Step.None -> {}
        }
        offBy = sync.offByMs
    }

    /** The fine tuning is remembered for each pair of headphones. */
    private fun readHeadphones() {
        val out = (getSystemService(Context.AUDIO_SERVICE) as AudioManager).getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val mine = out.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || (Build.VERSION.SDK_INT >= 31 && it.type == AudioDeviceInfo.TYPE_BLE_HEADSET) }
            ?: out.firstOrNull { it.type in setOf(AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET) }
        headphones = mine?.productName?.toString()?.ifBlank { null } ?: "Phone speaker"
        earlier = prefs.getInt("early:$headphones", 0)
    }

    override fun onResume() {
        super.onResume()
        readHeadphones()
    }

    private fun tune(ms: Int) {
        earlier = ms.coerceIn(-300, 800)
        prefs.edit().putInt("early:$headphones", earlier).apply()
        sync.reset()
    }

    // ---------------------------------------------------------------- the page (plain on purpose)

    @Composable
    private fun Page() {
        var code by remember { mutableStateOf("") }
        var address by remember { mutableStateOf("") }
        Column(Modifier.systemBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Personal Audio test", style = MaterialTheme.typography.headlineSmall)
            if (!linked) {
                Text("1. Put your headphones on.\n2. On the TV, play a show and press Listen on phone.\n3. Type the code from the TV, then tap your TV.")
                OutlinedTextField(code, { t -> code = t.filter { it.isDigit() }.take(6) }, label = { Text("Code on the TV") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                if (status.isNotBlank()) Text(status, color = MaterialTheme.colorScheme.primary)
                if (tvs.isEmpty()) Text("Looking for your TV on this Wi-Fi…")
                tvs.forEach { tv -> Button(onClick = { connect(tv.host, tv.port, code) }, enabled = code.length == 6, modifier = Modifier.fillMaxWidth()) { Text(tv.name) } }
                Text("TV not showing up? Type the address under the code on the TV:")
                OutlinedTextField(address, { address = it.trim().take(60) }, label = { Text("Address, like 192.168.1.20:40000") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                val port = address.substringAfterLast(':', "").toIntOrNull()
                OutlinedButton(onClick = { if (port != null) connect(address.substringBeforeLast(':'), port, code) }, enabled = code.length == 6 && port != null && port in 1..65_535) { Text("Connect") }
            } else {
                if (title.isNotBlank()) Text(title, style = MaterialTheme.typography.titleMedium)
                Text(status, color = MaterialTheme.colorScheme.primary)
                if (voices.isNotEmpty()) {
                    Text(if (voices.size == 1) "This video has only one language. Try another source on the TV." else "Your language")
                    voices.forEach { v ->
                        if (v.on) Button(onClick = {}, modifier = Modifier.fillMaxWidth()) { Text(v.label) }
                        else OutlinedButton(onClick = { choose(v) }, modifier = Modifier.fillMaxWidth()) { Text(v.label) }
                    }
                }
                Text("Timing for $headphones")
                Text("Voices come after the lips? Move it right. Before the lips? Move it left.")
                Slider(value = earlier.toFloat(), onValueChange = { earlier = (it / 10).toInt() * 10 }, onValueChangeFinished = { tune(earlier) }, valueRange = -300f..800f)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { tune(earlier - 20) }) { Text("−20") }
                    OutlinedButton(onClick = { tune(earlier + 20) }) { Text("+20") }
                    OutlinedButton(onClick = { tune(0) }) { Text("Reset") }
                }
                Text("Moved by $earlier ms" + (offBy?.let { ". Phone and TV differ by $it ms" } ?: ". Measuring…"))
                Text("Keep this page open while you listen.")
                OutlinedButton(onClick = { disconnect("") }) { Text("Stop") }
            }
        }
    }

    companion object {
        fun open(context: Context) = context.startActivity(Intent(context, PersonalAudioTestActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
