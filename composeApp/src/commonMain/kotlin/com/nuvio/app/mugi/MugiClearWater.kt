package com.nuvio.app.mugi

import androidx.compose.ui.graphics.Brush
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.offset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.mugi_island_anidrama
import nuvio.composeapp.generated.resources.mugi_island_menu
import nuvio.composeapp.generated.resources.mugi_island_read
import nuvio.composeapp.generated.resources.mugi_island_watch
import nuvio.composeapp.generated.resources.mugi_mode_icon_ani_drama
import nuvio.composeapp.generated.resources.mugi_mode_icon_assistant
import nuvio.composeapp.generated.resources.mugi_mode_icon_read
import nuvio.composeapp.generated.resources.mugi_mode_icon_watch
import nuvio.composeapp.generated.resources.mugi_lens_anidrama
import nuvio.composeapp.generated.resources.mugi_lens_needle
import nuvio.composeapp.generated.resources.mugi_lens_read
import nuvio.composeapp.generated.resources.mugi_lens_watch
import org.jetbrains.compose.resources.imageResource
import org.jetbrains.compose.resources.painterResource
import kotlin.math.abs
import kotlin.math.max

/*
 * Clear Water island + Eternal Lens: the MugiVerse bottom bar.
 *
 * - The island is the supplied liquid-glass pill, drawn as three slices (round ends kept whole,
 *   middle stretched) so its edges and reflections never distort.
 * - The Eternal Lens sits in the middle. Its brass bezel and glass stay still; only the needle turns.
 * - Swipe up / down on the lens: the tabs roll like a barrel to the next / previous mode
 *   (Watch → Ani-Drama → Read → Watch), the glass tint crossfades, the needle turns 120°, a soft
 *   ripple runs through the glass and a small click plays when it settles. Only the lens takes the
 *   gesture, so scrolling and the tabs keep working.
 * - Tap the lens: a small glass popover with the three medallions (and Assistant).
 */

private const val ROLL_MS = 280
private const val NEEDLE_SCALE = 0.62f

/** Order used by the swipe: up goes forward, down goes back. */
val MugiModeCycle = listOf(MugiMode.WATCH, MugiMode.ANI_DRAMA, MugiMode.READ)

@Composable
private fun islandArt(mode: MugiMode): ImageBitmap = when (mode) {
    MugiMode.WATCH -> imageResource(Res.drawable.mugi_island_watch)
    MugiMode.ANI_DRAMA -> imageResource(Res.drawable.mugi_island_anidrama)
    MugiMode.READ -> imageResource(Res.drawable.mugi_island_read)
}

@Composable
private fun lensArt(mode: MugiMode) = when (mode) {
    MugiMode.WATCH -> painterResource(Res.drawable.mugi_lens_watch)
    MugiMode.ANI_DRAMA -> painterResource(Res.drawable.mugi_lens_anidrama)
    MugiMode.READ -> painterResource(Res.drawable.mugi_lens_read)
}

/** The accent for icons and the underline: red on Watch, purple on Ani-Drama, gold on Read. */
val MugiMode.clearWaterAccent: Color
    get() = if (MugiAppStyle.modern) accent else when (this) {
        MugiMode.WATCH -> Color(0xFFD53842)
        MugiMode.ANI_DRAMA -> Color(0xFF9951DF)
        MugiMode.READ -> Color(0xFFD9AE54)
    }

/** Draws a pill image as left cap · stretched middle · right cap, filling this DrawScope's height. */
fun DrawScope.drawPillSlices(img: ImageBitmap, alpha: Float = 1f) {
    if (alpha <= 0f) return
    val sw = img.width
    val sh = img.height
    val h = size.height
    val w = size.width
    val scale = h / sh
    val capSrc = minOf(sh / 2 + sh / 8, sw / 2 - 1)        // the round end plus a little straight edge
    var capDst = (capSrc * scale).toInt()
    if (capDst * 2 > w) capDst = (w / 2).toInt()
    val hi = h.toInt()
    val wi = w.toInt()
    val fq = FilterQuality.Medium
    drawImage(img, IntOffset(0, 0), IntSize(capSrc, sh), IntOffset(0, 0), IntSize(capDst, hi), alpha = alpha, filterQuality = fq)
    drawImage(
        img, IntOffset(capSrc, 0), IntSize(sw - 2 * capSrc, sh),
        IntOffset(capDst, 0), IntSize(max(0, wi - 2 * capDst), hi), alpha = alpha, filterQuality = fq,
    )
    drawImage(img, IntOffset(sw - capSrc, 0), IntSize(capSrc, sh), IntOffset(wi - capDst, 0), IntSize(capDst, hi), alpha = alpha, filterQuality = fq)
}

/** What a mode's row of tabs looks like (only the current mode's tabs are tappable). */
class ClearWaterRow(val mode: MugiMode, val items: List<MugiNavItem>)

/** Read's tabs, shown while the bar rolls over to Read (Read opens its own bar right after). */
fun readPreviewRow(): ClearWaterRow = ClearWaterRow(
    MugiMode.READ,
    listOf(
        MugiNavItem("Library", true, {}, Icons.Rounded.CollectionsBookmark),
        MugiNavItem("Updates", false, {}, Icons.Rounded.NewReleases),
        MugiNavItem("History", false, {}, Icons.Rounded.History),
        MugiNavItem("Browse", false, {}, Icons.Rounded.Explore),
    ),
)

private class Roll(val from: MugiMode, val to: MugiMode, val dir: Int, val closed: Boolean = false, val name: MugiMode? = to)

/**
 * The bar. [rowFor] gives the tabs to draw for a mode; [canEnter] says which modes are available;
 * [onModeSettled] runs once the roll lands on a new mode (switch tabs / open Read there).
 */
/**
 * The page slide that goes with a mode switch: the page drifts with your finger while you swipe
 * the island, and the new mode's page slides in from the side once it switches. Read by the
 * content area (as a fraction of its width), so the screen never goes blank.
 */
object MugiPageSlide {
    val shift = androidx.compose.runtime.mutableFloatStateOf(0f)
    /** +1 when the last switch was a swipe left (new page from the right), -1 for a swipe right. */
    var lastDir: Int = 1
}

/**
 * Set by the content area while the page scrolls or flings; the island ignores swipes that start
 * within half a second of that, so a scroll can never turn into a mode switch.
 */
object MugiScrollGuard {
    private var last: kotlin.time.TimeMark? = null
    fun scrolled() { last = kotlin.time.TimeSource.Monotonic.markNow() }
    val recentlyScrolled: Boolean get() = last?.let { it.elapsedNow().inWholeMilliseconds < 450 } == true
}

/**
 * Which mode the Watch side should show when Read hands back to it (swipe or lens). Without this,
 * leaving Read for Watch landed on whatever mode the Watch side was last on (often Ani-Drama).
 */
object MugiModeRequest {
    val pending = kotlinx.coroutines.flow.MutableStateFlow<MugiMode?>(null)
    /** True while the MugiVerse bar is on screen (so it, not the old Ani-drama switch, handles requests). */
    var handledByMugi: Boolean = false
    fun request(mode: MugiMode) { pending.value = mode }
}

/** The neighbouring mode in the cycle Watch · Ani-Drama · Read · (Watch again). */
fun mugiNeighbour(from: MugiMode, dir: Int): MugiMode? =
    // Aether (Modern): two environments. Swipe left (forward) from Cinema → Library, swipe right
    // (back) from Library → Cinema; the other way has nowhere to go (no wraparound): it bounces
    if (MugiAether.on) {
        if (from == MugiMode.READ) (if (dir == -1) MugiAether.lastCinema else null) else (if (dir == 1) MugiMode.READ else null)
    } else {
        MugiModeCycle[(MugiModeCycle.indexOf(from) + dir + MugiModeCycle.size) % MugiModeCycle.size]
    }

@Composable
fun ClearWaterBar(
    mode: MugiMode,
    rowFor: (MugiMode) -> ClearWaterRow,
    canEnter: (MugiMode) -> Boolean,
    onModeSettled: (MugiMode) -> Unit,
    popoverOpen: Boolean,
    onPopoverChange: (Boolean) -> Unit,
    extras: List<MugiMenuAction> = emptyList(),
    art: MugiArt,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val currentMode by rememberUpdatedState(mode)
    val settle by rememberUpdatedState(onModeSettled)
    val enter by rememberUpdatedState(canEnter)
    val popOpen by rememberUpdatedState(popoverOpen)
    // the mode the bar shows (it leads `mode` while switching)
    var shown by remember { mutableStateOf(mode) }
    // the swipe in progress: from, to (or `to == from` when that way is closed) and direction
    var roll by remember { mutableStateOf<Roll?>(null) }
    val progress = remember { Animatable(0f) }
    val needle = remember { Animatable(MugiModeCycle.indexOf(mode) * 120f) }
    // after a switch, swipes wait until the new mode is actually on screen (one switch per swipe)
    var busy by remember { mutableStateOf(false) }

    // the app changed mode on its own (a tab, Back, returning from Read): follow it without animating
    LaunchedEffect(mode) {
        if (roll == null && shown != mode) {
            shown = mode
            needle.snapTo(nearestAngle(needle.value, MugiModeCycle.indexOf(mode)))
        }
    }

    // the new mode's page fades up in place (it never slides, so there's never a gap beside it)
    fun slidePageIn(@Suppress("UNUSED_PARAMETER") dir: Int) {
        if (MugiStyle.reduceMotion()) { MugiPageSlide.shift.value = 0f; return }
        scope.launch {
            val a = Animatable(0.4f)
            a.animateTo(0f, tween(240, easing = FastOutSlowInEasing)) { MugiPageSlide.shift.value = value }
        }
    }

    // finish a switch to [to]; [dir] is +1 for forward (swiped left), -1 for back (swiped right)
    fun commit(to: MugiMode, dir: Int) {
        if (busy) return
        busy = true
        onPopoverChange(false)
        val from = shown
        roll = Roll(from, to, dir)
        MugiPageSlide.lastDir = dir
        scope.launch {
            val reduce = MugiStyle.reduceMotion()
            launch {
                needle.animateTo(nearestAngle(needle.value, MugiModeCycle.indexOf(from)) + 120f * dir, if (reduce) tween(0) else tween(400, easing = FastOutSlowInEasing))
            }
            progress.animateTo(1f, if (reduce) tween(0) else tween(250, easing = FastOutSlowInEasing))
            // Read has its own Android activity and dock. Keep the outgoing Modern Cinema
            // controls until it opens, so the legacy mode compass never replaces them mid-switch.
            if (to != MugiMode.READ || !MugiAppStyle.modern || !MugiAether.on) shown = to
            roll = null
            progress.snapTo(0f)
            MugiMotion.tap(haptic)
            // a real switch: the one-time tip has done its job
            MugiMotion.dismissSwipeHint()
            settle(to)
            if (to == MugiMode.READ) {
                // Read opens in its own screen (sliding in); once it's up, put this bar back
                MugiPageSlide.shift.value = 0f
                delay(900)
                shown = currentMode
                needle.snapTo(nearestAngle(needle.value, MugiModeCycle.indexOf(currentMode)))
            } else {
                slidePageIn(dir)
                // wait for the new mode to be on screen before taking another swipe
                kotlinx.coroutines.withTimeoutOrNull(1500) {
                    androidx.compose.runtime.snapshotFlow { currentMode }.first { it == to }
                }
                delay(120)
            }
            busy = false
        }
    }

    fun cancel() {
        val r = roll ?: return
        scope.launch {
            launch { needle.animateTo(nearestAngle(needle.value, MugiModeCycle.indexOf(r.from)), tween(180)) }
            progress.animateTo(0f, tween(180))
            if (roll === r) roll = null
        }
    }

    fun pick(target: MugiMode) {
        onPopoverChange(false)
        if (target == shown || !canEnter(target) || busy) return
        val steps = (MugiModeCycle.indexOf(target) - MugiModeCycle.indexOf(shown) + MugiModeCycle.size) % MugiModeCycle.size
        commit(target, if (steps == 1) 1 else -1)
    }

    fun step(dir: Int) {
        val to = mugiNeighbour(shown, dir) ?: return
        if (canEnter(to)) commit(to, dir)
    }

    val islandH = 64.dp
    val lensSize = 72.dp
    val barDensity = androidx.compose.ui.platform.LocalDensity.current
    val navBottomPx = WindowInsets.navigationBars.getBottom(barDensity).toFloat()
    val modern = MugiAppStyle.modern
    // MugiTube has a bar and a page color of its own
    val barWorld by MugiWorlds.current.collectAsStateWithLifecycle()
    val tubeBar = modern && MugiAether.on && shown != MugiMode.READ && barWorld == MugiWorld.TUBE
    val behind = if (tubeBar) com.nuvio.app.features.tube.tubePage() else paletteFor(shown).background
    val motion by MugiMotion.settings.collectAsStateWithLifecycle()
    Column(
        modifier
            .fillMaxWidth()
            // the bar's real height (lens and the phone's own bottom bar included), for page padding
            .onSizeChanged { MugiBarSpace.height.value = with(barDensity) { it.height.toDp() } }
            // With the phone's own buttons or taskbar at the bottom, the page shouldn't show through
            // under them: a solid strip behind the system bar, fading up to the middle of the island.
            // With gesture navigation (or no bar) this is only a few dp and looks the same as before.
            .drawBehind {
                if (MugiBarSpace.pageFades.value && shown != MugiMode.READ) return@drawBehind
                // design handoff (prototype `.dock:before`): content fades out behind the Fold dock — transparent
                // ~40 dp above it, page colour at 41 % / solid from 70 % — so shelves, dots and titles never sit
                // half-visible under the clear glass (38713 @0:15, 0:43, 0:53), with or without a nav bar
                if (modern && MugiAether.on && shown != MugiMode.READ) {
                    val bg = behind
                    val top = -40.dp.toPx()
                    drawRect(
                        androidx.compose.ui.graphics.Brush.verticalGradient(
                            0f to Color.Transparent, 0.41f to bg.copy(alpha = 0.83f), 0.70f to bg, 1f to bg,
                            startY = top, endY = size.height,
                        ),
                        topLeft = androidx.compose.ui.geometry.Offset(0f, top),
                        size = androidx.compose.ui.geometry.Size(size.width, size.height - top),
                    )
                }
                val nav = navBottomPx
                if (nav > 0f) {
                    val bg = behind
                    val fadeTop = (size.height - nav - 40.dp.toPx()).coerceAtLeast(0f)
                    drawRect(
                        androidx.compose.ui.graphics.Brush.verticalGradient(
                            0f to Color.Transparent, 1f to bg,
                            startY = fadeTop, endY = size.height - nav,
                        ),
                        topLeft = androidx.compose.ui.geometry.Offset(0f, fadeTop),
                        size = androidx.compose.ui.geometry.Size(size.width, size.height - nav - fadeTop),
                    )
                    drawRect(bg, topLeft = androidx.compose.ui.geometry.Offset(0f, size.height - nav), size = androidx.compose.ui.geometry.Size(size.width, nav))
                }
            }
            .windowInsetsPadding(WindowInsets.navigationBars).padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
    // first use only: how to switch worlds (gone after "Got it" or the first real switch)
    // at most twice on its own (counted only when it really shows), or once more when replayed from Settings
    // (the island swipe is off: the round Library button switches, so the swipe tip never shows)
    if (MugiIslandSwipe && motion.swipeModes && MugiMotion.swipeHintEligible(motion)) {
        androidx.compose.runtime.LaunchedEffect(Unit) { MugiMotion.countSwipeHintImpression() }
        MugiSwipeHint(onDismiss = { MugiMotion.dismissSwipeHint() })
        Spacer(Modifier.height(8.dp))
    }
    // the round Library button sits to the left of the island (one switch target per mode)
    val sideTarget = MugiMode.READ.takeIf { shown != MugiMode.READ && canEnter(it) }
    // design handoff (Modern Cinema): the Fold dock — Library circle + the four tabs, clear glass, compacts on scroll
    val foldDock = modern && MugiAether.on && shown != MugiMode.READ
    // a friend's invitation takes over the usual island
    val invited by com.nuvio.app.friends.FriendsBridge.islandInvite.collectAsStateWithLifecycle()
    if (foldDock && invited == null) {
        MugiWorldBar(barWorld, rowFor(shown).items, enabled = !busy && !popoverOpen) { if (!busy) MugiWorlds.openDeck(barWorld) }
    } else if (foldDock) {
        val world by MugiWorlds.current.collectAsStateWithLifecycle()
        MugiFoldCinemaDock(
            items = rowFor(shown).items,
            compact = !com.nuvio.app.readmode.FenrirBarScroll.visible,
            // owner Dec 22: the round button opens the worlds as cards (Watch, Read, Shorts, Tube). Home keeps its own job.
            switchEnabled = !busy && !popoverOpen,
            onSwitch = { if (!busy) MugiWorlds.openDeck(world) },
            switchLabel = "Worlds",
            switchIcon = Icons.Rounded.ViewCarousel,
            accent = when (world) {
                MugiWorld.SHORTS -> Color(0xFFFF9DB4)
                MugiWorld.TUBE -> Color(0xFFFFB08A)
                else -> MugiFold.Cyan
            },
        )
    }
    if (!foldDock) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.Bottom) {
        if (sideTarget != null) {
            MugiModeSideButton(
                label = "Switch to Library",
                icon = Icons.Rounded.AutoStories,
                enabled = !busy && !popoverOpen,
                onClick = { if (!busy && enter(sideTarget)) commit(sideTarget, 1) },
                // centred on the 64 dp pill, which sits at the bottom of the 76 dp lens row
                modifier = Modifier.padding(bottom = (islandH - MugiSideButtonSize) / 2),
            )
            Spacer(Modifier.width(8.dp))
        }
        Box(
            Modifier
                .weight(1f, fill = false)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .height(lensSize + 4.dp)
                // accessible direct switch (Modern): the same move as a swipe, without swiping
                .then(
                    if (MugiAether.on) Modifier.semantics {
                        customActions = listOf(
                            CustomAccessibilityAction(if (shown == MugiMode.READ) "Switch to Cinema" else "Switch to Library") {
                                val d = if (shown == MugiMode.READ) -1 else 1
                                val to = mugiNeighbour(shown, d)
                                if (to != null && !busy && canEnter(to)) { step(d); true } else false
                            },
                        )
                    } else Modifier,
                )
                // Swipe left / right anywhere on the island to switch mode. Only a clear sideways
                // swipe that starts here counts; a tap that barely moves still opens its tab.
                .pointerInput(Unit) {
                    val slop = 12.dp.toPx()
                    // a clear, deliberate swipe: about a third of the bar (a drifting tap never counts)
                    val commitPx = maxOf(80.dp.toPx(), size.width * 0.24f)
                    // a quick flick counts sooner (still clearly sideways)
                    val flickPx = 44.dp.toPx()
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        if (busy || popOpen || MugiScrollGuard.recentlyScrolled) return@awaitEachGesture
                        // the island swipe is off (owner, Dec 13): the round Library button switches
                        if (!MugiIslandSwipe || !MugiMotion.settings.value.swipeModes) return@awaitEachGesture
                        val full = (size.width * 0.42f).coerceAtLeast(commitPx * 1.6f)
                        var dx = 0f
                        var dy = 0f
                        var dir = 0
                        var target: MugiMode? = null
                        var dragging = false
                        var lastTime = down.uptimeMillis
                        var ticked = false
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            lastTime = change.uptimeMillis
                            val d = change.positionChange()
                            dx += d.x
                            dy += d.y
                            if (!dragging) {
                                if (abs(dy) > slop * 1.5f && abs(dy) > abs(dx)) break   // vertical: not ours
                                if (abs(dx) > slop && abs(dx) > abs(dy) * 2f) {
                                    dragging = true
                                    dir = if (dx < 0) 1 else -1               // left = forward
                                    val from = shown
                                    target = mugiNeighbour(from, dir)?.takeIf { enter(it) }
                                    roll = Roll(from, target ?: from, dir, closed = target == null, name = mugiNeighbour(from, dir))
                                    onPopoverChange(false)
                                }
                            }
                            // a swipe that turns mostly vertical (or diagonal) is cancelled
                            if (dragging && abs(dy) > abs(dx) * 0.9f) target = null
                            if (dragging) {
                                event.changes.forEach { it.consume() }       // the tabs and lens don't see it
                                val along = (-dx * dir).coerceAtLeast(0f)
                                val p = if (target == null) (along / full * 0.5f).coerceAtMost(0.5f) else (along / full).coerceIn(0f, 1f)
                                scope.launch { progress.snapTo(p) }
                                if (target != null) {
                                    scope.launch { needle.snapTo(nearestAngle(needle.value, MugiModeCycle.indexOf(shown)) + 120f * dir * p) }
                                    val over = along >= commitPx
                                    if (over && !ticked) { ticked = true; MugiMotion.tap(haptic) }
                                    if (!over) ticked = false
                                }
                            }
                            if (!change.pressed) break
                        }
                        if (dragging) {
                            val t = target
                            if (t != null && ((-dx * dir) >= commitPx || ((-dx * dir) >= flickPx && lastTime - down.uptimeMillis < 220))) commit(t, dir) else cancel()
                        }
                    }
                },
            contentAlignment = Alignment.BottomCenter,
        ) {
            val r = roll
            val p = progress.value
            val fromArt = islandArt(r?.from ?: shown)
            val toArt = islandArt(r?.to ?: shown)
            // the glass: the new mode's colour wipes in from the side you're swiping toward
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(islandH)
                    // no mode that way: the island gives a little and bounces back
                    .graphicsLayer { if (r != null && r.closed) translationX = -r.dir * p * 30.dp.toPx() }
                    .then(
                        if (modern) {
                            // Modern: a plain charcoal pill, the world's colour only on icons and the lens
                            // smoked glass: dark translucent body, a restrained light edge on top (static, no blur)
                            // the shared Modern glass (same material as the Library island)
                            // premium smoked island glass (opaque body, reflection, depth, floating shadow) — same as Library
                            Modifier.mugiIslandGlass(32.dp)
                        } else Modifier,
                    )
                    .drawBehind {
                        if (modern) return@drawBehind
                        drawPillSlices(fromArt)
                        if (r != null && !r.closed && p > 0f) {
                            // the new colour flows in from the side you're swiping toward, with a soft edge
                            val w = size.width
                            val edge = w * p
                            val feather = 22.dp.toPx()
                            val bands = 6
                            if (r.dir == 1) {
                                clipRect(left = w - edge, right = w) { drawPillSlices(toArt) }
                                for (i in 1..bands) {
                                    val l = w - edge - feather * i / bands
                                    clipRect(left = l, right = l + feather / bands) { drawPillSlices(toArt, alpha = 1f - i / (bands + 1f)) }
                                }
                            } else {
                                clipRect(left = 0f, right = edge) { drawPillSlices(toArt) }
                                for (i in 1..bands) {
                                    val l = edge + feather * (i - 1) / bands
                                    clipRect(left = l, right = l + feather / bands) { drawPillSlices(toArt, alpha = 1f - i / (bands + 1f)) }
                                }
                            }
                        }
                    }
                    .clip(RoundedCornerShape(32.dp)),
            ) {
                if (r == null) {
                    TabsRow(rowFor(shown), interactive = !popoverOpen && !busy, Modifier.fillMaxSize())
                } else {
                    // the old tabs slide out as the new mode's tabs slide in, so the island is never empty
                    val travel = with(LocalDensity.current) { 120.dp.toPx() }
                    TabsRow(
                        rowFor(r.from), interactive = false,
                        Modifier.fillMaxSize().graphicsLayer {
                            if (!r.closed) {
                                alpha = (1f - p * 1.3f).coerceIn(0f, 1f)
                                translationX = -r.dir * p * travel
                            }
                        },
                    )
                    if (!r.closed) {
                        val inRow = if (r.to == MugiMode.READ) readPreviewRow() else rowFor(r.to)
                        TabsRow(
                            inRow, interactive = false,
                            Modifier.fillMaxSize().graphicsLayer {
                                alpha = ((p - 0.15f) / 0.6f).coerceIn(0f, 1f)
                                translationX = r.dir * (1f - p) * travel
                            },
                        )
                    }
                }
            }
            EternalLens(
                mode = r?.from ?: shown,
                toMode = r?.to?.takeIf { !r.closed },
                progress = p,
                needleAngle = needle.value,
                // Aether: a plain tap does nothing (Atlas is hidden; the round Library button switches).
                // Voyage keeps its mode popover.
                onTap = { if (!busy && !MugiAether.on) onPopoverChange(!popoverOpen) },
                onSwipe = { dir -> step(dir) },
                modifier = Modifier.align(Alignment.TopCenter).size(lensSize),
            )
            // the destination chip just above the lens: "‹ Ani-Drama" / "Watch ›"
            // remembers the last swipe so the capsule can fade out smoothly after it ends
            var chipRoll by remember { mutableStateOf<Roll?>(null) }
            if (r != null) chipRoll = r
            androidx.compose.animation.AnimatedVisibility(
                visible = r != null && (p > 0.02f || r.closed),
                enter = androidx.compose.animation.fadeIn(tween(120)) + androidx.compose.animation.scaleIn(tween(120), initialScale = 0.9f),
                exit = androidx.compose.animation.fadeOut(tween(160)) + androidx.compose.animation.scaleOut(tween(160), targetScale = 0.9f),
                modifier = Modifier.align(Alignment.TopCenter).offset(y = (-34).dp),
            ) {
                chipRoll?.let { SwitchChip(it, Modifier) }
            }
            if (popoverOpen) {
                EternalLensPopover(
                    current = shown,
                    art = art,
                    canEnter = canEnter,
                    extras = extras,
                    onPick = ::pick,
                    onDismiss = { onPopoverChange(false) },
                    gapPx = with(LocalDensity.current) { 8.dp.roundToPx() },
                )
            }
        }
    }
    // Modern: the glass mode capsule under the compass (left light = Cinema, right = Library); the
    // light follows a swipe toward Library and settles on the mode that's showing
    if (MugiAether.on && !foldDock) { // the Fold dock has no mode capsule (prototype)
        val r = roll
        val toLibrary = r != null && !r.closed && r.to == MugiMode.READ
        val lit = if (shown == MugiMode.READ) 1f else if (toLibrary) progress.value.coerceIn(0f, 1f) else 0f
        Spacer(Modifier.height(5.dp))
        MugiGlass.ModeCapsule(lit, libraryLabel = shown == MugiMode.READ)
    }
    }
}

/** The island's sideways swipe between modes. Off: the round side button is the one switch target. */
const val MugiIslandSwipe = false

private val MugiSideButtonSize = 52.dp

/**
 * The round mode-switch button beside the island ("Library" in Cinema; the Library's twin is "Watch").
 * Clear glass like the island's edge: a light transparent tint (no frosted fill), the island's thin
 * reflective rim and a short highlight along the top edge. 52 dp, so the touch target is over 48 dp.
 */
@Composable
internal fun MugiModeSideButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rim = remember { Brush.linearGradient(*MugiGlass.IslandRim) }
    val compact = MugiIslandCompact.fraction()
    Box(
        modifier
            .size(MugiSideButtonSize)
            // compacts with the island (visual only; the 52 dp touch target stays)
            .graphicsLayer { val s = 1f - 0.12f * compact; scaleX = s; scaleY = s }
            .clip(CircleShape)
            .background(MugiSideButtonTint)
            .border(1.dp, rim, CircleShape)
            .drawBehind {
                // edge highlight: a soft light along the upper rim
                val w = 1.2.dp.toPx()
                val inset = 1.6.dp.toPx()
                drawArc(
                    Color(0x59FFFFFF), startAngle = 205f, sweepAngle = 80f, useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = androidx.compose.ui.geometry.Size(size.width - 2 * inset, size.height - 2 * inset),
                    style = Stroke(w, cap = androidx.compose.ui.graphics.StrokeCap.Round),
                )
            }
            .clickable(enabled = enabled, onClickLabel = label, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = Color(0xFFF5F7FA).copy(alpha = if (enabled) 1f else 0.5f), modifier = Modifier.size(24.dp))
    }
}

/** The side button's clear tint: lets the page show through, a little darker toward the bottom. */
private val MugiSideButtonTint = Brush.verticalGradient(0f to Color(0x1FFFFFFF), 0.45f to Color(0x26101216), 1f to Color(0x4D101216))

/** The one-time tip above the bar. Tapping Got it (or switching once) hides it for good. */
@Composable
fun MugiSwipeHint(onDismiss: () -> Unit) {
    val modern = MugiAppStyle.modern
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .widthIn(max = 520.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(if (modern) MugiModern.SurfaceHigh else Color(0xF23A2414))
            .border(1.dp, if (modern) MugiModern.Border else Color(0xFFD6AF65), shape)
            .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "Swipe the navigation bar to switch worlds.",
            color = if (modern) MugiModern.Text else MugiPalette.Ivory,
            fontFamily = if (modern) null else MugiPlayfair,
            fontSize = 14.sp,
            modifier = Modifier.weight(1f),
        )
        Box(
            Modifier
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(50))
                .clickable(role = Role.Button, onClickLabel = "Got it", onClick = onDismiss)
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "Got it",
                color = if (modern) MugiMode.WATCH.accent else Color(0xFFF2C14E),
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
            )
        }
    }
}

/** The compact capsule naming where the swipe leads: mode-coloured glass, thin gold trim. */
@Composable
private fun SwitchChip(r: Roll, modifier: Modifier) {
    val mode = r.name ?: r.to
    val label = when {
        r.closed -> mode.title
        r.dir == 1 -> "‹  ${mode.title}"
        else -> "${mode.title}  ›"
    }
    val glass = if (r.closed) Color(0xCC3A3A40) else mode.clearWaterAccent.copy(alpha = 0.78f)
    Box(
        modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0xB3100A14))
            .background(glass)
            .border(0.75.dp, if (MugiAppStyle.modern) MugiModern.Border else Color(0xFFD6AF65), RoundedCornerShape(50))
            .padding(horizontal = 16.dp, vertical = 5.dp),
    ) {
        Text(label, color = MugiPalette.Ivory.copy(alpha = if (r.closed) 0.6f else 1f), fontFamily = if (MugiAppStyle.modern) null else MugiPlayfair, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
    }
}

/** Three small dots: the lit one is the mode you're in, and the light moves as you swipe. */
@Composable
private fun ModeDots(current: MugiMode, target: MugiMode?, progress: Float, modifier: Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
        MugiModeCycle.forEach { m ->
            val lit = when (m) {
                current -> if (target != null) 1f - progress else 1f
                target -> progress
                else -> 0f
            }
            val accent = m.clearWaterAccent
            Box(
                Modifier
                    .size((11f + 3f * lit).dp)
                    .clip(CircleShape)
                    .background(accent)
                    .border((1.6f * lit).dp, Color(0xFFF6DA92).copy(alpha = lit), CircleShape),
            )
        }
    }
}

private fun nearestAngle(current: Float, index: Int): Float {
    val base = index * 120f
    val turns = kotlin.math.round((current - base) / 360f)
    return base + turns * 360f
}

@Composable
private fun TabsRow(row: ClearWaterRow, interactive: Boolean, modifier: Modifier) {
    val left = row.items.take(2)
    val right = row.items.drop(2)
    Row(modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        left.forEach { ClearWaterTab(it, row.mode, interactive) }
        Spacer(Modifier.width(84.dp))
        right.forEach { ClearWaterTab(it, row.mode, interactive) }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.ClearWaterTab(item: MugiNavItem, mode: MugiMode, interactive: Boolean) {
    val haptic = LocalHapticFeedback.current
    val accent = mode.clearWaterAccent
    val modern = MugiAppStyle.modern
    val tint = if (item.selected) accent else if (modern) MugiModern.Text.copy(alpha = 0.9f) else MugiPalette.Ivory.copy(alpha = 0.86f)
    Column(
        Modifier
            .weight(1f)
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = interactive, role = Role.Tab, onClickLabel = item.label) {
                MugiMotion.tap(haptic)
                item.onClick()
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        // design handoff p.3/p.4: scrolling down compacts the island visually (smaller icons, labels faded); layout and
        // touch targets never change, so nothing under the finger moves
        val compact = MugiIslandCompact.fraction()
        val iconScale = Modifier.graphicsLayer { val s = 1f - 0.12f * compact; scaleX = s; scaleY = s; translationY = 6.dp.toPx() * compact }
        when {
            item.icon != null -> Icon(item.icon, null, tint = tint, modifier = iconScale.size(23.dp))
            item.painter != null -> Icon(item.painter, null, tint = tint, modifier = iconScale.size(23.dp))
        }
        Text(
            item.label, color = tint, fontSize = if (modern) 12.sp else 11.5.sp, fontFamily = if (modern) null else MugiPlayfair, maxLines = 1,
            fontWeight = if (item.selected) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier.graphicsLayer { alpha = 1f - compact },
        )
        Box(
            Modifier.padding(top = 2.dp).width(14.dp).height(2.dp).clip(RoundedCornerShape(1.dp))
                .background(if (item.selected) accent else Color.Transparent),
        )
    }
}

/**
 * The Eternal Lens: the mode's glass compass with the needle turning on its own. Swipe up / down
 * on it to roll the bar; tap it for the popover.
 */
@Composable
fun EternalLens(
    mode: MugiMode,
    toMode: MugiMode?,
    progress: Float,
    needleAngle: Float,
    onTap: () -> Unit,
    onSwipe: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tap by rememberUpdatedState(onTap)
    val swipe by rememberUpdatedState(onSwipe)
    val threshold = with(LocalDensity.current) { 22.dp.toPx() }
    val slop = with(LocalDensity.current) { 10.dp.toPx() }
    Box(
        modifier
            .clip(CircleShape)
            .pointerInput(Unit) { detectTapGestures(onTap = { tap() }) }
            .semantics {
                role = Role.Button
                contentDescription = if (MugiAether.on) "Compass, Cinema" else "Mode compass, ${mode.title}. Tap to choose a mode"
                if (!MugiAether.on) onClick(label = "Choose mode") { tap(); true }
                customActions = listOf(
                    CustomAccessibilityAction("Next mode") { swipe(1); true },
                    CustomAccessibilityAction("Previous mode") { swipe(-1); true },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        // Approved premium compass, drawn as vectors (Modern matte / Voyage antique brass)
        val look = MugiLookChoice.current.value
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            drawMugiCompass(look, mode.compassRim, needleAngle, toMode?.compassRim, progress)
        }
    }
}

/** The small glass popover above the lens: Watch · Ani-Drama · Read (+ Assistant). */
@Composable
private fun EternalLensPopover(
    current: MugiMode,
    art: MugiArt,
    canEnter: (MugiMode) -> Boolean,
    extras: List<MugiMenuAction>,
    onPick: (MugiMode) -> Unit,
    onDismiss: () -> Unit,
    gapPx: Int,
) {
    val menuArt = imageResource(Res.drawable.mugi_island_menu)
    val appear = remember { Animatable(if (MugiStyle.reduceMotion()) 1f else 0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, tween(220, easing = FastOutSlowInEasing)) }
    // sits right above the lens (the bar is the anchor), kept inside the screen
    val position = remember(gapPx) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize,
            ): IntOffset {
                val x = (anchorBounds.left + (anchorBounds.width - popupContentSize.width) / 2)
                    .coerceIn(0, max(0, windowSize.width - popupContentSize.width))
                val y = (anchorBounds.top - popupContentSize.height - gapPx).coerceAtLeast(0)
                return IntOffset(x, y)
            }
        }
    }
    Popup(
        popupPositionProvider = position,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
    ) {
        Box(
            Modifier
                .graphicsLayer {
                    alpha = appear.value
                    val s = 0.92f + 0.08f * appear.value
                    scaleX = s
                    scaleY = s
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)
                }
                .then(
                    if (MugiAppStyle.modern) {
                        // Modern: a compact matte charcoal island with a thin neutral outline
                        Modifier.clip(RoundedCornerShape(24.dp)).background(Color(0xF21D2028)).border(1.dp, MugiModern.Border, RoundedCornerShape(24.dp))
                    } else {
                        Modifier.drawBehind { drawPillSlices(menuArt) }
                    },
                )
                .padding(horizontal = if (MugiAppStyle.modern) 12.dp else 22.dp, vertical = 10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MugiModeCycle.forEach { m ->
                    val enabled = canEnter(m)
                    val selected = m == current
                    val painter = when (m) {
                        MugiMode.WATCH -> art.watch
                        MugiMode.ANI_DRAMA -> art.aniDrama
                        MugiMode.READ -> art.read
                    }
                    Column(
                        Modifier
                            .width(74.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (selected && !MugiAppStyle.modern) m.clearWaterAccent.copy(alpha = 0.22f) else Color.Transparent)
                            .clickable(enabled = enabled, role = Role.Button, onClickLabel = m.title) { onPick(m) }
                            .padding(vertical = 6.dp)
                            .graphicsLayer { alpha = if (enabled) 1f else 0.4f },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (MugiAppStyle.modern) ModernModeIcon(m.name, Modifier.size(44.dp))
                        else Image(painter, null, Modifier.size(48.dp).scale(if (selected) 1.06f else 1f), contentScale = ContentScale.Fit)
                        Text(
                            m.title, color = if (selected) m.clearWaterAccent else MugiPalette.Ivory, fontSize = 12.sp,
                            fontFamily = MugiPlayfair, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            textAlign = TextAlign.Center, maxLines = 1,
                        )
                        // Modern: the picked world is underlined in its colour
                        if (MugiAppStyle.modern && selected) Box(Modifier.padding(top = 3.dp).width(22.dp).height(2.dp).clip(RoundedCornerShape(1.dp)).background(m.clearWaterAccent))
                    }
                }
                if (extras.isNotEmpty()) {
                    Box(Modifier.width(1.dp).height(52.dp).background(MugiPalette.Gold.copy(alpha = 0.45f)))
                    extras.forEach { action ->
                        Column(
                            Modifier
                                .width(64.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable(role = Role.Button, onClickLabel = action.label) {
                                    onDismiss()
                                    action.onClick()
                                }
                                .padding(vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                                if (MugiAppStyle.modern && action.label.contains("Assistant", true)) ModernModeIcon("ASSISTANT", Modifier.size(44.dp))
                                else Icon(action.icon, null, tint = if (MugiAppStyle.modern) MugiModern.Text else MugiPalette.Gold, modifier = Modifier.size(26.dp))
                            }
                            Text(action.label, color = MugiPalette.Ivory, fontSize = 12.sp, fontFamily = MugiPlayfair, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}


/** How tall the island bar really is right now (0 until it has been measured). */
object MugiBarSpace {
    val height = androidx.compose.runtime.mutableStateOf(0.dp)

    /** The page above fades out by itself behind the bar, so the bar paints nothing (Cinema's pages; set by the tabs). */
    val pageFades = androidx.compose.runtime.mutableStateOf(false)
}


/**
 * Modern mode selector icons: the approved artwork (Watch = crimson clapperboard, Ani-Drama =
 * purple cinematic shrine, Read = golden adventure journal, Assistant = cyan celestial compass),
 * shown in original colours (never tinted) at 34 dp, centred in the slot it is given so the
 * selector's layout, labels, underline and touch targets stay exactly as they were.
 */
@Composable
fun ModernModeIcon(kind: String, modifier: Modifier = Modifier) {
    val res = when (kind) {
        "WATCH" -> Res.drawable.mugi_mode_icon_watch
        "ANI_DRAMA" -> Res.drawable.mugi_mode_icon_ani_drama
        "READ" -> Res.drawable.mugi_mode_icon_read
        else -> Res.drawable.mugi_mode_icon_assistant
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        Image(
            org.jetbrains.compose.resources.painterResource(res), contentDescription = null,
            modifier = Modifier.size(34.dp), contentScale = ContentScale.Fit,
        )
    }
}

/**
 * Island compaction while scrolling down (design handoff p.3/p.4): 0 = full, 1 = compact. Driven by the existing
 * scroll-direction state (FenrirBarScroll); visual only (scale / alpha), Modern only.
 */
object MugiIslandCompact {
    @Composable
    fun fraction(): Float {
        val target = if (MugiAppStyle.modern && !com.nuvio.app.readmode.FenrirBarScroll.visible) 1f else 0f
        return androidx.compose.animation.core.animateFloatAsState(target, androidx.compose.animation.core.tween(220), label = "islandCompact").value
    }
}
