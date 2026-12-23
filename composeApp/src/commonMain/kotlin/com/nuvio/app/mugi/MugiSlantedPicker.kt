package com.nuvio.app.mugi

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.mugi_logo_modern
import org.jetbrains.compose.resources.painterResource
import kotlin.math.atan2

/** Where the slanted strips are. Everything in pixels; a strip leans to the right at the top by [slant]. */
object MugiSlant {
    fun light(c: Color): Color = lerp(c, Color.White, 0.22f)
    fun dark(c: Color): Color = lerp(c, Color(0xFF0C0716), 0.58f)

    /** A folded strip. It gets thinner with more people, so the open one always keeps room for its name. */
    fun closed(count: Int, width: Float, openAtLeast: Float, closedAtMost: Float): Float =
        if (count < 2) 0f else minOf((width - openAtLeast) / (count - 1), width * 0.17f, closedAtMost).coerceAtLeast(width * 0.08f)

    /** Widths for how open each strip is (0..1). The first one is a bit wider when folded: the slant hides its foot. */
    fun widths(open: List<Float>, width: Float, slant: Float, closed: Float): List<Float> {
        val extra = if (open.size > 1) slant * 0.35f else 0f
        return open.mapIndexed { i, o ->
            val mine = if (i == 0) closed + extra else closed
            val others = (open.size - 1) * closed + if (i == 0) 0f else extra
            mine + (width - others - mine) * o
        }
    }

    /** The left edge of every strip at the bottom of the screen, and the right edge of the last one. */
    fun edges(widths: List<Float>, slant: Float): List<Float> = widths.runningFold(-slant / 2) { x, w -> x + w }

    /** The strip under a finger at [x], where [down] is 0 at the top of the screen and 1 at the bottom. */
    fun at(x: Float, down: Float, edges: List<Float>, slant: Float): Int {
        val foot = x - slant * (1 - down)
        for (i in 0 until edges.size - 2) if (foot < edges[i + 1]) return i
        return (edges.size - 2).coerceAtLeast(0)
    }

    fun ease(t: Float): Float { val x = 1 - t.coerceIn(0f, 1f); return 1 - x * x * x * x }
}

/**
 * "Who's watching?" as slanted strips (owner-approved animation, Dec 22): tap a strip and it slides open, tap it again
 * to go in, and its colour fills the screen. [leaving] is the profile to go in with (after its PIN); [onLeft] runs when
 * its colour covers everything.
 */
@Composable
internal fun MugiSlantedPicker(
    profiles: List<MugiLocalProfiles.Profile>,
    activeId: String?,
    leaving: MugiLocalProfiles.Profile?,
    onLeft: (MugiLocalProfiles.Profile) -> Unit,
    onPick: (MugiLocalProfiles.Profile) -> Unit,
    onAdd: (() -> Unit)?,
    onManage: (() -> Unit)?,
) {
    if (profiles.isEmpty()) return
    val still = remember { MugiStyle.reduceMotion() }
    var chosen by remember { mutableIntStateOf(profiles.indexOfFirst { it.id == activeId }.coerceAtLeast(0)) }
    val open = chosen.coerceIn(0, profiles.lastIndex)
    val count = profiles.size
    val openness = profiles.mapIndexed { i, p ->
        key(p.id) { animateFloatAsState(if (i == open) 1f else 0f, if (still) snap() else spring(dampingRatio = 0.86f, stiffness = 240f), label = "strip") }
    }
    val arrive = remember { Animatable(if (still) 1f else 0f) }
    val grow = remember { Animatable(0f) }
    val left by rememberUpdatedState(onLeft)
    LaunchedEffect(Unit) { arrive.animateTo(1f, tween(1_150, easing = LinearEasing)) }
    LaunchedEffect(leaving) {
        if (leaving == null) { grow.snapTo(0f); return@LaunchedEffect }
        profiles.indexOfFirst { it.id == leaving.id }.takeIf { it >= 0 }?.let { chosen = it }
        if (still) grow.snapTo(1f) else grow.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
        left(leaving)
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF0A0614))) {
        val density = LocalDensity.current
        val screenH = maxHeight
        val photoW = max(maxHeight * 0.75f, maxWidth * 0.6f)
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val slant = minOf(h * 0.102f, w * 0.24f)
        val folded = with(density) { MugiSlant.closed(count, w, 170.dp.toPx(), 150.dp.toPx()) }
        val gap = with(density) { 5.dp.toPx() }
        val lean = (atan2(slant, h) * 57.29578f)
        val safe = WindowInsets.safeDrawing.asPaddingValues()
        val topRoom = safe.calculateTopPadding()
        val foot = safe.calculateBottomPadding()
        val lifts = with(density) { topRoom.toPx() to foot.toPx() }
        // the face: 43% of the height when open, but never wider than a big phone's
        val faceW = min(maxHeight * 0.43f, max(maxWidth * 0.92f, 200.dp))
        val faceOpen = with(density) { faceW.toPx() }
        // name and button of the open strip fit between its edges near the bottom
        val restWidths = MugiSlant.widths(List(count) { if (it == open) 1f else 0f }, w, slant, folded)
        val restEdges = MugiSlant.edges(restWidths, slant)

        fun edgesNow() = MugiSlant.edges(MugiSlant.widths(openness.map { it.value }, w, slant, folded), slant)
        /** Drawn edges: the outer strips run on past the screen, and the one you go in with pushes the others out. */
        fun drawn(e: List<Float>, i: Int): Pair<Float, Float> {
            val g = grow.value
            val l = if (i == 0) -slant * 1.6f else e[i]
            val r = if (i == count - 1) w + slant else e[i + 1]
            if (g == 0f) return l to r
            val away = -slant * 1.6f
            val past = w + slant
            return when {
                i < open -> (l + (away - l) * g) to (r + (away - r) * g)
                i > open -> (l + (past - l) * g) to (r + (past - r) * g)
                else -> (l + (away - l) * g) to (r + (past - r) * g)
            }
        }
        /** The middle of strip [i]'s visible part, [up] pixels above the bottom. */
        fun middle(e: List<Float>, i: Int, up: Float): Float {
            val x = slant * up / h
            val a = if (i == 0) 0f else (e[i] + x).coerceAtLeast(0f)
            val b = if (i == count - 1) w else (e[i + 1] + x).coerceAtMost(w)
            return (a + b) / 2
        }

        Box(
            Modifier.fillMaxSize().clearAndSetSemantics { }.pointerInput(count, open, leaving, w, h) {
                detectTapGestures { p ->
                    if (leaving != null) return@detectTapGestures
                    val i = MugiSlant.at(p.x, p.y / h, edgesNow(), slant)
                    if (i == open) onPick(profiles[i]) else chosen = i
                }
            },
        ) {
            profiles.forEachIndexed { i, p ->
                key(p.id) {
                    val base = hexColor(p.colorHex)
                    val dark = MugiSlant.dark(base)
                    val picture = MugiProfilePictures.of(p.id, profiles)
                    val photo = MugiProfilePictures.photoOf(picture)
                    val locked = MugiLocalProfiles.asksPinToOpen(p)
                    Box(
                        Modifier.fillMaxSize().graphicsLayer {
                            val t = MugiSlant.ease((arrive.value * 1.15f - 0.06f - i * 0.07f) / 0.62f)
                            translationY = (1 - t) * h * (if (i % 2 == 0) -1.08f else 1.08f)
                            val (l, r) = drawn(edgesNow(), i)
                            val end = if (i == count - 1 || r > w + slant * 0.9f) r else r - gap
                            shape = GenericShape { size, _ ->
                                moveTo(l + slant, 0f); lineTo(end + slant, 0f); lineTo(end, size.height); lineTo(l, size.height); close()
                            }
                            clip = true
                        }.drawBehind {
                            drawRect(Brush.verticalGradient(0.1f to MugiSlant.light(base), 0.85f to dark))
                            // soft light streaks, like a manga panel
                            val step = 120.dp.toPx()
                            var x = -size.height * 0.2f
                            while (x < size.width) {
                                val path = Path().apply {
                                    moveTo(x, size.height); lineTo(x + size.height * 0.2f, 0f); lineTo(x + size.height * 0.2f + step * 0.38f, 0f); lineTo(x + step * 0.38f, size.height); close()
                                }
                                drawPath(path, Color.White.copy(alpha = 0.1f))
                                x += step
                            }
                        },
                    ) {
                        if (photo != null) {
                            // your own photo fills the strip from top to bottom
                            AsyncImage(
                                model = "file://$photo", contentDescription = null, contentScale = ContentScale.Crop,
                                modifier = Modifier.height(screenH).width(photoW).graphicsLayer {
                                    val at = middle(edgesNow(), i, h * 0.5f)
                                    val g = if (i == open) grow.value else 0f
                                    translationX = at + (w / 2 - at) * g - size.width / 2
                                },
                            )
                        } else {
                            Image(
                                painterResource((MugiProfilePictures.faceOf(picture) ?: MugiFace.WOLF).art), null, contentScale = ContentScale.Fit,
                                modifier = Modifier.width(faceW).aspectRatio(5f / 6f).graphicsLayer {
                                    val o = openness[i].value.coerceIn(0f, 1.1f)
                                    val g = if (i == open) grow.value else 0f
                                    val s = (0.75f + 0.25f * o) * (1f + 0.18f * g)
                                    transformOrigin = TransformOrigin(0.5f, 0f)
                                    scaleX = s; scaleY = s
                                    val at = middle(edgesNow(), i, h * 0.5f)
                                    translationX = at + (w / 2 - at) * g - faceOpen / 2
                                    translationY = h * (0.375f - 0.065f * o - 0.06f * g)
                                },
                            )
                        }
                        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.52f to Color.Transparent, 0.76f to dark.copy(alpha = if (photo != null) 0.94f else 1f))))
                        // folded: the name stands up along the strip
                        Row(
                            Modifier.width(260.dp).height(34.dp).graphicsLayer {
                                val o = openness[i].value
                                alpha = (1 - o * 2.2f).coerceIn(0f, 1f) * (1 - grow.value)
                                rotationZ = -90f + lean
                                val up = lifts.second + 100.dp.toPx() + size.width / 2
                                // centred where the name itself is, near its lower end
                                translationX = middle(edgesNow(), i, lifts.second + 150.dp.toPx()) + slant * (up - lifts.second - 150.dp.toPx()) / h - size.width / 2
                                translationY = h - up - size.height / 2
                            },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(p.name, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                            if (locked) Icon(Icons.Rounded.Lock, null, tint = Color.White, modifier = Modifier.padding(start = 8.dp).size(18.dp).rotate(90f))
                            if (p.isKids) KidsTag(Modifier.padding(start = 8.dp))
                        }
                        // open: big name and the button
                        val lower = with(density) { (foot + 110.dp).toPx() }
                        val a = if (i == 0) 0f else restEdges[i] + slant * lower / h
                        val b = if (i == count - 1) w else restEdges[i + 1] + slant * lower / h
                        if (i == open) Column(
                            Modifier.width(with(density) { (b.coerceAtMost(w) - a.coerceAtLeast(0f)).toDp() }).padding(horizontal = 6.dp)
                                .align(Alignment.BottomStart).padding(bottom = foot + 56.dp)
                                .graphicsLayer {
                                    val o = openness[i].value
                                    alpha = ((o - 0.45f) / 0.55f).coerceIn(0f, 1f)
                                    val at = middle(edgesNow(), i, lower)
                                    translationX = at + (w / 2 - at) * grow.value - size.width / 2
                                    translationY = (1 - o.coerceAtMost(1f)) * 26.dp.toPx() - grow.value * 24.dp.toPx()
                                },
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            if (p.isKids) KidsTag(Modifier.padding(bottom = 6.dp))
                            Text(p.name, color = Color.White, fontSize = if (p.name.length > 9) 26.sp else 34.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(12.dp))
                            Row(
                                Modifier.graphicsLayer { alpha = 1 - (grow.value * 2.5f).coerceAtMost(1f) }.heightIn(min = 48.dp).clip(CircleShape).background(Color.White).padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (locked) { Icon(Icons.Rounded.Lock, null, tint = dark, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(7.dp)) }
                                Text(if (locked) "Enter PIN" else "Continue", color = dark, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }

        // for screen readers: one plain button per person
        profiles.forEachIndexed { i, p ->
            val x = middle(restEdges, i, h * 0.5f) - restWidths[i] / 2
            Box(
                Modifier.offset(with(density) { x.toDp() }, maxHeight * 0.25f).size(with(density) { restWidths[i].toDp() }, maxHeight * 0.55f).semantics {
                    role = Role.Button
                    contentDescription = p.name + (if (p.isKids) ", Kids" else "") + if (MugiLocalProfiles.asksPinToOpen(p)) ", needs a PIN" else ""
                    onClick(label = "Open ${p.name}") { if (leaving == null) { chosen = i; onPick(p) }; true }
                },
            )
        }

        // the title and the two round buttons, above the strips
        Box(
            Modifier.fillMaxSize().graphicsLayer { alpha = MugiSlant.ease((arrive.value - 0.45f) / 0.5f) * (1 - (grow.value * 1.6f).coerceAtMost(1f)) },
        ) {
            Box(Modifier.fillMaxWidth().height(topRoom + 150.dp).background(Brush.verticalGradient(0.1f to Color(0xD10A0614), 1f to Color.Transparent)))
            Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 16.dp, top = topRoom + 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Image(painterResource(Res.drawable.mugi_logo_modern), "MugiVerse", contentScale = ContentScale.Fit, modifier = Modifier.height(26.dp).aspectRatio(995f / 246f))
                    Spacer(Modifier.height(4.dp))
                    Text("Who's watching?", color = Color.White, fontSize = 25.sp, lineHeight = 31.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
                }
                if (onManage != null) RoundGlass(Icons.Rounded.Edit, "Manage profiles", leaving == null, onManage)
            }
            if (onAdd != null) Box(Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = foot + 24.dp)) { RoundGlass(Icons.Rounded.Add, "Add a profile", leaving == null, onAdd) }
        }
    }
}

@Composable
private fun RoundGlass(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(CircleShape).background(Color(0x9E140C22)).border(1.dp, Color(0x40FFFFFF), CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = label, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(23.dp)) }
}

@Composable
private fun KidsTag(modifier: Modifier = Modifier) {
    Text("Kids", color = Color(0xFF14260C), fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xFFA4DC7E)).padding(horizontal = 9.dp, vertical = 2.dp))
}
