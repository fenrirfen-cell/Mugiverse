package com.nuvio.app.features.shorts

import android.webkit.WebView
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
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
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
    /** The strip shows now (it leaves by itself while the video plays; tap the video for it). */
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
    /** Goes up with every touch of the strip, so it waits a little longer before it leaves. */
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
                if (shown && playing) hide() else show()
            }
            is ShortsSpeed.Said.Allows -> if (line == current) {
                maySpeed = said.speed; maySkip = said.skip
                if (!said.speed) { choosing = false; pick(1f) }
            }
            is ShortsSpeed.Said.Full -> if (line == current || !said.on) big = said.on && ShortsStore.state.value.big
            is ShortsSpeed.Said.Holding -> { holding = said.on; if (said.on) hide() }
            is ShortsSpeed.Said.Moved -> if (racing && line == current) moved = said.seconds
        }
    }

    private fun follow(line: JavaScriptReplyProxy) {
        stopRace()
        current = line
        here = true
        maySpeed = true; maySkip = true
        tell(line, wantsBig())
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
    fun newPage() { stopRace(); hide(); holding = false; here = false; playing = false; big = false; lines.clear(); current = null; changed?.invoke() }

    private companion object {
        /** Stays the same for the next episode or site, until the app is closed. */
        var picked = 1f
    }
}

private val Pill = RoundedCornerShape(50)
private val OnGlass = TextStyle(shadow = Shadow(Color(0xCC32001E), Offset(0f, 2f), 8f))
private val Cell = 48.dp
private val TouchWide = 54.dp
private val GlassWide = 36.dp

/** The Library cover's bubble glass, in the pink of Shorts. */
private fun Modifier.roseGlass(): Modifier = clip(Pill)
    .drawBehind {
        drawRect(Brush.verticalGradient(0f to Color(0x7AFFD6E6), 0.42f to Color(0x94963468), 0.72f to Color(0xA84A0E30), 1f to Color(0x8CFF8CBA)))
        val w = size.width
        val h = size.height
        if (h > w) drawRoundRect(
            Brush.horizontalGradient(listOf(Color(0x6BFFFFFF), Color(0x05FFFFFF)), startX = w * 0.08f, endX = w * 0.38f),
            topLeft = Offset(w * 0.08f, w * 0.3f), size = Size(w * 0.3f, h - w * 0.6f), cornerRadius = CornerRadius(w * 0.15f),
        ) else drawRoundRect(
            Brush.verticalGradient(listOf(Color(0x80FFFFFF), Color(0x05FFFFFF)), startY = h * 0.05f, endY = h * 0.43f),
            topLeft = Offset(h * 0.24f, h * 0.05f), size = Size(w - h * 0.48f, h * 0.38f), cornerRadius = CornerRadius(h * 0.19f),
        )
    }
    .border(1.dp, Brush.verticalGradient(0f to Color(0xF2FFFFFF), 0.45f to Color(0x80FFB0CE), 0.7f to Color(0x8CFF96BE), 1f to Color(0xF2FFE2EE)), Pill)

/**
 * The play strip (owner's pick "B+", Dec 23): a thin glass strip at the side with speed, forward, play/pause and back.
 * Drag it anywhere, it snaps to the nearest side; push it into its edge and only a thin line of light stays, tap that to
 * bring it back. The buttons reach a little past the glass so they're easy to hit.
 */
@Composable
internal fun ShortsSpeedLayer(control: ShortsSpeedControl, wide: Boolean) {
    val data by ShortsStore.state.collectAsState()
    LaunchedEffect(control.shown, control.touched, control.choosing, control.playing, control.moved != null) {
        if (control.shown && control.playing && control.moved == null) { delay(if (control.choosing) 7_000 else 4_000); control.hide() }
    }
    BoxWithConstraints(Modifier.fillMaxSize().then(if (wide) Modifier.windowInsetsPadding(WindowInsets.safeDrawing) else Modifier)) {
        val density = LocalDensity.current
        val roomWide = constraints.maxWidth.toFloat()
        val roomTall = constraints.maxHeight.toFloat()
        // the site's own full screen has its own way out
        val cells = 1 + (if (control.maySpeed) 1 else 0) + (if (control.maySkip) 2 else 0) + (if (wide) 0 else 1)
        val stripWide = with(density) { TouchWide.toPx() }
        val stripTall = with(density) { (Cell * cells).toPx() }
        val left = data.stripLeft
        val restX = if (left) 0f else roomWide - stripWide
        val restY = (roomTall - stripTall).coerceAtLeast(0f) * data.stripDown.coerceIn(0f, 1f)

        AnimatedVisibility(control.holding, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.TopCenter).padding(top = 14.dp)) {
            Row(
                Modifier.roseGlass().padding(horizontal = 18.dp, vertical = 7.dp).semantics(mergeDescendants = true) { contentDescription = "Playing at double speed" },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(ShortsSpeed.label(ShortsSpeed.HOLD), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, style = OnGlass)
                Icon(Icons.Rounded.FastForward, null, tint = Color.White, modifier = Modifier.size(21.dp))
            }
        }

        // tucked away: a thin line of light
        AnimatedVisibility(
            control.here && data.stripTucked, enter = fadeIn(), exit = fadeOut(),
            modifier = Modifier.align(if (left) Alignment.TopStart else Alignment.TopEnd)
                .offset { IntOffset(0, (restY + stripTall / 2 - 48.dp.toPx()).coerceIn(0f, (roomTall - 96.dp.toPx()).coerceAtLeast(0f)).roundToInt()) },
        ) {
            val glow by animateFloatAsState(if (control.shown || !control.playing) 1f else 0.5f, tween(500), label = "line")
            Box(
                Modifier.width(28.dp).height(96.dp).systemGestureExclusion()
                    .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClickLabel = "Show the play buttons") { ShortsStore.tuckStrip(false); control.show() }
                    .semantics { contentDescription = "Play buttons" }
                    .graphicsLayer { alpha = glow },
                contentAlignment = if (left) Alignment.CenterStart else Alignment.CenterEnd,
            ) {
                Box(
                    Modifier.padding(horizontal = 3.dp).width(12.dp).height(74.dp)
                        .background(Brush.horizontalGradient(listOf(Color.Transparent, Color(0x66FF78A5), Color.Transparent)), Pill),
                    contentAlignment = Alignment.Center,
                ) { Box(Modifier.width(4.dp).height(62.dp).background(Brush.verticalGradient(listOf(Color.White, Color(0xFFFF9DB4), Color(0xFFFF6F9B))), Pill)) }
            }
        }

        var drag by remember { mutableStateOf<Offset?>(null) }
        val at = drag
        val x by animateFloatAsState(at?.x ?: restX, if (at != null) snap() else spring(dampingRatio = 0.8f, stiffness = 500f), label = "x")
        val y by animateFloatAsState(at?.y ?: restY, if (at != null) snap() else spring(dampingRatio = 0.8f, stiffness = 500f), label = "y")
        val rest by rememberUpdatedState(Offset(restX, restY))
        val now by rememberUpdatedState(data)
        // the buttons keep to the side the strip is nearest to while you drag it
        val onLeft = if (at != null) at.x + stripWide / 2 < roomWide / 2 else left

        AnimatedVisibility(
            control.here && !data.stripTucked && (control.shown || at != null), enter = fadeIn(tween(160)), exit = fadeOut(tween(220)),
            modifier = Modifier.offset { IntOffset(x.roundToInt(), y.roundToInt()) },
        ) {
            Box(
                Modifier.width(TouchWide).height(Cell * cells).systemGestureExclusion()
                    .pointerInput(roomWide, roomTall, stripTall) {
                        detectDragGestures(
                            onDragStart = { drag = rest; control.show() },
                            onDragCancel = { drag = null },
                            onDragEnd = {
                                drag?.let { d ->
                                    val spot = ShortsStrip.drop(now.stripLeft, d.x, d.y, stripWide, stripTall, roomWide, roomTall, 18.dp.toPx())
                                    if (spot.tucked) control.hide() else control.show()
                                    ShortsStore.placeStrip(spot)
                                }
                                drag = null
                            },
                        ) { change, by ->
                            change.consume()
                            drag = drag?.let { d -> Offset((d.x + by.x).coerceIn(-stripWide, roomWide), (d.y + by.y).coerceIn(0f, (roomTall - stripTall).coerceAtLeast(0f))) }
                        }
                    },
            ) {
                val side = if (onLeft) Alignment.CenterStart else Alignment.CenterEnd
                Box(Modifier.align(side).padding(horizontal = 4.dp).width(GlassWide).fillMaxHeight().roseGlass())
                Column {
                    if (control.maySpeed) StripButton(onLeft, "Speed ${ShortsSpeed.label(control.speed)}. Change", control::choose) {
                        Text(ShortsSpeed.label(control.speed), color = if (control.speed != 1f) ShortsColors.Rose else Color.White, fontSize = if (control.speed == 1.25f) 11.sp else 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, style = OnGlass)
                    }
                    if (control.maySkip) RaceButton(control, onLeft, 1, Icons.Rounded.FastForward, "Forward 10 seconds")
                    StripButton(onLeft, if (control.playing) "Pause" else "Play", control::toggle) {
                        Box(
                            Modifier.size(30.dp).background(Brush.radialGradient(0f to Color(0xFFFFE3EB), 0.55f to ShortsColors.Rose, 1f to Color(0xFFE2618C)), CircleShape).border(1.dp, Color(0x8CFFFFFF), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) { Icon(if (control.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, tint = ShortsColors.Ink, modifier = Modifier.size(20.dp)) }
                    }
                    if (control.maySkip) RaceButton(control, onLeft, -1, Icons.Rounded.FastRewind, "Back 10 seconds")
                    if (!wide) StripButton(onLeft, if (control.big) "Smaller, show the page" else "Full screen", control::toggleBig) {
                        Box(Modifier.size(30.dp).then(if (control.big) Modifier.background(ShortsColors.Rose, CircleShape) else Modifier), contentAlignment = Alignment.Center) {
                            Icon(if (control.big) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen, null, tint = if (control.big) ShortsColors.Ink else Color.White, modifier = Modifier.size(24.dp))
                        }
                    }
                }
            }
        }

        // next to the strip, on the inner side: the speeds, or how far you've raced
        val gap = with(density) { 6.dp.toPx() }
        if (control.here && !data.stripTucked && control.shown && at == null) {
            if (control.choosing && control.maySpeed) {
                val tall = with(density) { (44.dp * ShortsSpeed.speeds.size).toPx() }
                val broad = with(density) { 52.dp.toPx() }
                Column(
                    Modifier.offset { IntOffset((if (left) x + stripWide + gap else x - broad - gap).roundToInt(), y.coerceAtMost(roomTall - tall).coerceAtLeast(0f).roundToInt()) }
                        .width(52.dp).roseGlass(),
                ) {
                    ShortsSpeed.speeds.forEach { s ->
                        val lit = s == control.speed
                        Box(
                            Modifier.fillMaxWidth().height(44.dp).clickable(role = Role.Button, onClickLabel = "Speed ${ShortsSpeed.label(s)}") { control.pick(s) }.semantics { selected = lit },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(Modifier.width(44.dp).height(30.dp).clip(Pill).background(if (lit) ShortsColors.Rose else Color.Transparent), contentAlignment = Alignment.Center) {
                                Text(ShortsSpeed.label(s), color = if (lit) ShortsColors.Ink else Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, style = if (lit) TextStyle.Default else OnGlass)
                            }
                        }
                    }
                }
            }
            control.moved?.let { m ->
                val broad = with(density) { 64.dp.toPx() }
                val cell = with(density) { Cell.toPx() }
                val row = if (m < 0) (if (control.maySpeed) 3 else 2) else if (control.maySpeed) 1 else 0
                Box(
                    Modifier.offset { IntOffset((if (left) x + stripWide + gap else x - broad - gap).roundToInt(), (y + cell * row + (cell - 32.dp.toPx()) / 2).roundToInt()) }
                        .width(64.dp).height(32.dp).roseGlass(),
                    contentAlignment = Alignment.Center,
                ) { Text((if (m > 0) "+" else if (m < 0) "−" else "") + "${kotlin.math.abs(m)}s", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, style = OnGlass) }
            }
        }
    }
}

/** The part of a button over the glass; the button itself reaches further. */
@Composable
private fun OverGlass(onLeft: Boolean, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().padding(horizontal = 4.dp), contentAlignment = if (onLeft) Alignment.CenterStart else Alignment.CenterEnd) {
        Box(Modifier.width(GlassWide), contentAlignment = Alignment.Center) { content() }
    }
}

@Composable
private fun StripButton(onLeft: Boolean, label: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier.width(TouchWide).height(Cell).clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClickLabel = label, onClick = onClick)
            .semantics { contentDescription = label },
    ) { OverGlass(onLeft, content) }
}

/** Tap: 10 seconds. Hold: races until you let go. */
@Composable
private fun RaceButton(control: ShortsSpeedControl, onLeft: Boolean, way: Int, icon: ImageVector, label: String) {
    Box(
        Modifier.width(TouchWide).height(Cell)
            .pointerInput(way) {
                detectTapGestures(
                    onPress = { tryAwaitRelease(); control.stopRace() },
                    onLongPress = { control.race(way) },
                    onTap = { control.skip(way * ShortsSpeed.SKIP) },
                )
            }
            .semantics { role = Role.Button; contentDescription = label; onClick(label) { control.skip(way * ShortsSpeed.SKIP); true } },
    ) { OverGlass(onLeft) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(24.dp)) } }
}
