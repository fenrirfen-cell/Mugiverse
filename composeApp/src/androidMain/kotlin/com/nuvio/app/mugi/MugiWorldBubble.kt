package com.nuvio.app.mugi

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.app.features.shorts.ShortsNav
import com.nuvio.app.features.tube.TubeNav
import com.nuvio.app.readmode.ReadModeBridge
import kotlin.math.roundToInt

private val Round = Color(0xFF2B2B31)
private val Edge = Color(0x2EFFFFFF)
private val Ink = Color(0xFF1C0B12)

private fun iconOf(world: MugiWorld): ImageVector = when (world) {
    MugiWorld.WATCH -> Icons.Rounded.Tv
    MugiWorld.READ -> Icons.Rounded.AutoStories
    MugiWorld.SHORTS -> Icons.Rounded.PhoneAndroid
    MugiWorld.TUBE -> Icons.Rounded.SmartDisplay
}

/** From a screen of its own (a drama, a video) to [world]; tapping the world you're in goes to its home. */
fun Activity.goToWorld(world: MugiWorld) {
    if (world == MugiWorld.READ) ReadModeBridge.openRead?.invoke()
    else {
        MugiWorlds.show(world)
        if (world == MugiWorld.SHORTS) { ShortsNav.page.value = ShortsNav.Page.HOME; ShortsNav.toTop.value++ }
        if (world == MugiWorld.TUBE) TubeNav.page.value = TubeNav.Page.HOME
        // opened from a notification there's nothing behind this screen
        if (isTaskRoot) packageManager.getLaunchIntentForPackage(packageName)?.let { runCatching { startActivity(it) } }
    }
    finish()
}

/**
 * The floating worlds bubble (owner-approved mockup, Dec 26): tap it for the worlds with their names, drag it where you
 * like, or hold it, slide to a world and let go. While the page scrolls ([busy]) it fades and lets your taps through.
 */
@Composable
fun MugiWorldBubble(current: MugiWorld, accent: Color, busy: Boolean, topGap: Dp, modifier: Modifier = Modifier, onOpen: (Boolean) -> Unit = {}, onPick: (MugiWorld) -> Unit) {
    val worlds = remember(current) { MugiBubble.order(MugiWorlds.available(ReadModeBridge.isAvailable), current) }
    if (worlds.size < 2) return
    var open by remember { mutableStateOf(false) }
    var under by remember { mutableStateOf<Int?>(null) }
    var spot by remember { mutableStateOf(MugiBubble.load()) }
    val haptics = LocalHapticFeedback.current
    val pick by rememberUpdatedState(onPick)
    LaunchedEffect(open) { onOpen(open); if (!open) under = null }
    val told by rememberUpdatedState(onOpen)
    DisposableEffect(Unit) { onDispose { told(false) } }
    BackHandler(enabled = open) { open = false }
    val seen by animateFloatAsState(if (busy && !open) 0.25f else 1f, tween(180), label = "bubble")
    val shown by animateFloatAsState(if (open) 1f else 0f, tween(170), label = "worlds")

    BoxWithConstraints(modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val wide = with(density) { maxWidth.toPx() }
        val tall = with(density) { maxHeight.toPx() }
        val size = with(density) { 50.dp.toPx() }
        val gap = with(density) { 12.dp.toPx() }
        val top = with(density) { topGap.toPx() }
        val spaceX = (wide - size - 2 * gap).coerceAtLeast(1f)
        val spaceY = (tall - top - size - 2 * gap).coerceAtLeast(1f)
        val x = gap + spot.x * spaceX
        val y = top + gap + spot.y * spaceY
        // above it there's the header, so there's less room than on the screen as a whole
        val plan = MugiBubble.plan(x, y - top, wide, tall - top, size, with(density) { 62.dp.toPx() }, with(density) { 160.dp.toPx() })
        val nowPlan by rememberUpdatedState(plan)
        val at by rememberUpdatedState(Offset(x, y))
        val space by rememberUpdatedState(Offset(spaceX, spaceY))
        val nowTop by rememberUpdatedState(top)
        val nowWorlds by rememberUpdatedState(worlds)

        if (open || shown > 0f) {
            val middle = Offset(x + size / 2, y + (if (plan.up) -1 else 1) * size * 2)
            Box(
                Modifier.fillMaxSize().graphicsLayer { alpha = shown }
                    .background(Brush.radialGradient(0f to Color(0xF2000000), 0.4f to Color(0xE6000000), 0.7f to Color(0x99000000), 1f to Color(0x33000000), center = middle, radius = with(density) { 380.dp.toPx() }))
                    // anywhere else only closes it: nothing behind it gets the tap
                    .clickable(enabled = open, interactionSource = null, indication = null, onClickLabel = "Close") { open = false },
            )
            worlds.forEachIndexed { i, world ->
                val here = world == current
                val lit = here || under == i
                val icon = @Composable {
                    Box(
                        Modifier.size(50.dp).clip(CircleShape).background(if (here) accent else if (under == i) Color.White else Round).border(1.dp, if (lit) Color.Transparent else Edge, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { Icon(iconOf(world), null, tint = if (lit) Ink else Color.White, modifier = Modifier.size(23.dp)) }
                }
                val name = @Composable { Text(world.title, color = if (here) accent else Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
                Row(
                    Modifier.offset { IntOffset((if (plan.left) plan.iconX(i) + size - 160.dp.toPx() else plan.iconX(i)).roundToInt(), (nowTop + plan.iconY(i)).roundToInt()) }
                        .width(160.dp).graphicsLayer { alpha = shown; translationY = (1f - shown) * (if (plan.up) 1 else -1) * 14.dp.toPx() }
                        .clickable(enabled = open, interactionSource = null, indication = null, role = Role.Button) { open = false; pick(world) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(13.dp, if (plan.left) Alignment.End else Alignment.Start),
                ) { if (plan.left) { name(); icon() } else { icon(); name() } }
            }
        }

        val touch = if (busy && !open) Modifier else Modifier.pointerInput(Unit) {
            val hold = 280L
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                val wasOpen = open
                var moved = Offset.Zero
                var up = false
                // a tap, a drag or a hold: whichever comes first
                val settled = withTimeoutOrNull(hold) {
                    while (true) {
                        val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        moved += c.positionChange()
                        if (c.changedToUp()) { c.consume(); up = true; break }
                        c.consume()
                        if (moved.getDistance() > viewConfiguration.touchSlop) break
                    }
                    true
                }
                if (up) { open = !wasOpen; return@awaitEachGesture }
                if (wasOpen) {
                    while (true) { val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break; c.consume(); if (!c.pressed) break }
                    open = false
                    return@awaitEachGesture
                }
                if (settled == null) {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    open = true
                    while (true) {
                        val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        c.consume()
                        val finger = at + c.position
                        val now = nowPlan.at(finger.x, finger.y - nowTop, nowWorlds.size)
                        if (now != under) { under = now; if (now != null) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                        if (!c.pressed) {
                            // let go on the bubble itself: the worlds stay, so you can still tap one
                            under?.let { i -> open = false; pick(nowWorlds[i]) }
                            break
                        }
                    }
                } else {
                    var place = Offset(spot.x * space.x, spot.y * space.y) + moved
                    while (true) {
                        spot = MugiBubble.Spot((place.x / space.x).coerceIn(0f, 1f), (place.y / space.y).coerceIn(0f, 1f))
                        val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        place += c.positionChange()
                        c.consume()
                        if (!c.pressed) break
                    }
                    MugiBubble.save(spot)
                }
            }
        }
        Box(
            Modifier.offset { IntOffset(x.roundToInt(), y.roundToInt()) }.graphicsLayer { alpha = seen }.size(50.dp)
                .shadow(6.dp, CircleShape).clip(CircleShape).background(if (open) Color.White else Round).border(1.dp, if (open) Color.Transparent else Edge, CircleShape)
                .semantics { role = Role.Button; contentDescription = if (open) "Close worlds" else "Switch worlds"; onClick { open = !open; true } }
                .then(touch),
            contentAlignment = Alignment.Center,
        ) { Icon(if (open) Icons.Rounded.Close else iconOf(current), null, tint = if (open) Ink else Color.White, modifier = Modifier.size(23.dp)) }
    }
}
