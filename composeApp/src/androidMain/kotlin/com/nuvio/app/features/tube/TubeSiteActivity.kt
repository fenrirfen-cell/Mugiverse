package com.nuvio.app.features.tube

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.os.Bundle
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
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/** YouTube's own website inside Tube, as it is: for when one of Tube's own lists doesn't load, for signing in, and for your list (owner's OK, Dec 24). */
class TubeSiteActivity : ComponentActivity() {
    private var web: WebView? = null
    private var busy by mutableStateOf(true)
    private var failed by mutableStateOf(false)
    private var refused by mutableStateOf(false)
    /** Here to sign in: it closes by itself when that worked. */
    private var signing = false
    private var full by mutableStateOf<View?>(null)
    private var fullDone: WebChromeClient.CustomViewCallback? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        signing = intent.getBooleanExtra(SIGN_IN, false)
        val page = if (signing) TubeRules.SIGN_IN else (savedInstanceState?.getString(PAGE) ?: intent.getStringExtra(PAGE))?.takeIf(TubeRules::onSite) ?: TubeRules.SITE
        if (!TubeBridge.available) { finish(); return }
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).apply { isAppearanceLightStatusBars = false; isAppearanceLightNavigationBars = false }
        TubeStore.ensureLoaded()
        val view = runCatching { newWeb() }.getOrNull()
        if (view == null) {
            Toast.makeText(this, "Android System WebView is missing or updating. Try again in a moment.", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        web = view
        view.loadUrl(page)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (full != null) leaveFullscreen() else if (web?.canGoBack() == true) web?.goBack() else finish()
            }
        })
        setContent {
            Box(Modifier.fillMaxSize().background(tubePage())) {
                Column(Modifier.fillMaxSize().statusBarsPadding()) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 6.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button) { finish() }.semantics { contentDescription = "Back to MugiTube" },
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, tint = Color.White) }
                        Text(if (signing) "Sign in to YouTube" else "YouTube's website", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        if (busy) CircularProgressIndicator(Modifier.size(20.dp), color = TubeColors.Orange, strokeWidth = 2.dp)
                    }
                    Box(Modifier.fillMaxSize().navigationBarsPadding().imePadding()) {
                        AndroidView(factory = { view.also { (it.parent as? ViewGroup)?.removeView(it) } }, modifier = Modifier.fillMaxSize())
                        if (refused) Box(Modifier.fillMaxSize().background(tubePage()).padding(top = 16.dp)) {
                            Note("Google doesn't allow signing in here. That's its rule for sign-ins inside other apps, not a mistake of yours. MugiTube works as before, and in History you can send today's list to YouTube.", "Back to MugiTube") { finish() }
                        }
                        else if (failed) Box(Modifier.fillMaxSize().background(tubePage()).padding(top = 16.dp)) {
                            Note("YouTube's website didn't answer. Check your connection.", "Try again") { failed = false; web?.reload() }
                        }
                    }
                }
                full?.let { f -> AndroidView(factory = { f.also { (it.parent as? ViewGroup)?.removeView(it) } }, modifier = Modifier.fillMaxSize().background(Color.Black)) }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web?.url?.takeIf(TubeRules::onSite)?.let { outState.putString(PAGE, it) }
    }

    override fun onPause() {
        web?.evaluateJavascript("document.querySelectorAll('video').forEach(function(v){v.pause()})", null)
        web?.onPause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        web?.onResume()
    }

    override fun onDestroy() {
        full = null
        web?.let { (it.parent as? ViewGroup)?.removeView(it); it.stopLoading(); it.destroy() }
        web = null
        super.onDestroy()
    }

    private fun leaveFullscreen() {
        if (full == null) return
        full = null
        val callback = fullDone
        fullDone = null
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        WindowCompat.getInsetsController(window, window.decorView).show(WindowInsetsCompat.Type.systemBars())
        runCatching { callback?.onCustomViewHidden() }
    }

    /** Google changes its page without loading a new one, so this hears about every address. */
    private fun at(url: String?) {
        if (url == null || !signing) return
        if (TubeRules.onSignIn(url) && ("/rejected" in url || "disallowed_useragent" in url)) refused = true
        if (TubeRules.onSite(url) && TubeAccount.look()) {
            signing = false
            TubeAccount.keep()
            TubeReader.close()
            TubeNotices.forget()
            Toast.makeText(this, "Signed in to YouTube", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun newWeb() = WebView(this).apply {
        TubeAccount.use(this, player = false)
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
            /** YouTube's pages and Google's sign-in stay here. Other sites open in your browser, and "Open the app" does nothing. */
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (!request.isForMainFrame || TubeRules.onSite(request.url.toString()) || TubeRules.onSignIn(request.url.toString())) return false
                if (request.hasGesture() && request.url.scheme == "https") runCatching { startActivity(Intent(Intent.ACTION_VIEW, request.url)) }
                return true
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) { busy = true }
            override fun onPageFinished(view: WebView, url: String?) { busy = false; at(url) }
            override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) = at(url)

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) failed = true
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                view.post { finish() }
                return true
            }
        }
        webChromeClient = object : WebChromeClient() {
            override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                if (full != null) { callback.onCustomViewHidden(); return }
                full = view
                fullDone = callback
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    hide(WindowInsetsCompat.Type.systemBars())
                }
            }

            override fun onHideCustomView() = leaveFullscreen()
            override fun onPermissionRequest(request: PermissionRequest) = request.deny()
            override fun getDefaultVideoPoster(): Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        }
    }

    companion object {
        private const val PAGE = "page"
        private const val SIGN_IN = "sign_in"
        fun signIn(context: Context): Intent = Intent(context, TubeSiteActivity::class.java).putExtra(SIGN_IN, true)
        fun signOut() { TubeReader.close(); TubeAccount.signOut(); TubeNotices.forget() }
        /** Your own Home or History on YouTube, for Tube's own pages. */
        suspend fun mine(context: Context, what: String, more: String?): TubeMinePage = TubeReader.read(context, what, more)
        fun checkSignIn() { TubeAccount.look() }
        fun intent(context: Context, page: String): Intent = Intent(context, TubeSiteActivity::class.java).putExtra(PAGE, page)
    }
}
