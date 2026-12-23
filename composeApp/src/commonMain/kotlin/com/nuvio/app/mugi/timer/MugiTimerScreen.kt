package com.nuvio.app.mugi.timer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.app.core.ui.PlatformBackHandler
import com.nuvio.app.voyage.nowMs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The time, renewed every [every] ms while [on]. Reading it only redraws what reads it. */
@Composable
internal fun rememberNow(on: Boolean, every: Long): State<Long> {
    val now = remember { mutableLongStateOf(nowMs()) }
    LaunchedEffect(on, every) {
        now.longValue = nowMs()
        while (on) { delay(every); now.longValue = nowMs() }
    }
    return now
}

private val Digits = TextStyle(fontFeatureSettings = "tnum")

/** The whole timer page: sky of the time of day, timer or stopwatch (owner-approved mockups, Dec 22). */
@Composable
fun MugiTimerScreen(startOnWatch: Boolean = false, onClose: () -> Unit) {
    val state by MugiTimer.state.collectAsState()
    val minute by rememberNow(true, 30_000)
    val hour = remember(minute) { MugiTimerBridge.hour?.invoke() ?: 21f }
    val look = remember(hour) { MugiTimerSky.at(hour) }
    val night = MugiTimerSky.isNight(hour)
    var watch by rememberSaveable { mutableStateOf(startOnWatch) }
    LaunchedEffect(state.kind) { if (state.kind == TimerKind.WATCH) watch = true else if (state.kind == TimerKind.TIMER) watch = false }
    PlatformBackHandler(enabled = true) { onClose() }

    // nothing under this page may react to a touch on it
    BoxWithConstraints(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } }) {
        val low = maxHeight < 560.dp
        MugiTimerSky.Background(look, Modifier.fillMaxSize())
        Column(Modifier.fillMaxSize().safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = if (low) 6.dp else 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(48.dp).glass(look, CircleShape).clickable(role = Role.Button, onClickLabel = "Close", onClick = onClose).semantics { contentDescription = "Close" },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.Close, null, tint = Color.White, modifier = Modifier.size(22.dp)) }
                Spacer(Modifier.weight(1f))
                Row(Modifier.glass(look, CircleShape).padding(4.dp)) {
                    Tab("Timer", !watch, look) { watch = false }
                    Tab("Stopwatch", watch, look) { watch = true }
                }
                Spacer(Modifier.weight(1f))
                Spacer(Modifier.size(48.dp))
            }
            val body = Modifier.weight(1f).widthIn(max = if (low) 760.dp else 480.dp).fillMaxWidth().padding(horizontal = 20.dp)
            when {
                watch && state.kind == TimerKind.TIMER -> Busy("Your timer is still running.", "Stop it and use the stopwatch", look, body) { MugiTimer.stop() }
                !watch && state.kind == TimerKind.WATCH -> Busy("Your stopwatch is still running.", "Stop it and set a timer", look, body) { MugiTimer.stop() }
                watch -> WatchPage(state, look, low, body)
                state.kind == TimerKind.TIMER -> RunPage(state, look, night, low, body)
                else -> SetPage(look, low, body)
            }
        }
    }
}

private fun Modifier.glass(look: SkyLook, shape: androidx.compose.ui.graphics.Shape) = clip(shape).background(look.glass).border(1.dp, Color(0x40FFFFFF), shape)

@Composable
private fun Tab(label: String, on: Boolean, look: SkyLook, onClick: () -> Unit) {
    Box(
        Modifier.heightIn(min = 40.dp).widthIn(min = 96.dp).clip(CircleShape).background(if (on) look.button.last() else Color.Transparent)
            .clickable(role = Role.Tab, onClick = onClick).semantics { selected = on }.padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = if (on) look.onButton else Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
}

@Composable
private fun RowScope.Big(label: String, look: SkyLook, main: Boolean, enabled: Boolean = true, onClick: () -> Unit) = BigButton(label, look, main, Modifier.weight(1f), enabled, onClick)

@Composable
private fun BigButton(label: String, look: SkyLook, main: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier.heightIn(min = 56.dp).clip(CircleShape)
            .then(if (main) Modifier.background(Brush.horizontalGradient(look.button.map { it.copy(alpha = if (enabled) 1f else 0.5f) })) else Modifier.background(look.glass).border(1.dp, Color(0x40FFFFFF), CircleShape))
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = if (main) look.onButton else Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
}

@Composable
private fun Busy(text: String, action: String, look: SkyLook, modifier: Modifier, onStop: () -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(18.dp))
        BigButton(action, look, true, Modifier.fillMaxWidth(), onClick = onStop)
    }
}

/** Side by side when the screen is low (a phone held sideways), otherwise one above the other. */
@Composable
private fun TwoParts(low: Boolean, modifier: Modifier, first: @Composable () -> Unit, second: @Composable ColumnScope.() -> Unit) {
    if (low) Row(modifier.padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) { first() }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp), content = second)
    } else Column(modifier.padding(bottom = 22.dp)) {
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) { first() }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp), content = second)
    }
}

// ---------- setting a timer

private const val ROUNDS = 400

private fun LazyListState.middle(rowPx: Float): Int = firstVisibleItemIndex + if (firstVisibleItemScrollOffset > rowPx / 2) 1 else 0

@Composable
private fun SetPage(look: SkyLook, low: Boolean, modifier: Modifier) {
    val row = if (low) 50.dp else 60.dp
    val hours = rememberLazyListState(24 * ROUNDS / 2)
    val minutes = rememberLazyListState(60 * ROUNDS / 2 + 10)
    val seconds = rememberLazyListState(60 * ROUNDS / 2)
    val rowPx = with(androidx.compose.ui.platform.LocalDensity.current) { row.toPx() }
    val scope = rememberCoroutineScope()
    val chosen by remember(rowPx) { derivedStateOf { ((hours.middle(rowPx) % 24) * 3600L + (minutes.middle(rowPx) % 60) * 60L + seconds.middle(rowPx) % 60) * 1000 } }
    val choices by MugiTimer.choices.collectAsState()
    fun set(min: Int) {
        scope.launch { hours.animateScrollToItem(24 * ROUNDS / 2) }
        scope.launch { minutes.animateScrollToItem(60 * ROUNDS / 2 + min) }
        scope.launch { seconds.animateScrollToItem(60 * ROUNDS / 2) }
    }
    TwoParts(low, modifier, first = {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth()) { listOf("Hours", "Minutes", "Seconds").forEach { Text(it, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, modifier = Modifier.weight(1f)) } }
            Spacer(Modifier.height(6.dp))
            Box(contentAlignment = Alignment.Center) {
                Box(Modifier.fillMaxWidth().height(row + 6.dp).glass(look, RoundedCornerShape(22.dp)))
                Row(Modifier.fillMaxWidth()) {
                    Wheel(hours, 24, "hours", row, if (low) 3 else 5, rowPx, Modifier.weight(1f))
                    Wheel(minutes, 60, "minutes", row, if (low) 3 else 5, rowPx, Modifier.weight(1f))
                    Wheel(seconds, 60, "seconds", row, if (low) 3 else 5, rowPx, Modifier.weight(1f))
                }
            }
        }
    }) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(5, 10, 30).forEach { m ->
                Box(Modifier.weight(1f).heightIn(min = 48.dp).glass(look, CircleShape).clickable(role = Role.Button, onClickLabel = "Set $m minutes") { set(m) }, contentAlignment = Alignment.Center) {
                    Text("$m min", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Column(Modifier.fillMaxWidth().glass(look, RoundedCornerShape(20.dp)).padding(horizontal = 18.dp)) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 54.dp).toggleable(choices.pauseShow, role = Role.Switch) { on -> MugiTimer.choose { it.copy(pauseShow = on) } },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Also pause my show", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                Switch(choices.pauseShow, null, colors = SwitchDefaults.colors(checkedThumbColor = look.onButton, checkedTrackColor = look.button.last(), uncheckedThumbColor = Color.White, uncheckedTrackColor = Color(0x38FFFFFF), uncheckedBorderColor = Color(0x66FFFFFF)))
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x24FFFFFF)))
            Row(Modifier.fillMaxWidth().heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Easy to see", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.width(14.dp))
                Slider(
                    value = choices.seeThrough, onValueChange = { v -> MugiTimer.choose { it.copy(seeThrough = v) } }, valueRange = 0.15f..1f,
                    colors = SliderDefaults.colors(thumbColor = look.button.last(), activeTrackColor = look.button.last(), inactiveTrackColor = Color(0x40FFFFFF)),
                    modifier = Modifier.weight(1f).semantics { contentDescription = "How easy to see the timer is while you read or watch" },
                )
            }
        }
        BigButton("Start", look, true, Modifier.fillMaxWidth(), enabled = chosen > 0) { MugiTimer.start(chosen) }
    }
}

@Composable
private fun Wheel(list: LazyListState, count: Int, unit: String, row: Dp, rows: Int, rowPx: Float, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    val at by remember(rowPx) { derivedStateOf { list.middle(rowPx) } }
    val half = rows / 2
    LazyColumn(
        state = list, flingBehavior = rememberSnapFlingBehavior(list), horizontalAlignment = Alignment.CenterHorizontally,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = row * half),
        modifier = modifier.height(row * rows).clearAndSetSemantics {
            contentDescription = unit
            stateDescription = "${at % count}"
            customActions = listOf(
                CustomAccessibilityAction("More $unit") { scope.launch { list.scrollToItem(at + 1) }; true },
                CustomAccessibilityAction("Fewer $unit") { scope.launch { list.scrollToItem((at - 1).coerceAtLeast(0)) }; true },
            )
        },
    ) {
        items(count * ROUNDS) { i ->
            val off = kotlin.math.abs(i - at)
            Box(Modifier.height(row).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    (i % count).toString().padStart(2, '0'), style = Digits, maxLines = 1,
                    color = Color.White.copy(alpha = when (off) { 0 -> 1f; 1 -> 0.6f; else -> 0.28f }),
                    fontSize = when (off) { 0 -> if (row < 56.dp) 42.sp else 52.sp; 1 -> 32.sp; else -> 23.sp }, fontWeight = if (off == 0) FontWeight.Bold else FontWeight.Medium,
                )
            }
        }
    }
}

// ---------- a timer that's running

@Composable
private fun RunPage(state: TimerState, look: SkyLook, night: Boolean, low: Boolean, modifier: Modifier) {
    val now = rememberNow(state.running, 200)
    TwoParts(low, modifier, first = {
        BoxWithConstraints(contentAlignment = Alignment.Center) {
            val side = minOf(maxWidth, maxHeight, 370.dp)
            Canvas(Modifier.size(side)) { with(MugiTimerSky) { dial(state.leftAt(now.value).toFloat() / state.total.coerceAtLeast(1), look, night) } }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val text by remember(state) { derivedStateOf { TimerText.left(state.leftAt(now.value)) } }
                Text(text, color = Color.White, style = Digits, fontSize = if (text.length > 5) 46.sp else if (low) 54.sp else 66.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(if (state.paused) "Paused" else MugiTimerBridge.clock?.let { "rings at ${it(state.endsAt)}" }.orEmpty(), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            }
        }
    }) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(Modifier.heightIn(min = 48.dp).glass(look, CircleShape).clickable(role = Role.Button) { MugiTimer.add(60_000) }.padding(horizontal = 26.dp), contentAlignment = Alignment.Center) {
                Text("+ 1 minute", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        if (!low) Spacer(Modifier.height(34.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Big("Cancel", look, false) { MugiTimer.stop() }
            Big(if (state.paused) "Carry on" else "Pause", look, true) { if (state.paused) MugiTimer.resume() else MugiTimer.pause() }
        }
    }
}

// ---------- stopwatch

@Composable
private fun WatchPage(state: TimerState, look: SkyLook, low: Boolean, modifier: Modifier) {
    val on = state.kind == TimerKind.WATCH
    val now = rememberNow(on && state.running, 33)
    TwoParts(low, modifier, first = {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val count = if (on) state.countedAt(now.value) else 0L
            Row(verticalAlignment = Alignment.Bottom) {
                val text = TimerText.count(count)
                Text(text, color = Color.White, style = Digits, fontSize = if (text.length > 5) 56.sp else 78.sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.alignByBaseline())
                Text(TimerText.hundredths(count), color = look.light, style = Digits, fontSize = 38.sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.alignByBaseline())
            }
            if (on && state.laps.isNotEmpty()) {
                val laps = remember(state.laps) { state.lapTimes() }
                val best = remember(laps) { if (laps.size > 1) laps.indexOf(laps.min()) else -1 }
                Column(Modifier.padding(top = 18.dp).heightIn(max = 260.dp).fillMaxWidth().glass(look, RoundedCornerShape(22.dp)).verticalScroll(rememberScrollState())) {
                    for (i in laps.indices.reversed()) Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Lap ${i + 1}", color = Color.White, fontSize = 16.sp, modifier = Modifier.width(74.dp))
                        Text(TimerText.count(laps[i]) + TimerText.hundredths(laps[i]) + if (i == best) " · fastest" else "", color = if (i == best) look.light else Color.White, style = Digits, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.weight(1f))
                        Text(TimerText.count(state.laps[i]), color = Color.White, style = Digits, fontSize = 16.sp)
                    }
                }
            }
        }
    }) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            when {
                !on -> Big("Start", look, true) { MugiTimer.startWatch() }
                state.paused -> { Big("Reset", look, false) { MugiTimer.stop() }; Big("Carry on", look, true) { MugiTimer.resume() } }
                else -> { Big("Lap", look, false) { MugiTimer.lap() }; Big("Stop", look, true) { MugiTimer.pause() } }
            }
        }
    }
}
