package com.nuvio.app.features.tube

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nuvio.app.features.shorts.ShortsListenService
import com.nuvio.app.features.shorts.ShortsListener
import com.nuvio.app.features.shorts.ShortsWebView
import org.json.JSONArray
import org.json.JSONTokener

/**
 * YouTube's own player for other apps (the IFrame player), in a page of ours. Its buttons, ads and full screen are
 * YouTube's. We only ask it once a second where it is, so you can go on at the same second later.
 */
internal class TubePlayer(private val context: Context, first: TubeVideo, start: Long, private val screen: Screen) {
    interface Screen {
        fun fullscreen(view: View, callback: WebChromeClient.CustomViewCallback)
        fun leaveFullscreen()
        fun gone()
        fun ended()
        fun skipped()
        /** It started or stopped playing. */
        fun turned()
    }

    enum class Trouble { ELSEWHERE_ONLY, REMOVED, NO_ANSWER }

    var video by mutableStateOf(first)
        private set
    var trouble by mutableStateOf<Trouble?>(null)
        private set
    var position by mutableLongStateOf(start)
        private set
    private var length = 0L
    private var state = -1
    private var savedAt = -100L
    /** Paid parts to jump past, each one once: go back into it and it plays. */
    private var skips: List<TubeSkip> = emptyList()
    private var overSaid = false
    private var dead = false
    private val main = Handler(Looper.getMainLooper())
    /** YouTube wants to know which app shows the video (error 153 without it). */
    private val origin = "https://" + context.packageName.lowercase()

    /** Playing, or loading more of it. */
    val playing: Boolean get() = state == 1 || state == 3

    val web: ShortsWebView = newWeb()

    val listener = object : ShortsListener {
        override val title get() = video.title
        override val site get() = video.channel.ifBlank { "MugiTube" }
        override val playing get() = this@TubePlayer.playing
        override val maySkip get() = length > 0
        override val opens get() = TubeWatchActivity::class.java
        override fun toggle() { if (playing) tell("P.pauseVideo()") else { back(); tell("P.playVideo()") } }
        override fun skip(seconds: Int) = tell("P.seekTo(Math.max(0,P.getCurrentTime()+($seconds)),true)")
        override fun stopListening() {
            if (dead || !web.listening) return
            pause()
            main.postDelayed({ if (!dead && web.listening) { web.ordinary(gone = true); web.onPause() } }, 300)
        }
    }

    private fun tell(js: String) {
        if (!dead) web.evaluateJavascript("(function(){try{if(window.P&&R)$js}catch(e){}})()", null)
    }

    /** Also when the player is still loading: it then waits instead of starting while you're away. */
    fun pause() {
        if (!dead) web.evaluateJavascript("window.H=1", null)
        tell("P.pauseVideo()")
    }

    /** You're here again: it may play. */
    fun back() { if (!dead) web.evaluateJavascript("window.H=0", null) }

    fun play(next: TubeVideo, start: Long) {
        keep()
        video = next
        load(next, start)
    }

    /** What the video's own page says about who may play it. Doesn't load anything again. */
    fun members(id: String, on: Boolean) { if (id == video.id && video.members != on) video = video.copy(members = on) }

    fun retry() = load(video, position)

    fun seek(seconds: Long) { back(); tell("{P.seekTo($seconds,true);P.playVideo()}") }

    fun jumpPast(id: String, parts: List<TubeSkip>) { if (id == video.id) skips = parts }

    private fun load(v: TubeVideo, start: Long) {
        trouble = null
        position = start
        length = v.seconds
        state = -1
        savedAt = -100
        skips = emptyList()
        overSaid = false
        if (!TubeRules.isVideoId(v.id)) { trouble = Trouble.REMOVED; return }
        web.loadDataWithBaseURL("$origin/", page(v.id, start), "text/html", "utf-8", null)
        main.removeCallbacks(tick)
        main.postDelayed(tick, 1_000)
    }

    private fun page(id: String, start: Long) = """
        <!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
        <meta name="referrer" content="strict-origin-when-cross-origin">
        <style>html,body{margin:0;height:100%;background:#000;overflow:hidden}#p{display:block;width:100%;height:100%;border:0}</style></head>
        <body><div id="p"></div><script>
        var P=null,R=0,S=-1,E=0,H=0;
        function onYouTubeIframeAPIReady(){P=new YT.Player('p',{width:'100%',height:'100%',videoId:'$id',
          playerVars:{autoplay:1,playsinline:1,rel:0,start:$start,origin:'$origin'},
          events:{onReady:function(e){R=1;if(!H)e.target.playVideo()},onStateChange:function(e){S=e.data;if(H&&S==1)P.pauseVideo()},onError:function(e){E=e.data}}})}
        function now(){try{return [R,S,E,R?Math.floor(P.getCurrentTime()||0):0,R?Math.floor(P.getDuration()||0):0]}catch(e){return [R,S,E,0,0]}}
        </script><script src="https://www.youtube.com/iframe_api" onerror="E=-1"></script></body></html>
    """.trimIndent()

    private var silent = 0
    private val tick = object : Runnable {
        override fun run() {
            if (dead) return
            val asked = video.id
            web.evaluateJavascript("window.now?now():null") { answer -> if (!dead && asked == video.id) hear(answer) }
            main.postDelayed(this, 1_000)
        }
    }

    private fun hear(answer: String?) {
        val a = runCatching { JSONTokener(answer.orEmpty()).nextValue() as? JSONArray }.getOrNull() ?: return
        val ready = a.optInt(0) == 1
        val was = playing
        val wrong = a.optInt(2)
        if (wrong != 0 && trouble == null) {
            trouble = when (wrong) {
                100 -> Trouble.REMOVED
                101, 150, 152, 153 -> Trouble.ELSEWHERE_ONLY
                else -> Trouble.NO_ANSWER
            }
        }
        // the player never came: no connection, or YouTube is blocked on this network
        silent = if (ready) 0 else silent + 1
        if (silent >= 25 && trouble == null) trouble = Trouble.NO_ANSWER
        if (!ready) return
        state = a.optInt(1, -1)
        if (playing != was) { ShortsListenService.changed(); screen.turned() }
        val at = a.optLong(3)
        a.optLong(4).takeIf { it > 0 }?.let { length = it }
        // during an ad and before the start it says 0: that's no reason to lose your place
        if (at <= 0) return
        position = at
        if (state == 1) skips.firstOrNull { at >= it.from && at < it.to - 1 }?.let { part ->
            skips = skips - part
            tell("P.seekTo(${part.to},true)")
            screen.skipped()
        }
        if (state == ENDED) {
            if (savedAt != length) { savedAt = length; TubeStore.at(video, length, length) }
            if (!overSaid) { overSaid = true; main.post { if (!dead) screen.ended() } }
        }
        else if (kotlin.math.abs(at - savedAt) >= 5 || (was && !playing)) keep()
    }

    fun keep() {
        if (state == ENDED || position <= 0 || savedAt == position || state == -1) return
        savedAt = position
        TubeStore.at(video, position, length)
    }

    fun destroy() {
        if (dead) return
        keep()
        dead = true
        main.removeCallbacksAndMessages(null)
        (web.parent as? ViewGroup)?.removeView(web)
        web.stopLoading()
        web.destroy()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun newWeb() = ShortsWebView(context).apply {
        TubeAccount.use(this, player = true)
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        setBackgroundColor(android.graphics.Color.BLACK)
        keepScreenOn = true
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            allowFileAccess = false
            allowContentAccess = false
            setGeolocationEnabled(false)
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }
        webViewClient = object : WebViewClient() {
            /** Links in the player (its title, "Watch on YouTube") open YouTube, not this box. */
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (!request.isForMainFrame) return false
                if (request.hasGesture() && request.url.scheme == "https") openOutside(request.url)
                return true
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.url.toString().endsWith("/iframe_api")) trouble = Trouble.NO_ANSWER
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                main.post { destroy(); screen.gone() }
                return true
            }
        }
        webChromeClient = object : WebChromeClient() {
            override fun onShowCustomView(view: View, callback: CustomViewCallback) = screen.fullscreen(view, callback)
            override fun onHideCustomView() = screen.leaveFullscreen()
            override fun onPermissionRequest(request: PermissionRequest) = request.deny()
            // no grey play picture before the video is there
            override fun getDefaultVideoPoster(): Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        }
    }

    fun openOutside(url: Uri = Uri.parse("https://www.youtube.com/watch?v=${video.id}")) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    // last, when everything it uses is there
    init { load(first, start) }

    private companion object { const val ENDED = 0 }
}
