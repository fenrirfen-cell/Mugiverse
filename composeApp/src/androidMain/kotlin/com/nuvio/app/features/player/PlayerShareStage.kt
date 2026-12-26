@file:OptIn(UnstableApi::class)

package com.nuvio.app.features.player

import android.graphics.Canvas
import android.graphics.Rect
import android.view.Surface
import android.view.SurfaceHolder
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.mugiverse.community.share.ShowPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** This player on the stage: a share can take its picture, sound and subtitles, and nothing around them. Main thread. */
internal class PlayerShareStage(
    private val player: ExoPlayer, private val view: PlayerView, private val sound: PlayerSound, override val subtitles: StateFlow<String>, private val tunneling: Boolean,
) : ShowPlayer {
    private val _size = MutableStateFlow(shape(player.videoSize))
    override val size: StateFlow<Pair<Int, Int>> = _size
    private var canvas: Canvasless? = null
    private var gone = false

    private val events = object : Player.Listener {
        override fun onVideoSizeChanged(videoSize: VideoSize) {
            val s = shape(videoSize)
            if (s.first <= 0) return
            _size.value = s
            canvas?.resize(s.first, s.second)
        }
    }

    init { player.addListener(events) }

    private fun shape(v: VideoSize): Pair<Int, Int> = if (v.width <= 0 || v.height <= 0) 0 to 0 else ((v.width * v.pixelWidthHeightRatio).toInt().coerceAtLeast(2) to v.height)

    override fun drawOn(surface: Surface, width: Int, height: Int, view: View) {
        if (gone) return
        // the picture has to come by here: not straight from the chip to the screen
        if (tunneling) tunnel(false)
        val own = Canvasless(surface, width, height)
        canvas = own
        this.view.findViewById<AspectRatioFrameLayout>(androidx.media3.ui.R.id.exo_content_frame)?.addView(view, 1.coerceAtMost(contentCount()), FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        player.setVideoSurfaceHolder(own)
        this.view.videoSurfaceView?.visibility = View.INVISIBLE
    }

    private fun contentCount(): Int = view.findViewById<AspectRatioFrameLayout>(androidx.media3.ui.R.id.exo_content_frame)?.childCount ?: 0

    override fun drawNormally(view: View) {
        canvas = null
        if (!gone) {
            player.clearVideoSurface()
            this.view.videoSurfaceView?.visibility = View.VISIBLE
            (this.view.videoSurfaceView as? android.view.SurfaceView)?.let { player.setVideoSurfaceView(it) }
            if (tunneling) tunnel(true)
        }
        (view.parent as? android.view.ViewGroup)?.removeView(view)
    }

    private fun tunnel(on: Boolean) {
        val now = player.trackSelectionParameters as? DefaultTrackSelector.Parameters ?: return
        player.trackSelectionParameters = now.buildUpon().setTunnelingEnabled(on).build()
    }

    override fun listen(ear: ((Double, FloatArray, Int, Int) -> Unit)?) { sound.share = ear }
    override fun heardNow(): Double = sound.heardNow()
    override val speed: Float get() = sound.speed

    /** The player closes; before it's released. */
    fun leave() {
        if (gone) return
        gone = true
        player.removeListener(events)
        // the next player can only draw there once this one has let go
        if (canvas != null) player.clearVideoSurface()
    }

    /** A place to draw that isn't a view: the player still wants to know its size (for subtitles drawn into the picture). */
    private class Canvasless(private val surface: Surface, private var width: Int, private var height: Int) : SurfaceHolder {
        private val listeners = mutableListOf<SurfaceHolder.Callback>()
        fun resize(w: Int, h: Int) {
            if (w == width && h == height) return
            width = w
            height = h
            listeners.toList().forEach { it.surfaceChanged(this, android.graphics.PixelFormat.OPAQUE, w, h) }
        }
        override fun addCallback(callback: SurfaceHolder.Callback) { listeners += callback }
        override fun removeCallback(callback: SurfaceHolder.Callback) { listeners -= callback }
        override fun getSurface(): Surface = surface
        override fun getSurfaceFrame(): Rect = Rect(0, 0, width, height)
        override fun isCreating(): Boolean = false
        @Deprecated("Deprecated in Java") override fun setType(type: Int) = Unit
        override fun setFixedSize(width: Int, height: Int) = Unit
        override fun setSizeFromLayout() = Unit
        override fun setFormat(format: Int) = Unit
        override fun setKeepScreenOn(screenOn: Boolean) = Unit
        override fun lockCanvas(): Canvas? = null
        override fun lockCanvas(dirty: Rect?): Canvas? = null
        override fun unlockCanvasAndPost(canvas: Canvas?) = Unit
    }
}
