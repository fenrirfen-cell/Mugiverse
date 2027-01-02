package com.nuvio.app.mugi

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.draw.blur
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
 * The colors behind Movies, TV, Anime, Asian Drama and plugin pages, from the title on the big card. The page itself is
 * cut off under the header, so they are drawn behind the page.
 */
object MugiHeroBackdrop {
    /** [position]: the page of [images] in view, with the part of a swipe (1.4 = 40% on the way from 1 to 2). */
    class Shown(val images: List<String?>, val position: () -> Float)

    internal var shown by mutableStateOf<Shown?>(null)

    /** Pure (unit-tested): how strongly picture [i] shows at [position]. */
    internal fun strength(i: Int, position: Float): Float = (1f - kotlin.math.abs(position - i)).coerceIn(0f, 1f)
}

/** Put on the hero: the page takes this title's colors, and keeps them when the hero itself scrolls out of sight. */
@Composable
fun Modifier.mugiHeroBackdrop(images: List<String?>, position: () -> Float): Modifier {
    val active = LocalScreenActive.current
    val mine = remember(images) { MugiHeroBackdrop.Shown(images, position) }
    DisposableEffect(mine, active) {
        if (active) MugiHeroBackdrop.shown = mine
        else if (MugiHeroBackdrop.shown === mine) MugiHeroBackdrop.shown = null
        onDispose { }
    }
    return this
}

/** Behind the page and the header, over the purple page. */
@Composable
fun MugiHeroBackdropLayer() {
    // another tab or category: the old colors melt into the new ones
    Crossfade(MugiHeroBackdrop.shown, animationSpec = tween(420), label = "hero") { hero -> if (hero != null) Backdrop(hero) }
}

/**
 * The featured show's colors over the whole page (owner, Jan 2: like the Reading side): a tiny copy of its picture
 * stretched to the page, so nothing sharp shows, and dark enough everywhere for white words.
 */
@Composable
private fun Backdrop(hero: MugiHeroBackdrop.Shown) {
    val page = MugiModern.Background
    Box(Modifier.fillMaxSize()) {
        Pictures(hero, soft = true, Modifier.fillMaxSize().graphicsLayer { alpha = 0.8f }.blur(72.dp))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to page.copy(alpha = 0.5f), 0.35f to page.copy(alpha = 0.44f), 0.75f to page.copy(alpha = 0.62f), 1f to page.copy(alpha = 0.8f))))
    }
}

/**
 * The same colors inside the bottom bar (owner, Jan 2: "why is the island purple?"), a little lighter than the page so the
 * bar stands out. Solid: nothing behind it shows through its words.
 */
@Composable
internal fun MugiHeroTint(modifier: Modifier = Modifier) {
    val hero = MugiHeroBackdrop.shown.takeIf { MugiWatch.selectorShown.value && MugiGlassCards.on() }
    Crossfade(hero, modifier = modifier, animationSpec = tween(420), label = "bar") { now ->
        if (now != null) Box(Modifier.fillMaxSize().background(MugiModern.Background)) {
            Pictures(now, soft = true, Modifier.fillMaxSize().graphicsLayer { alpha = 0.8f }.blur(44.dp))
            Box(Modifier.fillMaxSize().background(MugiModern.Background.copy(alpha = 0.5f)))
            Box(Modifier.fillMaxSize().background(MugiGlassCards.body))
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
                model = remember(url, soft) { ImageRequest.Builder(context).data(url).apply { if (soft) { size(12, 8); precision(coil3.size.Precision.EXACT) } }.build() },
                contentDescription = null,
                // never stretched: a wide picture pulled over a tall page became stripes (owner, Jan 2)
                contentScale = ContentScale.Crop,
                // keep faces (usually in the upper middle of a backdrop)
                alignment = BiasAlignment(0f, -0.3f),
                filterQuality = if (soft) FilterQuality.High else FilterQuality.Low,
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = MugiHeroBackdrop.strength(i, hero.position()) },
            )
        }
    }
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

    private val fill get() = MugiGlassCards.pill

    /** One soft button per part; [small] (the sliders) is a round one at the end. */
    @Composable
    internal fun Pills(parts: List<@Composable (Modifier) -> Unit>, small: (@Composable (Modifier) -> Unit)?) {
        val shape = RoundedCornerShape(22.dp)
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 0.dp, bottom = 11.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            parts.forEach { part ->
                Box((if (parts.size == 1) Modifier.width(150.dp) else Modifier.weight(1f)).height(44.dp).clip(shape).background(fill).border(1.dp, MugiGlassCards.pillEdge, shape)) { part(Modifier.fillMaxSize()) }
            }
            if (small != null) Box(Modifier.size(44.dp).clip(CircleShape).background(fill).border(1.dp, MugiGlassCards.pillEdge, CircleShape)) { small(Modifier.fillMaxSize()) }
        }
    }
}
