package com.nuvio.app.features.shorts

import android.webkit.WebView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.delay

/** Talks with [ShortsSpeed.script] in the page; every part of a page that has a video gets its own line. */
internal class ShortsSpeedControl {
    /** This phone's WebView can do it (older ones can't: then nothing is shown). */
    var works by mutableStateOf(false)
        private set
    var speed by mutableStateOf(picked)
        private set
    var shown by mutableStateOf(false)
        private set
    var choosing by mutableStateOf(false)
        private set
    var holding by mutableStateOf(false)
        private set
    var maySpeed by mutableStateOf(true)
        private set
    var maySkip by mutableStateOf(true)
        private set
    /** Goes up with every touch of the bar, so it waits a little longer before it leaves. */
    var touched by mutableIntStateOf(0)
        private set

    private val lines = ArrayDeque<JavaScriptReplyProxy>()
    private var current: JavaScriptReplyProxy? = null

    fun listen(web: WebView) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER) || !WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return
        val door = "mugi" + java.util.UUID.randomUUID().toString().filter { it.isLetterOrDigit() }
        works = runCatching {
            WebViewCompat.addWebMessageListener(web, door, setOf("*")) { _, message, _, _, line -> heard(runCatching { message.data }.getOrNull(), line) }
            WebViewCompat.addDocumentStartJavaScript(web, ShortsSpeed.script(door), setOf("*"))
        }.isSuccess
    }

    private fun heard(text: String?, line: JavaScriptReplyProxy) {
        when (val said = ShortsSpeed.read(text) ?: return) {
            ShortsSpeed.Said.Hello -> {
                if (line !in lines) { lines.addLast(line); if (lines.size > 8) lines.removeFirst() }
                if (speed != 1f) tell(line, "rate:$speed")
            }
            is ShortsSpeed.Said.Tapped -> {
                current = line
                maySpeed = said.speed; maySkip = said.skip
                if (shown) hide() else if (ShortsStore.state.value.speedBar && (said.speed || said.skip)) { shown = true; touched++ }
            }
            is ShortsSpeed.Said.Allows -> if (line === current || current == null || line == current) {
                maySpeed = said.speed; maySkip = said.skip
                if (!said.speed) { choosing = false; pick(1f) }
                if (!said.speed && !said.skip) hide()
            }
            is ShortsSpeed.Said.Holding -> { holding = said.on; if (said.on) hide() }
        }
    }

    private fun tell(line: JavaScriptReplyProxy, text: String) { runCatching { line.postMessage(text) } }

    fun skip(seconds: Int) { touched++; current?.let { tell(it, "skip:$seconds") } }
    fun choose() { touched++; choosing = !choosing }
    fun pick(to: Float) {
        touched++
        speed = to
        picked = to
        lines.toList().forEach { tell(it, "rate:$to") }
        choosing = false
    }
    fun hide() { shown = false; choosing = false }

    /** From the page's menu. Hidden for good also means normal speed again, since there's no button left to change it. */
    fun keepHidden(hidden: Boolean) {
        hide()
        if (hidden) pick(1f)
        ShortsStore.speedBar(!hidden)
    }

    fun newPage() { hide(); holding = false; lines.clear(); current = null }

    private companion object {
        /** Stays the same for the next episode or site, until the app is closed. */
        var picked = 1f
    }
}

private val barShape = RoundedCornerShape(50)

private fun Modifier.roseGlass(): Modifier = clip(barShape)
    .background(Brush.verticalGradient(0f to Color(0xD95C2C48), 0.55f to Color(0xE0220C1A), 1f to Color(0xDB4A1C36)))
    .background(Brush.verticalGradient(0f to Color(0x47FFFFFF), 0.38f to Color.Transparent))
    .border(1.dp, Color(0x6BFFBED0), barShape)

/** The bar over the video (tap to show, tap again or swipe it down to hide) and the "2x" note while you hold. */
@Composable
internal fun ShortsSpeedLayer(control: ShortsSpeedControl, wide: Boolean, quiet: Boolean) {
    val on = ShortsStore.state.collectAsState().value.speedBar
    LaunchedEffect(control.shown, control.touched, control.choosing) {
        if (control.shown) { delay(if (control.choosing) 7_000 else 3_800); control.hide() }
    }
    Box(Modifier.fillMaxSize().then(if (wide) Modifier.windowInsetsPadding(WindowInsets.safeDrawing) else Modifier)) {
        AnimatedVisibility(control.holding, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.TopCenter).padding(top = 14.dp)) {
            Row(
                Modifier.roseGlass().padding(horizontal = 18.dp, vertical = 7.dp).semantics(mergeDescendants = true) { contentDescription = "Playing at double speed" },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(ShortsSpeed.label(ShortsSpeed.HOLD), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Icon(Icons.Rounded.FastForward, null, tint = Color.White, modifier = Modifier.size(21.dp))
            }
        }
        Bar(control, on && control.shown && !quiet, if (wide) 64.dp else 68.dp)
    }
}

@Composable
private fun BoxScope.Bar(control: ShortsSpeedControl, visible: Boolean, above: androidx.compose.ui.unit.Dp) {
    AnimatedVisibility(
        visible, enter = fadeIn() + slideInVertically { it / 3 }, exit = fadeOut() + slideOutVertically { it / 2 },
        modifier = Modifier.align(Alignment.BottomCenter).padding(start = 8.dp, end = 8.dp, bottom = above),
    ) {
        Column(
            Modifier.pointerInput(Unit) {
                var far = 0f
                detectVerticalDragGestures(onDragStart = { far = 0f }) { change, by ->
                    change.consume()
                    far += by
                    if (far > 22.dp.toPx()) control.hide()
                }
            },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (control.choosing && control.maySpeed) {
                Row(Modifier.roseGlass().padding(horizontal = 5.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    ShortsSpeed.speeds.forEach { s -> Speed(ShortsSpeed.label(s), s == control.speed, "Speed ${ShortsSpeed.label(s)}") { control.pick(s) } }
                }
                Spacer(Modifier.height(8.dp))
            }
            Box(Modifier.roseGlass(), contentAlignment = Alignment.TopCenter) {
                // the little line says: swipe me down
                Box(Modifier.padding(top = 4.dp).width(26.dp).height(3.dp).clip(CircleShape).background(Color(0x80FFFFFF)))
                Row(Modifier.padding(start = 6.dp, end = 6.dp, top = 8.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (control.maySkip) Skip(Icons.Rounded.Replay10, "Back 10 seconds") { control.skip(-ShortsSpeed.SKIP) }
                    if (control.maySpeed) Speed(ShortsSpeed.label(control.speed), control.speed != 1f, "Speed ${ShortsSpeed.label(control.speed)}. Change") { control.choose() }
                    if (control.maySkip) Skip(Icons.Rounded.Forward10, "Forward 10 seconds") { control.skip(ShortsSpeed.SKIP) }
                }
            }
        }
    }
}

@Composable
private fun Skip(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = label, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(29.dp)) }
}

@Composable
private fun Speed(text: String, lit: Boolean, label: String, onClick: () -> Unit) {
    Box(
        Modifier.height(48.dp).widthIn(min = 52.dp).clip(barShape).clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .semantics { contentDescription = label; selected = lit },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.height(34.dp).widthIn(min = 48.dp).clip(barShape).background(if (lit) ShortsColors.Rose else Color.Transparent).padding(horizontal = 7.dp),
            contentAlignment = Alignment.Center,
        ) { Text(text, color = if (lit) ShortsColors.Ink else Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
    }
}
