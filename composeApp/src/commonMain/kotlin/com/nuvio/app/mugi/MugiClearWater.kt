package com.nuvio.app.mugi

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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.mugi_island_anidrama
import nuvio.composeapp.generated.resources.mugi_island_menu
import nuvio.composeapp.generated.resources.mugi_island_read
import nuvio.composeapp.generated.resources.mugi_island_watch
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
    get() = when (this) {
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

private class Roll(val from: MugiMode, val to: MugiMode, val dir: Int)

/**
 * The bar. [rowFor] gives the tabs to draw for a mode; [canEnter] says which modes are available;
 * [onModeSettled] runs once the roll lands on a new mode (switch tabs / open Read there).
 */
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
    // the mode the bar shows (it leads `mode` while rolling)
    var shown by remember { mutableStateOf(mode) }
    var roll by remember { mutableStateOf<Roll?>(null) }
    val progress = remember { Animatable(0f) }
    val needle = remember { Animatable(MugiModeCycle.indexOf(mode) * 120f) }

    // the app changed mode on its own (a tab, Back, returning from Read): follow it without rolling
    LaunchedEffect(mode) {
        if (roll == null && shown != mode) {
            shown = mode
            needle.snapTo(nearestAngle(needle.value, MugiModeCycle.indexOf(mode)))
        }
    }

    fun next(from: MugiMode, dir: Int): MugiMode? {
        var i = MugiModeCycle.indexOf(from)
        repeat(MugiModeCycle.size - 1) {
            i = (i + dir + MugiModeCycle.size) % MugiModeCycle.size
            if (canEnter(MugiModeCycle[i])) return MugiModeCycle[i]
        }
        return null
    }

    fun startRoll(dir: Int) {
        if (roll != null) return                       // one roll at a time; extra swipes are ignored
        val to = next(shown, dir) ?: return
        val from = shown
        onPopoverChange(false)
        scope.launch {
            val reduce = MugiStyle.reduceMotion()
            roll = Roll(from, to, dir)
            progress.snapTo(0f)
            launch {
                needle.animateTo(needle.value + 120f * dir, if (reduce) tween(0) else tween(ROLL_MS, easing = FastOutSlowInEasing))
            }
            progress.animateTo(1f, if (reduce) tween(0) else tween(ROLL_MS, easing = FastOutSlowInEasing))
            shown = to
            roll = null
            MugiMotion.tap(haptic)
            settle(to)
            if (to == MugiMode.READ) {
                // Read opens in its own screen; once it's up, put this bar back on the mode it was on
                delay(900)
                if (roll == null) {
                    shown = currentMode
                    needle.snapTo(nearestAngle(needle.value, MugiModeCycle.indexOf(currentMode)))
                }
            }
        }
    }

    fun pick(target: MugiMode) {
        onPopoverChange(false)
        if (target == shown || !canEnter(target)) return
        val fwd = (MugiModeCycle.indexOf(target) - MugiModeCycle.indexOf(shown) + 3) % 3
        startRoll(if (fwd == 1) 1 else -1)
    }

    val islandH = 64.dp
    val lensSize = 72.dp
    Box(
        modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars).padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(Modifier.widthIn(max = 560.dp).fillMaxWidth().height(lensSize + 4.dp), contentAlignment = Alignment.BottomCenter) {
            val r = roll
            val p = progress.value
            val fromArt = islandArt(r?.from ?: shown)
            val toArt = islandArt(r?.to ?: shown)
            val rippleColor = (r?.to ?: shown).clearWaterAccent
            // the glass: crossfade between the two tints while rolling, ripple from the lens outward
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(islandH)
                    .drawBehind {
                        if (r == null) {
                            drawPillSlices(fromArt)
                        } else {
                            drawPillSlices(fromArt, 1f - p)
                            drawPillSlices(toArt, p)
                            if (!MugiStyle.reduceMotion() && p in 0.01f..0.99f) {
                                val radius = size.width * 0.55f * p
                                drawCircle(
                                    rippleColor.copy(alpha = 0.28f * (1f - p)),
                                    radius = radius,
                                    center = Offset(size.width / 2, size.height / 2),
                                    style = Stroke(width = 2.dp.toPx()),
                                )
                            }
                        }
                    }
                    .clip(RoundedCornerShape(32.dp)),
            ) {
                val h = with(LocalDensity.current) { islandH.toPx() }
                if (r == null) {
                    TabsRow(rowFor(shown), interactive = !popoverOpen, Modifier.fillMaxSize())
                } else {
                    // barrel: the old row turns away over the top (or bottom), the new one turns in
                    val outRow = rowFor(r.from)
                    val inRow = if (r.to == MugiMode.READ) readPreviewRow() else rowFor(r.to)
                    TabsRow(
                        outRow, interactive = false,
                        Modifier.fillMaxSize().graphicsLayer {
                            cameraDistance = 12f * density
                            rotationX = 90f * p * r.dir
                            translationY = -h * 0.5f * p * r.dir
                            alpha = 1f - p
                        },
                    )
                    TabsRow(
                        inRow, interactive = false,
                        Modifier.fillMaxSize().graphicsLayer {
                            cameraDistance = 12f * density
                            rotationX = -90f * (1f - p) * r.dir
                            translationY = h * 0.5f * (1f - p) * r.dir
                            alpha = p
                        },
                    )
                }
            }
            EternalLens(
                mode = r?.from ?: shown,
                toMode = r?.to,
                progress = p,
                needleAngle = needle.value,
                onTap = { onPopoverChange(!popoverOpen) },
                onSwipe = { dir -> startRoll(dir) },
                modifier = Modifier.align(Alignment.TopCenter).size(lensSize),
            )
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
    val tint = if (item.selected) accent else MugiPalette.Ivory.copy(alpha = 0.86f)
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
        when {
            item.icon != null -> Icon(item.icon, null, tint = tint, modifier = Modifier.size(23.dp))
            item.painter != null -> Icon(item.painter, null, tint = tint, modifier = Modifier.size(23.dp))
        }
        Text(
            item.label, color = tint, fontSize = 11.5.sp, fontFamily = MugiPlayfair, maxLines = 1,
            fontWeight = if (item.selected) FontWeight.Bold else FontWeight.Normal,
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
    val base = lensArt(mode)
    val target = toMode?.let { lensArt(it) }
    val needle = painterResource(Res.drawable.mugi_lens_needle)
    Box(
        modifier
            .clip(CircleShape)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var dy = 0f
                    var dx = 0f
                    var fired = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        val d = change.positionChange()
                        dy += d.y
                        dx += d.x
                        if (!fired && abs(dy) > threshold && abs(dy) > abs(dx)) {
                            fired = true
                            swipe(if (dy < 0) 1 else -1)     // up = forward
                        }
                        if (fired) change.consume()
                        if (!change.pressed) break
                    }
                    if (!fired && abs(dy) < slop && abs(dx) < slop) tap()
                }
            }
            .semantics {
                role = Role.Button
                contentDescription = "Eternal Lens, ${mode.title}. Swipe up or down to change mode"
                onClick(label = "Choose mode") { tap(); true }
                customActions = listOf(
                    CustomAccessibilityAction("Next mode") { swipe(1); true },
                    CustomAccessibilityAction("Previous mode") { swipe(-1); true },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Image(base, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        if (target != null && progress > 0f) {
            Image(target, null, Modifier.fillMaxSize().graphicsLayer { alpha = progress }, contentScale = ContentScale.Fit)
        }
        Image(
            needle, null,
            Modifier.fillMaxSize(NEEDLE_SCALE).graphicsLayer { rotationZ = needleAngle },
            contentScale = ContentScale.Fit,
        )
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
                .drawBehind { drawPillSlices(menuArt) }
                .padding(horizontal = 22.dp, vertical = 10.dp),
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
                            .background(if (selected) m.clearWaterAccent.copy(alpha = 0.22f) else Color.Transparent)
                            .clickable(enabled = enabled, role = Role.Button, onClickLabel = m.title) { onPick(m) }
                            .padding(vertical = 6.dp)
                            .graphicsLayer { alpha = if (enabled) 1f else 0.4f },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Image(painter, null, Modifier.size(48.dp).scale(if (selected) 1.06f else 1f), contentScale = ContentScale.Fit)
                        Text(
                            m.title, color = if (selected) m.clearWaterAccent else MugiPalette.Ivory, fontSize = 12.sp,
                            fontFamily = MugiPlayfair, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            textAlign = TextAlign.Center, maxLines = 1,
                        )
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
                                Icon(action.icon, null, tint = MugiPalette.Gold, modifier = Modifier.size(26.dp))
                            }
                            Text(action.label, color = MugiPalette.Ivory, fontSize = 12.sp, fontFamily = MugiPlayfair, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}
