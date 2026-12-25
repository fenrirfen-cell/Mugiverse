package com.nuvio.app.mugi.timer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import com.nuvio.app.core.ui.PlatformBackHandler
import com.nuvio.app.mugi.MugiGlass
import com.nuvio.app.voyage.nowMs
import kotlin.math.roundToInt

/** Where the button starts and how far it may go. */
object TimerPlace {
    /** Reading: bottom right, above the reader's menu. Watching: top right, away from subtitles. */
    fun start(reading: Boolean, room: Float, menu: Float, top: Float): Float = if (room <= 0f) 0f else (if (reading) (room - menu) / room else top / room).coerceIn(0f, 1f)
    fun right(x: Float, size: Float, width: Float): Boolean = x + size / 2 >= width / 2
}

private val Digits = TextStyle(fontFeatureSettings = "tnum")

/** The reader's menu glass, or the player's black pill with its thin line. */
private fun Modifier.surface(reading: Boolean, shape: Shape): Modifier =
    if (reading) clip(shape).background(MugiGlass.Island).border(1.dp, MugiGlass.Edge, shape)
    else clip(shape).background(Color(0xD6000000)).border(1.dp, Color(0x40FFFFFF), shape)

/** The running time for a menu that has its own timer button; null = no timer on. */
@Composable
fun mugiTimerText(): String? {
    if (!MugiTimerBridge.available) return null
    val state by MugiTimer.state.collectAsState()
    val now by rememberNow(state.running, 500)
    return if (state.on) state.shownAt(now) else null
}

/**
 * The timer's floating button for the reader and the player (owner-approved, Dec 22). It comes and goes with the menu.
 * Only while a timer or stopwatch is on does it stay, see-through, when the menu is hidden. Drag it anywhere; it keeps
 * to the side it's nearest to and remembers one place for reading and one for watching.
 *
 * [inMenu]: the menu has its own timer button (the player's top row, owner-approved Dec 25), which opens and closes this
 * panel. Then nothing floats while the menu shows, so the timer never covers the friends bar.
 */
@Composable
fun MugiTimerFloat(menuVisible: Boolean, reading: Boolean, modifier: Modifier = Modifier, inMenu: androidx.compose.runtime.MutableState<Boolean>? = null) {
    if (!MugiTimerBridge.available) return
    val state by MugiTimer.state.collectAsState()
    val choices by MugiTimer.choices.collectAsState()
    val ownPanel = remember { mutableStateOf(false) }
    var panel by (inMenu ?: ownPanel)
    var page by remember { mutableStateOf<Boolean?>(null) } // the full page; true = on the stopwatch
    var drag by remember { mutableStateOf<Offset?>(null) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val now = rememberNow(state.running, 250)
    OnScreen()
    // the alarm does this too; whoever is first wins
    LaunchedEffect(state) { if (state.kind == TimerKind.TIMER && state.running) { kotlinx.coroutines.delay(state.leftAt(nowMs()) + 400); MugiTimer.finish() } }

    BoxWithConstraints(modifier.fillMaxSize()) {
        if (panel) Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { panel = false } })
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
            val d = LocalDensity.current
            val w = constraints.maxWidth.toFloat()
            val h = constraints.maxHeight.toFloat()
            val roomX = (w - size.width).coerceAtLeast(0f)
            val roomY = (h - size.height).coerceAtLeast(0f)
            val spot = (if (reading) choices.reading else choices.watching)
                ?: TimerSpot(true, with(d) { TimerPlace.start(reading, roomY, 172.dp.toPx(), 74.dp.toPx()) })
            val rest = Offset(if (spot.right) roomX else 0f, roomY * spot.down)
            val goal = drag ?: rest
            val move = if (drag != null) snap<Float>() else spring(dampingRatio = 0.85f, stiffness = 420f)
            val x by animateFloatAsState(goal.x, move, label = "timerX")
            val y by animateFloatAsState(goal.y, move, label = "timerY")
            val solid = menuVisible || panel || drag != null
            val alpha by animateFloatAsState(if (solid) 1f else choices.seeThrough, tween(220), label = "timerAlpha")
            val latest by rememberUpdatedState(Triple(rest, roomX, roomY))
            val wide by rememberUpdatedState(w)

            val floats = if (inMenu != null) state.on && !menuVisible && !panel || drag != null else menuVisible || state.on || panel || drag != null
            AnimatedVisibility(floats, enter = fadeIn(tween(180)), exit = fadeOut(tween(180)), modifier = Modifier.offset { IntOffset(x.roundToInt(), y.roundToInt()) }) {
                val text by remember(state) { derivedStateOf { if (state.on) state.shownAt(now.value) else "" } }
                Row(
                    Modifier.graphicsLayer { this.alpha = if (size == IntSize.Zero) 0f else alpha }.onSizeChanged { size = it }
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { panel = false; drag = latest.first },
                                onDragCancel = { drag = null },
                                onDragEnd = {
                                    val at = drag ?: return@detectDragGestures
                                    val s = TimerSpot(TimerPlace.right(at.x, size.width.toFloat(), wide), if (latest.third > 0f) (at.y / latest.third).coerceIn(0f, 1f) else 0f)
                                    MugiTimer.choose { if (reading) it.copy(reading = s) else it.copy(watching = s) }
                                    drag = null
                                },
                            ) { change, by ->
                                change.consume()
                                drag = drag?.let { Offset((it.x + by.x).coerceIn(0f, latest.second), (it.y + by.y).coerceIn(0f, latest.third)) }
                            }
                        }
                        .heightIn(min = 48.dp).widthIn(min = 48.dp).surface(reading, CircleShape)
                        .clickable(role = Role.Button, onClickLabel = "Timer") { panel = !panel }
                        .semantics { contentDescription = if (state.on) "Timer, $text" + (if (state.paused) ", paused" else "") else "Timer" }
                        .padding(horizontal = if (state.on) 14.dp else 0.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(Icons.Outlined.Timer, null, tint = Color.White, modifier = Modifier.size(24.dp))
                    if (state.on) {
                        Spacer(Modifier.width(8.dp))
                        Text(text, color = if (state.paused) Color(0xFFB7B7C5) else Color.White, style = Digits, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }
            if (panel && inMenu != null) {
                QuickPanel(state, reading, now.value, Modifier.align(Alignment.TopEnd).padding(top = 62.dp), onPage = { watch -> panel = false; page = watch }) { panel = false }
            } else if (panel) {
                val below = rest.y < h * 0.4f
                Box(Modifier.fillMaxSize()) {
                    val gap = with(d) { (size.height + 10.dp.toPx()).toDp() }
                    QuickPanel(
                        state, reading, now.value,
                        Modifier.align(if (below) { if (spot.right) Alignment.TopEnd else Alignment.TopStart } else if (spot.right) Alignment.BottomEnd else Alignment.BottomStart)
                            .padding(top = if (below) with(d) { rest.y.toDp() } + gap else 0.dp, bottom = if (below) 0.dp else with(d) { (h - rest.y - size.height).coerceAtLeast(0f).toDp() } + gap),
                        onPage = { watch -> panel = false; page = watch },
                    ) { panel = false }
                }
            }
        }
        PlatformBackHandler(enabled = panel && page == null) { panel = false }
        if (page == null) TimeIsUp(state, reading)
        page?.let { MugiTimerScreen(startOnWatch = it) { page = null } }
    }
}

/** Counts the pages you can really see now; one that's behind another screen can't say "Time is up". */
@Composable
private fun OnScreen() {
    LifecycleStartEffect(Unit) {
        MugiTimer.hosts++
        onStopOrDispose { MugiTimer.hosts-- }
    }
}

@Composable
private fun QuickPanel(state: TimerState, reading: Boolean, now: Long, modifier: Modifier, onPage: (Boolean) -> Unit, onDone: () -> Unit) {
    Column(modifier.width(280.dp).pointerInput(Unit) { detectTapGestures { } }.surface(reading, RoundedCornerShape(26.dp)).padding(14.dp)) {
        when (state.kind) {
            TimerKind.NONE -> {
                Text("Minutes", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 6.dp, bottom = 10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(15, 30, 60).forEach { m -> Chip("$m") { MugiTimer.start(m * 60_000L); onDone() } } }
                Row(Modifier.padding(top = 4.dp)) {
                    Quiet("Other time") { onPage(false) }
                    Quiet("Stopwatch") { onPage(true) }
                }
            }
            TimerKind.TIMER -> {
                Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(TimerText.left(state.leftAt(now)), color = Color.White, style = Digits, fontSize = 34.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text("of ${TimerText.words(state.total)}", color = Color(0xFFB7B7C5), fontSize = 14.sp)
                }
                Box(Modifier.padding(horizontal = 6.dp, vertical = 12.dp).fillMaxWidth().height(4.dp).clip(CircleShape).background(Color(0x24FFFFFF))) {
                    Box(Modifier.fillMaxWidth((state.leftAt(now).toFloat() / state.total.coerceAtLeast(1)).coerceIn(0f, 1f)).height(4.dp).clip(CircleShape).background(Color(0xFFB7B7C5)))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip(if (state.paused) "Resume" else "Pause") { if (state.paused) MugiTimer.resume() else MugiTimer.pause() }
                    Chip("+ 10") { MugiTimer.add(600_000) }
                    Chip("Stop") { MugiTimer.stop(); onDone() }
                }
            }
            TimerKind.WATCH -> {
                Text(TimerText.count(state.countedAt(now)), color = Color.White, style = Digits, fontSize = 34.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 6.dp, bottom = 10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip(if (state.paused) "Resume" else "Pause") { if (state.paused) MugiTimer.resume() else MugiTimer.pause() }
                    Chip("Laps") { onPage(true) }
                    Chip("Stop") { MugiTimer.stop(); onDone() }
                }
            }
        }
    }
}

@Composable
private fun RowScope.Chip(label: String, onClick: () -> Unit) {
    Box(
        Modifier.weight(1f).heightIn(min = 48.dp).clip(CircleShape).background(Color(0x1FFFFFFF)).clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
}

@Composable
private fun RowScope.Quiet(label: String, onClick: () -> Unit) {
    Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = label, onClick = onClick), contentAlignment = Alignment.Center) {
        Text(label, color = Color(0xFFC9C9D6), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** One quiet line at the bottom, never a box over the page. It goes away by itself after a minute. */
@Composable
private fun BoxScope.TimeIsUp(state: TimerState, reading: Boolean) {
    LaunchedEffect(state.done) { if (state.done) { kotlinx.coroutines.delay(60_000); if (MugiTimer.state.value.done) MugiTimer.stop() } }
    AnimatedVisibility(state.done, enter = fadeIn(tween(300)), exit = fadeOut(tween(200)), modifier = Modifier.align(Alignment.BottomCenter)) {
        Row(
            Modifier.safeDrawingPadding().padding(horizontal = 12.dp, vertical = 14.dp).widthIn(max = 460.dp).fillMaxWidth().surface(reading, CircleShape)
                .semantics { liveRegion = LiveRegionMode.Polite }.padding(start = 18.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Timer, null, tint = Color.White, modifier = Modifier.size(22.dp))
            Text("Time is up", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.weight(1f).padding(start = 10.dp))
            Box(Modifier.heightIn(min = 48.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "10 more minutes") { MugiTimer.add(600_000) }.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                Text("10 more", color = Color(0xFFC9C9D6), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
            Box(Modifier.heightIn(min = 44.dp).clip(CircleShape).background(Color(0x29FFFFFF)).clickable(role = Role.Button, onClickLabel = "Stop") { MugiTimer.stop() }.padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
                Text("Stop", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** For the main app: the "Time is up" line and the full page opened from "Where to?". No button here. */
@Composable
fun MugiTimerHost() {
    if (!MugiTimerBridge.available) return
    val state by MugiTimer.state.collectAsState()
    val page by MugiTimer.page.collectAsState()
    OnScreen()
    Box(Modifier.fillMaxSize()) {
        if (page) MugiTimerScreen { MugiTimer.page.value = false }
        TimeIsUp(state, reading = true)
    }
}

/** "Timer" on the "Where to?" page; shows the time while one is on. */
@Composable
internal fun MugiTimerWorldsButton(modifier: Modifier = Modifier) {
    if (!MugiTimerBridge.available) return
    val state by MugiTimer.state.collectAsState()
    val now by rememberNow(state.running, 500)
    Row(
        modifier.heightIn(min = 46.dp).clip(CircleShape).background(Color(0x1AFFFFFF)).border(1.dp, Color(0x3DFFFFFF), CircleShape)
            .clickable(role = Role.Button, onClickLabel = "Open the timer") { MugiTimer.page.value = true }.padding(start = 14.dp, end = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Timer, null, tint = Color(0xFFFFD66B), modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(8.dp))
        Text(if (state.on) state.shownAt(now) else "Timer", color = Color.White, style = Digits, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}
