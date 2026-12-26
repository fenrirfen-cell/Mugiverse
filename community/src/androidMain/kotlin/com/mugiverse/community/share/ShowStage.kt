package com.mugiverse.community.share

import android.view.Surface
import android.view.View
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** The app's player as sharing sees it: only its picture, its sound and its subtitles. Main thread, except [heardNow]. */
interface ShowPlayer {
    /** The picture's shape; 0 x 0 until it's known. */
    val size: StateFlow<Pair<Int, Int>>
    /** The words under the picture right now ("" = none). */
    val subtitles: StateFlow<String>

    /** Draws on [surface] and shows [view] in its own place on the screen. */
    fun drawOn(surface: Surface, width: Int, height: Int, view: View)
    /** Back to its own picture. Returns once it has let go of the surface. */
    fun drawNormally(view: View)

    /** Hands over its sound a little before it's heard: the video's time, left/right pairs, how many, the rate. null = stop. */
    fun listen(ear: ((Double, FloatArray, Int, Int) -> Unit)?)
    /** The video's time that is heard at this moment; NaN while nothing plays. */
    fun heardNow(): Double
    val speed: Float
}

/** Where the app's player and a share meet. A friend sees what stands here, never the phone's screen. */
object ShowStage {
    /** The open player; null while none is open (trailers and MugiTube never stand here). */
    val player = MutableStateFlow<ShowPlayer?>(null)
    /** You're sharing: the next player must be one that can stand here. */
    val wanted = MutableStateFlow(false)
}
