package com.nuvio.app.features.shorts

import android.webkit.WebView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** Talks with [ShortsSpeed.script] in the page; every part of a page that has a video gets its own line. */
internal class ShortsSpeedControl {
    var speed by mutableStateOf(picked)
        private set
    /** A video is on screen. */
    var here by mutableStateOf(false)
        private set
    var playing by mutableStateOf(false)
        private set
    /** The slider shows now (it leaves by itself while the video plays; tap the video for it). */
    var shown by mutableStateOf(false)
        private set
    var choosing by mutableStateOf(false)
        private set
    var holding by mutableStateOf(false)
        private set
    /** The video fills the page now. */
    var big by mutableStateOf(false)
        private set
    var maySpeed by mutableStateOf(true)
        private set
    var maySkip by mutableStateOf(true)
        private set
    /** Racing forward or back: how far it has come, in seconds. */
    var moved by mutableStateOf<Int?>(null)
        private set
    /** Where the video is and how long it is; null until the page says so. */
    var time by mutableStateOf<ShortsSpeed.Said.Time?>(null)
        private set
    /** Your finger is on the slider: the second you'd land on. */
    var sliding by mutableStateOf<Int?>(null)
        private set
    /** Goes up with every tap on the video itself. */
    var taps by mutableIntStateOf(0)
        private set
    /** Goes up with every touch of the slider's bar, so it waits a little longer before it leaves. */
    var touched by mutableIntStateOf(0)
        private set

    /** Playing, paused, or another page: the notification of background listening follows. */
    var changed: (() -> Unit)? = null

    private val lines = ArrayDeque<JavaScriptReplyProxy>()
    private var current: JavaScriptReplyProxy? = null
    private var racing = false

    /** Older WebViews can't do this: then nothing is shown. */
    fun listen(web: WebView) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER) || !WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return
        val door = "mugi" + java.util.UUID.randomUUID().toString().filter { it.isLetterOrDigit() }
        runCatching {
            WebViewCompat.addWebMessageListener(web, door, setOf("*")) { _, message, _, _, line -> heard(runCatching { message.data }.getOrNull(), line) }
            WebViewCompat.addDocumentStartJavaScript(web, ShortsSpeed.script(door), setOf("*"))
        }
    }

    private fun heard(text: String?, line: JavaScriptReplyProxy) {
        when (val said = ShortsSpeed.read(text) ?: return) {
            ShortsSpeed.Said.Hello -> {
                if (line !in lines) { lines.addLast(line); if (lines.size > 8) lines.removeFirst() }
                if (speed != 1f) tell(line, "rate:$speed")
                tell(line, wantsBig())
            }
            is ShortsSpeed.Said.Here ->
                if (said.on) { if (current == null || !here) follow(line) } else if (line == current) { here = false; big = false; stopRace() }
            is ShortsSpeed.Said.Playing -> {
                if (said.on && line != current && !playing) follow(line)
                if (line == current && playing != said.on) { playing = said.on; show(); changed?.invoke() }
            }
            is ShortsSpeed.Said.Tapped -> {
                if (line != current) follow(line)
                maySpeed = said.speed; maySkip = said.skip
                taps++
                if (shown && playing) hide() else show()
            }
            is ShortsSpeed.Said.Allows -> if (line == current) {
                maySpeed = said.speed; maySkip = said.skip
                if (!said.speed) { choosing = false; pick(1f) }
            }
            is ShortsSpeed.Said.Full -> if (line == current || !said.on) big = said.on && ShortsStore.state.value.big
            is ShortsSpeed.Said.Holding -> { holding = said.on; if (said.on) hide() }
            is ShortsSpeed.Said.Time -> if (line == current) time = said
            is ShortsSpeed.Said.Moved -> if (racing && line == current) moved = said.seconds
        }
    }

    private fun follow(line: JavaScriptReplyProxy) {
        stopRace()
        current = line
        here = true
        maySpeed = true; maySkip = true
        time = null; sliding = null
        tell(line, wantsBig())
        tell(line, "time:0")
        show()
    }

    private fun wantsBig() = if (ShortsStore.state.value.big) "full:1" else "full:0"

    /** Full screen or not; it stays that way for the next video. */
    fun toggleBig() {
        // what you see decides, not what was picked before: a video that isn't big yet gets big
        val on = !big
        ShortsStore.big(on)
        touched++
        if (!on) big = false
        lines.toList().forEach { tell(it, if (on && it == current) "full:2" else wantsBig()) }
    }

    private fun tell(line: JavaScriptReplyProxy, text: String) { runCatching { line.postMessage(text) } }
    private fun tell(text: String) { touched++; current?.let { tell(it, text) } }

    fun toggle() = tell("toggle:0")
    fun skip(seconds: Int) = tell("skip:$seconds")
    fun slide(to: Int?) { sliding = to }
    fun slid() {
        val to = sliding ?: return
        sliding = null
        // there at once; the page tells the real second a moment later
        time = time?.copy(at = to)
        tell("seek:$to")
    }
    fun race(way: Int) { racing = true; moved = 0; tell("scan:$way") }
    fun stopRace() { if (racing) { racing = false; moved = null; tell("scan:0") } }
    fun choose() { touched++; choosing = !choosing }
    fun pick(to: Float) {
        touched++
        speed = to
        picked = to
        lines.toList().forEach { tell(it, "rate:$to") }
        choosing = false
    }
    /** Another tab may have picked a new speed meanwhile. */
    fun catchUp() { if (speed != picked) pick(picked); lines.toList().forEach { tell(it, wantsBig()) } }
    fun show() { shown = true; touched++ }
    fun hide() { shown = false; choosing = false }
    fun newPage() { stopRace(); hide(); holding = false; here = false; playing = false; big = false; time = null; sliding = null; lines.clear(); current = null; changed?.invoke() }

    private companion object {
        /** Stays the same for the next episode or site, until the app is closed. */
        var picked = 1f
    }
}

private val Pill = RoundedCornerShape(50)
private val Glass = Brush.linearGradient(listOf(Color(0xFA6A2558), Color(0xFA451B3D), Color(0xFA7A2650)))
private val Rim = Color(0x73FFC4D6)
private val Quiet = Color(0xFFE9DCE6)

private fun Modifier.roseBar(shape: Shape): Modifier = clip(shape).background(Glass).border(1.dp, Rim, shape)

/**
 * The fast-forward bar (owner-approved mockup, Dec 24): the Library's slider, for the video. Tap the video and it comes up
 * from the bottom; slide to go somewhere else, the buttons are under it. While the video plays it leaves by itself.
 *
 * [wide]: over the site's own full screen, which has its own way out. When the video fills the screen the site's own
 * buttons (next episode, sound) are at its bottom, so the bar stays just above those.
 */
@Composable
internal fun ShortsSpeedLayer(control: ShortsSpeedControl, wide: Boolean) {
    LaunchedEffect(control.shown, control.touched, control.choosing, control.playing, control.moved != null, control.sliding != null) {
        if (control.shown && control.playing && control.moved == null && control.sliding == null) { delay(if (control.choosing) 7_000 else 4_000); control.hide() }
    }
    BoxWithConstraints(Modifier.fillMaxSize().then(if (wide || control.big) Modifier.windowInsetsPadding(WindowInsets.safeDrawing) else Modifier)) {
        // a phone on its side: no names under the buttons, so the picture keeps its room
        val low = maxHeight < 480.dp
        val lift by animateDpAsState(if (wide || control.big) 80.dp else 12.dp, label = "lift")

        AnimatedVisibility(control.holding, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.TopCenter).padding(top = 14.dp)) {
            Row(
                Modifier.roseBar(Pill).padding(horizontal = 18.dp, vertical = 7.dp).semantics(mergeDescendants = true) { contentDescription = "Playing at double speed" },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(ShortsSpeed.label(ShortsSpeed.HOLD), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Icon(Icons.Rounded.FastForward, null, tint = Color.White, modifier = Modifier.size(21.dp))
            }
        }

        AnimatedVisibility(
            control.here && control.shown, enter = fadeIn(tween(160)) + slideInVertically { it / 2 }, exit = fadeOut(tween(220)) + slideOutVertically { it / 2 },
            modifier = Modifier.align(Alignment.BottomCenter).padding(start = 12.dp, end = 12.dp, bottom = lift),
        ) {
            Column(Modifier.widthIn(max = 560.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                if (control.choosing && control.maySpeed) Speeds(control)
                val moved = control.moved
                if (moved != null) Bubble((if (moved > 0) "+" else if (moved < 0) "\u2212" else "") + "${kotlin.math.abs(moved)}s", null)
                val time = control.time
                val slot = control.sliding
                if (slot != null && time != null) Bubble(ShortsSpeed.clock(slot), slot.toFloat() / time.of)
                Column(
                    Modifier.fillMaxWidth().roseBar(RoundedCornerShape(32.dp))
                        // a touch between the buttons isn't one on the video
                        .pointerInput(control) { detectTapGestures { control.show() } }.padding(horizontal = 6.dp, vertical = 6.dp),
                ) {
                    if (time != null) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Clock(ShortsSpeed.clock(slot ?: time.at))
                        Slider(control, time, Modifier.weight(1f))
                        Clock(ShortsSpeed.clock(time.of))
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        val each = Modifier.weight(1f).height(if (low) 48.dp else 56.dp)
                        if (control.maySpeed) BarButton(each, if (low) null else "Speed", "Speed ${ShortsSpeed.label(control.speed)}. Change", control::choose) {
                            Text(ShortsSpeed.label(control.speed), color = if (control.speed != 1f) ShortsColors.Rose else Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        }
                        if (control.maySkip) RaceButton(each, control, -1, Icons.Rounded.FastRewind, "Back 10", low)
                        BarButton(each, null, if (control.playing) "Pause" else "Play", control::toggle) {
                            Box(
                                Modifier.size(46.dp).background(Brush.radialGradient(0f to Color(0xFFFFE3EB), 0.55f to ShortsColors.Rose, 1f to Color(0xFFE2618C)), CircleShape).border(1.dp, Color(0x8CFFFFFF), CircleShape),
                                contentAlignment = Alignment.Center,
                            ) { Icon(if (control.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, tint = ShortsColors.Ink, modifier = Modifier.size(28.dp)) }
                        }
                        if (control.maySkip) RaceButton(each, control, 1, Icons.Rounded.FastForward, "Forward 10", low)
                        if (!wide) BarButton(each, if (low) null else if (control.big) "Smaller" else "Full", if (control.big) "Smaller, show the page" else "Full screen", control::toggleBig) {
                            Icon(if (control.big) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen, null, tint = Color.White, modifier = Modifier.size(26.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Clock(text: String) {
    Text(text, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1, softWrap = false, modifier = Modifier.widthIn(min = 48.dp).padding(horizontal = 6.dp))
}

/** Room at both ends of the slider, so its first and last second are easy to reach. */
private val Ends = 10.dp

/** The Library's thumbwheel, as a time line: rose up to where you are. Nothing moves in the video until you let go. */
@Composable
private fun Slider(control: ShortsSpeedControl, time: ShortsSpeed.Said.Time, modifier: Modifier) {
    val of by rememberUpdatedState(time.of)
    val at = (control.sliding ?: time.at).toFloat() / time.of
    val haptic = LocalHapticFeedback.current
    Box(
        modifier.height(48.dp).systemGestureExclusion()
            .semantics {
                contentDescription = "Where you are in the video"
                stateDescription = "${ShortsSpeed.clock(time.at)} of ${ShortsSpeed.clock(time.of)}"
                if (control.maySkip) {
                    progressBarRangeInfo = ProgressBarRangeInfo(time.at.toFloat(), 0f..time.of.toFloat())
                    setProgress { control.slide(it.roundToInt().coerceIn(0, time.of)); control.slid(); true }
                }
            }
            .then(
                if (!control.maySkip) Modifier else Modifier.pointerInput(control) {
                    val end = Ends.toPx()
                    fun second(x: Float) = ((x - end) / (size.width - 2 * end) * of).roundToInt().coerceIn(0, of)
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        control.slide(second(down.position.x))
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        var kept = false
                        try {
                            while (true) {
                                val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                c.consume()
                                if (!c.pressed) { kept = true; break }
                                control.slide(second(c.position.x))
                            }
                        } finally {
                            if (kept) control.slid() else control.slide(null)
                        }
                    }
                },
            )
            .drawBehind {
                val end = Ends.toPx()
                val room = size.width - 2 * end
                val marks = (room / 11.dp.toPx()).toInt().coerceAtLeast(8)
                val mid = size.height / 2
                fun line(x: Float, half: Float, wide: Float, color: Color) = drawLine(color, Offset(x, mid - half), Offset(x, mid + half), wide, StrokeCap.Round)
                for (n in 0..marks) {
                    val f = n.toFloat() / marks
                    line(end + room * f, (if (n % 5 == 0) 11.dp else 7.dp).toPx(), 2.dp.toPx(), if (f <= at) ShortsColors.Rose else Color(0x6BFFFFFF))
                }
                val x = end + room * at.coerceIn(0f, 1f)
                val tall = 17.dp.toPx()
                line(x, tall, 15.dp.toPx(), ShortsColors.Rose.copy(alpha = 0.22f))
                line(x, tall, 8.dp.toPx(), ShortsColors.Rose.copy(alpha = 0.45f))
                line(x, tall, 3.5.dp.toPx(), Color(0xFFFFF1F5))
            },
    )
}

/** Where you'd land, over your finger ([at] = 0..1 of the video), or in the middle. */
@Composable
private fun Bubble(text: String, at: Float?) {
    // over the slider itself: the two clocks beside it are about as wide as this
    Box(Modifier.fillMaxWidth().padding(horizontal = if (at == null) 0.dp else 34.dp).padding(bottom = 8.dp), contentAlignment = BiasAlignment(if (at == null) 0f else at.coerceIn(0f, 1f) * 2 - 1, 0f)) {
        Text(text, color = ShortsColors.Ink, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, modifier = Modifier.background(ShortsColors.Rose, Pill).padding(horizontal = 14.dp, vertical = 6.dp))
    }
}

@Composable
private fun Speeds(control: ShortsSpeedControl) {
    Row(Modifier.padding(bottom = 8.dp).fillMaxWidth().roseBar(Pill).padding(4.dp)) {
        ShortsSpeed.speeds.forEach { s ->
            val lit = s == control.speed
            Box(
                Modifier.weight(1f).height(48.dp).clip(Pill).background(if (lit) ShortsColors.Rose else Color.Transparent)
                    .clickable(role = Role.Button, onClickLabel = "Speed ${ShortsSpeed.label(s)}") { control.pick(s) }.semantics { selected = lit },
                contentAlignment = Alignment.Center,
            ) { Text(ShortsSpeed.label(s), color = if (lit) ShortsColors.Ink else Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false) }
        }
    }
}

@Composable
private fun Face(name: String?, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        content()
        if (name != null) Text(name, color = Quiet, fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun BarButton(modifier: Modifier, name: String?, label: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(modifier.clip(RoundedCornerShape(24.dp)).clickable(role = Role.Button, onClickLabel = label, onClick = onClick).semantics { contentDescription = label }) { Face(name, content) }
}

/** Tap: 10 seconds. Hold: races until you let go. */
@Composable
private fun RaceButton(modifier: Modifier, control: ShortsSpeedControl, way: Int, icon: ImageVector, name: String, low: Boolean) {
    val label = "$name seconds"
    Box(
        modifier
            .pointerInput(way) {
                detectTapGestures(
                    onPress = { tryAwaitRelease(); control.stopRace() },
                    onLongPress = { control.race(way) },
                    onTap = { control.skip(way * ShortsSpeed.SKIP) },
                )
            }
            .semantics { role = Role.Button; contentDescription = label; onClick(label) { control.skip(way * ShortsSpeed.SKIP); true } },
    ) { Face(if (low) null else name) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(26.dp)) } }
}
