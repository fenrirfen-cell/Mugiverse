package com.nuvio.app.mugi

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil3.compose.AsyncImage
import com.nuvio.app.features.shorts.ShortsBridge
import com.nuvio.app.features.shorts.ShortsStore
import com.nuvio.app.features.tube.TubeBridge
import com.nuvio.app.features.tube.TubeRules
import com.nuvio.app.features.tube.TubeStore
import com.nuvio.app.features.watchprogress.ContinueWatchingItem
import com.nuvio.app.readmode.ReadModeBridge
import com.nuvio.app.voyage.PrivacySurface
import com.nuvio.app.voyage.ReadingPrivacy
import com.nuvio.app.voyage.VoyageBridge
import com.nuvio.app.voyage.VoyageData
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.worlds_read
import nuvio.composeapp.generated.resources.worlds_shorts
import nuvio.composeapp.generated.resources.worlds_tube
import nuvio.composeapp.generated.resources.worlds_watch
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

/** What one world's card shows. [carryOn] goes straight back to the thing on the card. */
internal class WorldCard(
    val world: MugiWorld,
    val accent: Color,
    val colors: List<Color>,
    val title: String,
    val line: String?,
    val progress: Float?,
    val image: String?,
    /** The world's own picture: there when there's nothing to carry on, the Library is locked, or [image] doesn't load. */
    val art: DrawableResource,
    val action: String,
    val carryOn: (() -> Unit)?,
)

// the owner's card design (Dec 22): sky blue, gold and pink, each fading into its own dark
private val Sky = Color(0xFF74DAFB)
private val Gold = Color(0xFFFFD78C)
private val Pink = Color(0xFFFE94D0)
private val Orange = Color(0xFFFF9A6B)
private val Ink = Color(0xFF12081F)

@Composable
private fun worldCards(worlds: List<MugiWorld>, onContinue: ((ContinueWatchingItem) -> Unit)?): List<WorldCard> {
    val watching by VoyageData.watchContinue.collectAsState()
    val reading by VoyageData.readSnapshot.collectAsState()
    val privacy by ReadingPrivacy.state.collectAsState()
    val shorts by ShortsStore.state.collectAsState()
    val tube by TubeStore.state.collectAsState()
    return worlds.map { w ->
        when (w) {
            MugiWorld.WATCH -> {
                val item = watching.firstOrNull { !it.isReleaseAlert }
                val ep = item?.let { if (it.seasonNumber != null && it.episodeNumber != null) "Season ${it.seasonNumber}, episode ${it.episodeNumber}" else null }
                WorldCard(
                    w, Sky, listOf(Color(0xFF1565D8), Color(0xFF0A2F78), Color(0xFF001134)),
                    title = item?.title ?: "Movies, shows, anime", line = ep,
                    progress = item?.let { it.resumeProgressFraction ?: it.progressFraction }?.takeIf { it.isFinite() && it > 0f && item?.isNextUp != true },
                    image = item?.let { it.poster ?: it.imageUrl ?: it.background }, art = Res.drawable.worlds_watch, action = if (item == null) "Open" else "Carry on",
                    carryOn = item?.let { i -> onContinue?.let { go -> { go(i) } } },
                )
            }
            MugiWorld.READ -> {
                // private books and a locked Library never reach this list; "keep reading private" hides the rest
                val mayShow = privacy.canShowReading(PrivacySurface.WATCH)
                val book = reading?.continueReading?.firstOrNull()?.takeIf { mayShow && !VoyageBridge.isPrivateBook(it.mangaId) }
                // nothing to carry on: the cover of the book you read last
                val cover = book?.coverUrl ?: reading?.books?.takeIf { mayShow && book == null }
                    ?.filter { it.lastRead > 0 && it.coverUrl != null && !VoyageBridge.isPrivateBook(it.mangaId) }?.maxByOrNull { it.lastRead }?.coverUrl
                val chapter = book?.chapterNumber?.takeIf { it >= 0 }?.let { n -> "Chapter " + if (n % 1.0 == 0.0) n.toLong().toString() else n.toString() }
                WorldCard(
                    w, Gold, listOf(Color(0xFF8A6238), Color(0xFF3A2A2E), Color(0xFF150E19)),
                    title = book?.title ?: "Manga and novels", line = chapter,
                    progress = book?.takeIf { it.totalChapters > 0 }?.let { it.readCount.toFloat() / it.totalChapters },
                    image = cover, art = Res.drawable.worlds_read, action = if (book == null) "Open" else "Keep reading",
                    carryOn = book?.let { b -> VoyageBridge.resumeRead?.let { go -> { go(b.mangaId, b.chapterId) } } },
                )
            }
            MugiWorld.SHORTS -> {
                val d = shorts.last
                WorldCard(
                    w, Pink, listOf(Color(0xFF8E3FA8), Color(0xFF45186B), Color(0xFF180829)),
                    title = d?.title ?: "Short dramas", line = d?.let { it.episode ?: it.site }, progress = null,
                    image = if (d != null) d.image else shorts.saved.firstOrNull { it.image != null }?.image, art = Res.drawable.worlds_shorts, action = if (d == null) "Open" else "Carry on",
                    carryOn = d?.let { x -> { ShortsBridge.open?.invoke(x.url, x.site); Unit } },
                )
            }
            MugiWorld.TUBE -> {
                val t = tube.carryOn
                WorldCard(
                    w, Orange, listOf(Color(0xFFB7502F), Color(0xFF6B2618), Color(0xFF1C0B06)),
                    title = t?.video?.title ?: "Your YouTube channels", line = t?.let { TubeRules.left(it.position, it.length) }?.ifEmpty { null },
                    progress = t?.takeIf { it.length > 0 }?.let { it.position.toFloat() / it.length },
                    image = t?.video?.picture, art = Res.drawable.worlds_tube, action = if (t == null) "Open" else "Resume",
                    carryOn = t?.let { x -> { TubeBridge.open?.invoke(x.video); Unit } },
                )
            }
        }
    }
}

/** Draws the cards while they're open (above everything, the bottom bar included). [page] is the live page underneath. */
@Composable
internal fun MugiWorldsHost(page: GraphicsLayer, onContinue: ((ContinueWatchingItem) -> Unit)?, onShow: (MugiWorld) -> Unit) {
    val deck by MugiWorlds.deck.collectAsState()
    val open = deck ?: return
    // a fresh set of cards for every opening: a deck left behind the Library can never come back half-open
    key(open.id) { WorldsDeck(open.front, page, onContinue, onShow) }
}

@Composable
private fun WorldsDeck(
    start: MugiWorld,
    page: GraphicsLayer,
    onContinue: ((ContinueWatchingItem) -> Unit)?,
    onShow: (MugiWorld) -> Unit,
) {
    val worlds = remember { MugiWorlds.available(ReadModeBridge.isAvailable) }
    val cards = worldCards(worlds, onContinue)
    val current by MugiWorlds.current.collectAsState()
    val n = cards.size
    val scope = rememberCoroutineScope()
    val still = remember { MugiStyle.reduceMotion() }
    // the Library is its own screen: coming from it the cards simply rise into view, there's no page here to shrink
    val fromLibrary = start == MugiWorld.READ
    val position = remember { Animatable(worlds.indexOf(start).coerceAtLeast(0).toFloat()) }
    // 1 = the front card is the whole screen (exactly the page), 0 = it's a card
    val grow = remember { Animatable(if (still || fromLibrary) 0f else 1f) }
    val rise = remember { Animatable(if (still || !fromLibrary) 1f else 0f) }
    var busy by remember { mutableStateOf(false) }
    val pxPerDp = LocalDensity.current.density
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    LaunchedEffect(Unit) {
        ShortsStore.ensureLoaded()
        TubeStore.ensureLoaded()
        ReadingPrivacy.current()
        VoyageData.refreshRead()
        launch { if (rise.value < 1f) rise.animateTo(1f, tween(320, easing = Settle)) }
        if (grow.value > 0f) {
            withFrameNanos { } // the page is recorded before it starts to shrink
            grow.animateTo(0f, tween(440, easing = Settle))
        }
    }

    fun turnTo(target: Float) {
        scope.launch { if (still) position.snapTo(target) else position.animateTo(target, spring(dampingRatio = 0.86f, stiffness = 320f)) }
    }
    fun turn(by: Int) {
        val to = position.targetValue.roundToInt() + by
        turnTo((if (n < 3) to.coerceIn(0, n - 1) else to).toFloat())
    }
    fun enter(index: Int, carry: Boolean) {
        if (busy) return
        val card = cards.getOrNull(index) ?: return
        busy = true
        scope.launch {
            val go = card.carryOn.takeIf { carry }
            if (card.world == MugiWorld.READ) {
                // the card opens up and the Library fades in over it
                if (!still) {
                    launch { grow.animateTo(1f, tween(380, easing = Settle)) }
                    delay(190)
                }
                if (go != null) go() else ReadModeBridge.openRead?.invoke()
                // the cards stay up until the Library covers them (it can take a moment the first time), then they're
                // cleared behind it
                withTimeoutOrNull(4000) { lifecycle.currentStateFlow.first { !it.isAtLeast(Lifecycle.State.STARTED) } }
            } else {
                // the page behind changes first, so the card grows into the real page
                if (card.world != MugiWorlds.current.value) {
                    onShow(card.world)
                    if (!still) repeat(2) { withFrameNanos { } }
                }
                if (!still) grow.animateTo(1f, tween(420, easing = Settle))
            }
            MugiWorlds.closeDeck()
            if (card.world != MugiWorld.READ) go?.invoke()
        }
    }
    // Close and Back return to exactly where you were
    val close = {
        val at = worlds.indexOf(start).coerceAtLeast(0)
        if (!busy) {
            val away = abs(MugiWorlds.offset(at, position.value, n)) > 0.01f
            if (away && !still) scope.launch {
                position.animateTo(position.value + MugiWorlds.offset(at, position.value, n), tween(200, easing = FastOutSlowInEasing))
                enter(at, carry = false)
            } else enter(at, carry = false)
        }
    }
    com.nuvio.app.core.ui.PlatformBackHandler(enabled = true) { close() }

    BoxWithConstraints(
        Modifier.fillMaxSize()
            .mugiAmethystPage()
            .draggable(
                state = rememberDraggableState { delta -> if (!busy && grow.value < 0.3f) scope.launch { position.snapTo(dragged(position.value, delta / (pxPerDp * 230f), n)) } },
                orientation = Orientation.Horizontal,
                onDragStopped = { v ->
                    if (busy) return@draggable
                    val flick = if (abs(v) > 700f) -sign(v) * 0.5f else 0f
                    val to = (position.value + flick).roundToInt()
                    turnTo((if (n < 3) to.coerceIn(0, n - 1) else to).toFloat())
                },
            )
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction("Next world") { turn(1); true },
                    CustomAccessibilityAction("Previous world") { turn(-1); true },
                )
            },
    ) {
        val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val roomTop = top + 66.dp
        val roomBottom = bottom + 112.dp
        val cardH = minOf(maxHeight - roomTop - roomBottom, 600.dp).coerceAtLeast(180.dp)
        val cardW = minOf(maxWidth * 0.68f, 340.dp, cardH * 1.1f)
        val cardTop = roomTop + ((maxHeight - roomTop - roomBottom - cardH) / 2).coerceAtLeast(0.dp)
        val screenW = maxWidth
        val screenH = maxHeight
        val step = cardW * 0.78f

        Text(
            "Where to?", color = MugiModern.Text, fontSize = 26.sp, fontWeight = FontWeight.Bold, maxLines = 1,
            modifier = Modifier.padding(start = 20.dp, top = top + 18.dp).graphicsLayer { alpha = (1f - MugiWorlds.between(grow.value, 0f, 0.4f)) * rise.value }.semantics { heading() },
        )
        com.nuvio.app.mugi.timer.MugiTimerWorldsButton(
            Modifier.align(Alignment.TopEnd).padding(end = 18.dp, top = top + 12.dp)
                .graphicsLayer { alpha = (1f - MugiWorlds.between(grow.value, 0f, 0.4f)) * rise.value },
        )
        cards.forEachIndexed { i, card ->
            val depth by remember(i, n) { derivedStateOf { -(abs(MugiWorlds.offset(i, position.value, n)) * 10).roundToInt() } }
            val inFront by remember(i, n) { derivedStateOf { MugiWorlds.front(position.value, n) == i } }
            Box(
                Modifier
                    .zIndex(depth.toFloat())
                    // the front card's own edges travel to the edges of the screen (nothing inside is stretched)
                    .layout { measurable, constraints ->
                        val g = if (inFront) grow.value else 0f
                        val w = lerp(cardW, screenW, g).roundToPx()
                        val h = lerp(cardH, screenH, g).roundToPx()
                        val placeable = measurable.measure(Constraints.fixed(w, h))
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            placeable.place(((screenW.toPx() - w) / 2f).roundToInt(), lerp(cardTop, 0.dp, g).roundToPx())
                        }
                    }
                    .graphicsLayer {
                        val d = MugiWorlds.offset(i, position.value, n)
                        val a = abs(d)
                        val g = grow.value
                        val front = inFront
                        val s = (1f - 0.16f * a.coerceAtMost(2f)) * (0.92f + 0.08f * rise.value)
                        scaleX = s
                        scaleY = s
                        // the others step aside as the front one opens
                        translationX = sign(d) * ((if (a <= 1f) a * step.toPx() else step.toPx() + (a - 1f) * 52.dp.toPx()) + (if (front) 0f else g * 90.dp.toPx()))
                        rotationY = -26f * d.coerceIn(-1f, 1f)
                        cameraDistance = 14f
                        alpha = MugiWorlds.visibility(d, n) * rise.value * (if (front) 1f else 1f - MugiWorlds.between(g, 0f, 0.6f))
                        shape = RoundedCornerShape(30.dp * (if (front) 1f - g else 1f))
                        clip = true
                    },
            ) {
                WorldCardFace(
                    card, inFront,
                    calm = { (1f - abs(MugiWorlds.offset(i, position.value, n)) * 2f).coerceIn(0f, 1f) },
                    open = { if (inFront) grow.value else 0f },
                    // the real page fades in while its card opens (and out while it shrinks)
                    page = page.takeIf { card.world == current },
                    short = cardH < 330.dp,
                    onOpen = { if (inFront) enter(i, carry = false) else turnTo(position.value + MugiWorlds.offset(i, position.value, n)) },
                    onAction = { if (inFront) enter(i, carry = true) },
                )
            }
        }
        Column(
            Modifier.align(Alignment.BottomCenter).padding(bottom = bottom + 16.dp).zIndex(-50f)
                .graphicsLayer { alpha = (1f - MugiWorlds.between(grow.value, 0f, 0.4f)) * rise.value },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                val front by remember(n) { derivedStateOf { MugiWorlds.front(position.value, n) } }
                cards.forEachIndexed { i, c ->
                    val wide by animateDpAsState(if (i == front) 24.dp else 8.dp, tween(if (still) 0 else 220), label = "worldDot")
                    Box(Modifier.size(width = wide, height = 8.dp).clip(CircleShape).background(if (i == front) c.accent else Color(0x66FFFFFF)))
                }
            }
            Spacer(Modifier.height(12.dp))
            Column(
                Modifier.size(58.dp).clip(CircleShape).background(MugiAether.Accent).clickable(role = Role.Button, onClickLabel = "Close the worlds", onClick = { close() })
                    .semantics { contentDescription = "Close" },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                Icon(Icons.Rounded.Close, null, tint = Color(0xFF1A0A33), modifier = Modifier.size(24.dp))
                Text("Close", color = Color(0xFF1A0A33), fontSize = 11.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
    }
}

/** Leaves quickly and settles softly. */
private val Settle = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)

private fun dragged(position: Float, by: Float, count: Int): Float =
    if (count < 3) (position - by).coerceIn(-0.25f, (count - 1) + 0.25f) else position - by

@Composable
private fun WorldCardFace(
    card: WorldCard, inFront: Boolean, calm: () -> Float, open: () -> Float, page: GraphicsLayer?, short: Boolean, onOpen: () -> Unit, onAction: () -> Unit,
) {
    val shape = RoundedCornerShape(30.dp)
    Box(
        Modifier.fillMaxSize().background(Brush.verticalGradient(card.colors))
            .clickable(role = Role.Button, onClickLabel = if (inFront) "Open ${card.world.title}" else "Bring ${card.world.title} to the front", onClick = onOpen),
    ) {
        Image(painterResource(card.art), null, contentScale = ContentScale.Crop, alignment = BiasAlignment(0f, -0.85f), modifier = Modifier.fillMaxSize())
        if (card.image != null) AsyncImage(model = card.image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Box(Modifier.fillMaxWidth().fillMaxHeight().background(Brush.verticalGradient((if (short) 0.16f else 0.38f) to Color.Transparent, (if (short) 0.6f else 0.72f) to card.colors.last().copy(alpha = 0.9f), 1f to card.colors.last().copy(alpha = 0.97f))))
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(20.dp).graphicsLayer { alpha = 1f - MugiWorlds.between(open(), 0f, 0.35f) }) {
            Text(card.world.title, color = card.accent, fontSize = if (short) 26.sp else 36.sp, lineHeight = if (short) 30.sp else 40.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Column(Modifier.graphicsLayer { alpha = calm() }) {
                Spacer(Modifier.height(4.dp))
                Text(card.title, color = MugiModern.Text, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, maxLines = if (short) 1 else 2, overflow = TextOverflow.Ellipsis)
                card.line?.let { Text(it, color = Color(0xFFDCD2E8), fontSize = 14.sp, lineHeight = 19.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                if (!short) card.progress?.let { p ->
                    Spacer(Modifier.height(10.dp))
                    Box(Modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(Color(0x40FFFFFF))) {
                        Box(Modifier.fillMaxWidth(p.coerceIn(0.02f, 1f)).fillMaxHeight().clip(CircleShape).background(card.accent))
                    }
                }
                Spacer(Modifier.height(if (short) 8.dp else 14.dp))
                Row(
                    Modifier.heightIn(min = 46.dp).clip(CircleShape).background(card.accent)
                        .clickable(enabled = inFront, role = Role.Button, onClickLabel = card.action, onClick = onAction).padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(if (card.world == MugiWorld.READ) Icons.Rounded.AutoStories else Icons.Rounded.PlayArrow, null, tint = Ink, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(7.dp))
                    Text(card.action, color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
        if (page != null) Box(
            Modifier.fillMaxSize().drawBehind {
                val shown = MugiWorlds.between(open(), 0.2f, 0.75f)
                val w = page.size.width
                if (shown > 0f && w > 0) {
                    page.alpha = shown
                    scale(size.width / w, pivot = Offset.Zero) { drawLayer(page) }
                }
            },
        )
        // the card's rim, gone by the time it's the whole screen
        Box(
            Modifier.fillMaxSize().graphicsLayer { alpha = 1f - MugiWorlds.between(open(), 0f, 0.7f) }
                .border(if (inFront) 2.5.dp else 1.dp, if (inFront) card.accent else Color(0x40FFFFFF), shape),
        )
    }
}
