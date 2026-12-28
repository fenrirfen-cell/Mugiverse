package com.nuvio.app.mugi

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import com.nuvio.app.core.ui.LocalScreenActive
import com.nuvio.app.readmode.MugiHeaderScroll

/**
 * The picture at the top of Movies, TV, Anime, Asian Drama and plugin pages (owner-approved mockup, Dec 27: "it look
 * disconnected"). It has no edges: it goes up behind the header, fades into the page below, and leaves a little of its
 * color behind the first row. The page itself is cut off under the header, so the picture is drawn behind the page and
 * follows the hero's real place on it.
 */
object MugiHeroBackdrop {
    /** [position]: the page of [images] in view, with the part of a swipe (1.4 = 40% on the way from 1 to 2). */
    class Shown(val images: List<String?>, val position: () -> Float)

    internal var shown by mutableStateOf<Shown?>(null)
    /** Where the hero ends right now, and where it ends with the page at its top (px from the top of the window). */
    internal var bottomPx by mutableFloatStateOf(0f)
    internal var restPx by mutableFloatStateOf(0f)

    /** Pure (unit-tested): how strongly picture [i] shows at [position]. */
    internal fun strength(i: Int, position: Float): Float = (1f - kotlin.math.abs(position - i)).coerceIn(0f, 1f)
}

/** Put on the hero: its picture is drawn behind the page while this page is the one on screen. */
@Composable
fun Modifier.mugiHeroBackdrop(images: List<String?>, position: () -> Float): Modifier {
    val active = LocalScreenActive.current
    val mine = remember(images) { MugiHeroBackdrop.Shown(images, position) }
    DisposableEffect(mine, active) {
        if (active) MugiHeroBackdrop.shown = mine
        onDispose { if (MugiHeroBackdrop.shown === mine) MugiHeroBackdrop.shown = null }
    }
    val bottom = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(active) {
        if (active) snapshotFlow { bottom.floatValue to (MugiHeaderScroll.offsetPx == 0f) }.collect { (b, atTop) ->
            if (b == 0f) return@collect
            MugiHeroBackdrop.bottomPx = b
            if (atTop || MugiHeroBackdrop.restPx == 0f) MugiHeroBackdrop.restPx = b
        }
    }
    return this.onGloballyPositioned { bottom.floatValue = it.positionInWindow().y + it.size.height }
}

/** Behind the page and the header, over the purple page. */
@Composable
fun MugiHeroBackdropLayer() {
    // another tab or category: the old picture melts into the new one
    Crossfade(MugiHeroBackdrop.shown, animationSpec = tween(280), label = "hero") { hero -> if (hero != null) Backdrop(hero) }
}

@Composable
private fun Backdrop(hero: MugiHeroBackdrop.Shown) {
    val density = LocalDensity.current
    val top = remember { mutableFloatStateOf(0f) }
    val restPx = MugiHeroBackdrop.restPx - top.floatValue
    if (restPx <= 0f) return
    val rest = with(density) { restPx.toDp() }
    val glow = rest + 170.dp
    val page = MugiModern.Background
    Box(Modifier.fillMaxSize().onGloballyPositioned { top.floatValue = it.positionInWindow().y }) {
        Box(Modifier.fillMaxWidth().height(glow).graphicsLayer { translationY = MugiHeroBackdrop.bottomPx - MugiHeroBackdrop.restPx }) {
            // the picture's colors: a tiny copy stretched over everything, so nothing sharp shows behind the header or the
            // buttons, and faces in the picture aren't zoomed in to fill the height
            Pictures(hero, soft = true, Modifier.fillMaxWidth().height(glow).fade(0f to 0.85f, 0.55f * (rest / glow) to 0.7f, rest / glow to 0.34f, 1f to 0f))
            // the picture itself, melting into those colors above and into the page below
            // (it starts under the tabs, so nobody's face is behind them)
            Pictures(hero, soft = false, Modifier.padding(top = rest * 0.2f).fillMaxWidth().height(rest * 0.8f).fade(0f to 0f, 0.2f to 1f, 0.52f to 1f, 0.76f to 0.45f, 0.96f to 0f))
            // darker behind the clock, icons and tabs, and behind the words
            Box(
                Modifier.fillMaxWidth().height(rest).background(
                    Brush.verticalGradient(
                        0f to page.copy(alpha = 0.84f), 0.24f to page.copy(alpha = 0.68f), 0.42f to page.copy(alpha = 0.08f), 0.52f to page.copy(alpha = 0.14f),
                        0.78f to page.copy(alpha = 0.5f), 1f to Color.Transparent,
                    ),
                ),
            )
            Box(
                Modifier.fillMaxWidth().height(rest).fade(0.36f to 0f, 0.58f to 1f, 0.85f to 1f, 1f to 0f).background(
                    Brush.horizontalGradient(0f to page.copy(alpha = 0.66f), 0.5f to page.copy(alpha = 0.3f), 0.85f to Color.Transparent),
                ),
            )
        }
    }
}

@Composable
private fun Pictures(hero: MugiHeroBackdrop.Shown, soft: Boolean, modifier: Modifier) {
    val context = LocalPlatformContext.current
    // only the picture in view and the ones beside it are loaded
    val near by remember(hero) { derivedStateOf { hero.position().let { p -> (p.toInt() - 1)..(p.toInt() + 2) } } }
    Box(modifier) {
        hero.images.forEachIndexed { i, url ->
            if (i !in near || url.isNullOrBlank()) return@forEachIndexed
            AsyncImage(
                model = remember(url, soft) { ImageRequest.Builder(context).data(url).apply { if (soft) size(32, 18) }.build() },
                contentDescription = null,
                contentScale = if (soft) ContentScale.FillBounds else ContentScale.Crop,
                // keep faces (usually in the upper middle of a backdrop)
                alignment = BiasAlignment(0f, -0.3f),
                filterQuality = if (soft) FilterQuality.High else FilterQuality.Low,
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = MugiHeroBackdrop.strength(i, hero.position()) },
            )
        }
    }
}

/** Fades the content itself: how much of it is left at each height. */
private fun Modifier.fade(vararg stops: Pair<Float, Float>): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(Brush.verticalGradient(*stops.map { (at, a) -> at to Color.Black.copy(alpha = a) }.toTypedArray()), blendMode = BlendMode.DstIn)
    }

/**
 * Calendar, Catalogs and the filters: under the picture, right above the rows they change (owner, Dec 27: the bar over
 * the picture "make it look weird"). Pages without a hero keep them in the header.
 */
object MugiPageTools {
    private var owners by mutableStateOf(setOf<Any>())

    /** The page on screen draws the buttons itself: the header leaves them out and is that much shorter. */
    val onPage: Boolean get() = owners.isNotEmpty()

    /** Drawn by the header's owner, which has their actions. */
    var content by mutableStateOf<(@Composable () -> Unit)?>(null)

    @Composable
    fun Claim() {
        val active = LocalScreenActive.current
        val me = remember { Any() }
        DisposableEffect(active) {
            if (active) owners = owners + me
            onDispose { owners = owners - me }
        }
    }

    @Composable
    fun OnPage(modifier: Modifier = Modifier) { Box(modifier.fillMaxWidth()) { content?.invoke() } }

    private val fill = Color(0x26C9A7FF)

    /** One soft button per part; [small] (the sliders) is a round one at the end. */
    @Composable
    internal fun Pills(parts: List<@Composable (Modifier) -> Unit>, small: (@Composable (Modifier) -> Unit)?) {
        val shape = RoundedCornerShape(20.dp)
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            parts.forEach { part ->
                Box((if (parts.size == 1) Modifier.width(150.dp) else Modifier.weight(1f)).height(40.dp).clip(shape).background(fill)) { part(Modifier.fillMaxSize()) }
            }
            if (small != null) Box(Modifier.size(40.dp).clip(CircleShape).background(fill)) { small(Modifier.fillMaxSize()) }
        }
    }
}
