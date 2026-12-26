package com.nuvio.app.features.tube

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewConfiguration
import android.widget.FrameLayout
import kotlin.math.abs

/**
 * Around the player: a finger that goes down on the video pulls it away, as in the YouTube app. Taps, sideways moves
 * (the time bar) and two fingers stay the player's.
 */
@SuppressLint("ViewConstructor")
internal class TubeSwipeDown(context: Context, private val may: () -> Boolean, private val moved: (Float) -> Unit, private val done: (away: Boolean) -> Unit) : FrameLayout(context) {
    private val slop = ViewConfiguration.get(context).scaledTouchSlop * 1.5f
    private val density = resources.displayMetrics.density
    // places on the screen, not in this view: it moves along with the finger
    private var downX = 0f
    private var downY = 0f
    private var from = 0f
    private var one = false
    private var pulling = false
    private var speed: VelocityTracker? = null

    /** The page in the player asks for every movement; this one still gets to look. */
    override fun requestDisallowInterceptTouchEvent(disallowIntercept: Boolean) { parent?.requestDisallowInterceptTouchEvent(disallowIntercept) }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = event.rawX; downY = event.rawY; one = true; pulling = false }
            MotionEvent.ACTION_POINTER_DOWN -> one = false
            MotionEvent.ACTION_MOVE -> {
                val down = event.rawY - downY
                if (one && down > slop && down > 1.5f * abs(event.rawX - downX) && may()) {
                    pulling = true
                    from = event.rawY
                    speed = VelocityTracker.obtain()
                    return true
                }
            }
        }
        return false
    }

    @SuppressLint("ClickableViewAccessibility") // the "Small window" button does the same
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!pulling) return super.onTouchEvent(event)
        val pulled = (event.rawY - from).coerceAtLeast(0f)
        MotionEvent.obtain(event).let { it.setLocation(event.rawX, event.rawY); speed?.addMovement(it); it.recycle() }
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> moved(pulled)
            MotionEvent.ACTION_UP -> {
                speed?.computeCurrentVelocity(1_000)
                end(TubeRules.pulledAway(pulled / density, (speed?.yVelocity ?: 0f) / density))
            }
            MotionEvent.ACTION_CANCEL -> end(false)
        }
        return true
    }

    private fun end(away: Boolean) {
        pulling = false
        speed?.recycle()
        speed = null
        done(away)
    }
}
