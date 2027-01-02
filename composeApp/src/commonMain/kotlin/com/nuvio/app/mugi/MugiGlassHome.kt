package com.nuvio.app.mugi

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import coil3.compose.AsyncImage
import com.nuvio.app.core.ui.LocalScreenActive
import com.nuvio.app.features.details.components.HeroTrailerPlayerSurface
import com.nuvio.app.readmode.FenrirHeroPage
import com.nuvio.app.readmode.MugiHeaderScroll

/**
 * The glass Watch home (owner-approved pictures, Jan 2): every part of the page sits on a clear glass card in the color
 * of the featured show, like the Reading side. Plain gradients, no blur, so scrolling stays smooth.
 */
object MugiGlassCards {
    /** Space beside the cards, and inside them. */
    val side = 12.dp
    val inner = 14.dp
    val gap = 11.dp
    val radius = 24.dp
    val gold = Color(0xFFFFD79A)
    val body: Brush = Brush.verticalGradient(0f to Color(0x2BFFFFFF), 1f to Color(0x14FFFFFF))
    val edge: Brush = Brush.verticalGradient(0f to Color(0x66FFFFFF), 0.25f to Color(0x3DFFFFFF), 1f to Color(0x2EFFFFFF))
    val pill = Color(0x2BFFFFFF)
    val pillEdge = Color(0x52FFFFFF)

    /** The crown beside "Popular now". */
    val Crown: ImageVector by lazy {
        ImageVector.Builder(name = "MugiCrown", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).addPath(
            pathData = addPathNodes("M3,7.5 L7.6,11.4 L12,4.5 L16.4,11.4 L21,7.5 L19.2,18 A1.4,1.4 0,0 1,17.8 19.2 H6.2 A1.4,1.4 0,0 1,4.8 18 Z"),
            fill = androidx.compose.ui.graphics.SolidColor(Color.White),
        ).build()
    }

    /** The glass look is part of the Modern look only. */
    @Composable
    fun on(): Boolean = mugiOn() && MugiAppStyle.modern

    /** Only rows with a meaning of their own get a picture beside the name (unit-tested). */
    internal fun iconFor(title: String): ImageVector? = when {
        title.startsWith("Top 10") -> Icons.AutoMirrored.Rounded.TrendingUp
        title == "For You" || title.startsWith("Because you") -> Icons.Rounded.AutoAwesome
        title.startsWith("Continue") -> Icons.Rounded.Schedule
        else -> null
    }
}

fun Modifier.mugiGlassBody(radius: Dp = MugiGlassCards.radius): Modifier {
    val shape = RoundedCornerShape(radius)
    return this.clip(shape).background(MugiGlassCards.body).border(1.dp, MugiGlassCards.edge, shape)
}

/** A row on its own glass card. Outside the Modern look it's only the row. */
@Composable
fun MugiRowCard(modifier: Modifier = Modifier, top: Dp = 0.dp, bottom: Dp = 14.dp, content: @Composable () -> Unit) {
    if (!MugiGlassCards.on()) { content(); return }
    Box(modifier.fillMaxWidth().padding(horizontal = MugiGlassCards.side).padding(bottom = MugiGlassCards.gap).mugiGlassBody().padding(top = top, bottom = bottom)) { content() }
}

/** The name of a card, with "All ›" when there's more. */
@Composable
fun MugiCardTitle(title: String, modifier: Modifier = Modifier, icon: ImageVector? = MugiGlassCards.iconFor(title), onAll: (() -> Unit)? = null, end: @Composable () -> Unit = {}) {
    Row(modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = MugiAether.Accent, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(
            title, color = MugiModern.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        end()
        if (onAll != null) Row(
            Modifier.height(40.dp).clip(RoundedCornerShape(20.dp)).clickable(role = Role.Button, onClickLabel = "See all $title", onClick = onAll).padding(start = 12.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("All", color = MugiModern.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MugiAether.Accent, modifier = Modifier.size(20.dp))
        }
    }
}

// ---------------------------------------------------------------------------- Popular now

/** Low enough that Continue watching shows under it without scrolling, also on the Fold's small screen. */
@Composable
internal fun mugiPopularHeight(): Dp {
    val density = LocalDensity.current
    val window = with(density) { LocalWindowInfo.current.containerSize.height.toDp() }
    val dock = MugiBarSpace.height.value.takeIf { it > 0.dp } ?: 100.dp
    return mugiPopularHeight(window, com.nuvio.app.readmode.modeBarHeight(), dock, density.fontScale)
}

/** What's left between the header and the bottom bar, less the next card's name (unit-tested). */
internal fun mugiPopularHeight(window: Dp, header: Dp, dock: Dp, letters: Float): Dp {
    val larger = letters.coerceIn(1f, 1.25f)
    return (window - header - dock - MugiGlassCards.gap - 50.dp).coerceIn(212.dp * larger, 380.dp * larger)
}

/** Long names get smaller letters so they stay beside the posters (unit-tested). */
internal fun mugiTitleSize(title: String): Int {
    val longest = title.split(' ').maxOfOrNull { it.length } ?: 0
    return when {
        title.length > 34 || longest > 13 -> 21
        title.length > 20 || longest > 10 -> 25
        else -> 31
    }
}

/**
 * The featured titles on one glass card: the name and Play on the left, a fan of posters on the right. After two quiet
 * seconds the trailer fades in on the same card (see [MugiTrailerPreview]); swiping or scrolling away stops it.
 */
@Composable
fun MugiPopularCard(pages: List<FenrirHeroPage>, modifier: Modifier = Modifier, heading: String = "Popular now", onAll: (() -> Unit)? = null) {
    if (pages.isEmpty()) return
    val now by rememberUpdatedState(pages)
    val pager = rememberPagerState(pageCount = { now.size })
    val first = pages.first().key
    LaunchedEffect(first) { if (pager.currentPage != 0) pager.scrollToPage(0) }
    val images = remember(pages) { pages.map { it.image ?: it.poster } }
    val active = LocalScreenActive.current
    val resumed by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    // the header is gone: the card is on its way out of sight
    val away by remember { derivedStateOf { MugiHeaderScroll.underSlim() } }
    val watching = active && resumed.isAtLeast(Lifecycle.State.RESUMED) && !away
    val dragged by pager.interactionSource.collectIsDraggedAsState()
    val settled = pager.settledPage
    val shown = pages.getOrNull(settled)

    val preview = rememberMugiTrailer(shown?.key?.takeIf { shown.textlessLookup }, play = watching && !dragged && pager.currentPage == settled && !pager.isScrollInProgress)
    val motion by MugiMotion.settings.collectAsStateWithLifecycle()
    // on to the next title after a while, never while you touch it or a trailer is on
    LaunchedEffect(settled, pages.size, watching, dragged, preview.busy, motion.spotlightAutoplay) {
        if (pages.size < 2 || !watching || dragged || preview.busy || !motion.spotlightAutoplay || MugiMotion.reduceMotion()) return@LaunchedEffect
        kotlinx.coroutines.delay(10_000)
        pager.animateScrollToPage((pager.currentPage + 1) % pages.size, animationSpec = tween(450))
    }
    val film by animateFloatAsState(if (preview.showing) 1f else 0f, tween(500), label = "trailer")

    val position = { pager.currentPage + pager.currentPageOffsetFraction }
    Box(
        modifier.fillMaxWidth().padding(horizontal = MugiGlassCards.side).padding(bottom = MugiGlassCards.gap)
            .mugiHeroBackdrop(images, position)
            .height(mugiPopularHeight()).mugiGlassBody(),
    ) {
        Spotlight(pages, position)
        preview.source?.let { s ->
            HeroTrailerPlayerSurface(
                sourceUrl = s.videoUrl, sourceAudioUrl = s.audioUrl, playWhenReady = preview.playing, muted = preview.muted,
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = film },
                onReady = preview::ready, onEnded = preview::over, onError = preview::over, onProgress = preview::progress,
            )
        }
        // the words stay readable over any picture; a trailer keeps its middle clear
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0x9E0F0A1A), 0.24f to Color(0x1F0F0A1A), 0.5f to Color(0x260F0A1A), 1f to Color(0xD90F0A1A))))
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - film }.background(Brush.horizontalGradient(0f to Color(0x8C0F0A1A), 0.62f to Color(0x000F0A1A))))
        Column(Modifier.fillMaxSize().padding(top = 6.dp)) {
            MugiCardTitle(heading, Modifier.padding(horizontal = MugiGlassCards.inner), icon = MugiGlassCards.Crown, onAll = onAll, end = {
                if (pages.size > 1) Row(
                    Modifier.semantics { contentDescription = "${settled + 1} of ${pages.size}" }, horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    pages.indices.forEach { i -> Box(Modifier.size(width = if (i == pager.currentPage) 15.dp else 6.dp, height = 6.dp).clip(CircleShape).background(if (i == pager.currentPage) Color.White else Color(0x59FFFFFF))) }
                }
            })
            HorizontalPager(state = pager, modifier = Modifier.fillMaxWidth().weight(1f), key = { now.getOrNull(it)?.key ?: "gone-$it" }) { i ->
                val p = now.getOrNull(i) ?: return@HorizontalPager
                PopularPage(p, if (i == settled) film else 0f)
            }
        }
        if (preview.showing) {
            Box(Modifier.align(Alignment.BottomEnd).padding(end = 6.dp, bottom = 9.dp)) {
                GlassRound(if (preview.muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp, if (preview.muted) "Turn sound on" else "Turn sound off", preview::sound)
            }
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color(0x40FFFFFF))) {
                Box(Modifier.fillMaxWidth().fillMaxHeight().graphicsLayer { scaleX = preview.at; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f) }.background(MugiAether.Accent))
            }
        }
    }
}

/** A white-edged round button on glass; the whole 48 dp can be touched. */
@Composable
private fun GlassRound(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(42.dp).clip(CircleShape).background(Color(0x99180F2A)).border(1.dp, MugiGlassCards.pillEdge, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(22.dp))
        }
    }
}

/** The wide pictures of the titles, each melting into the next as you swipe: the word-free one when TMDB has it. */
@Composable
private fun Spotlight(pages: List<FenrirHeroPage>, position: () -> Float) {
    val at by rememberUpdatedState(position)
    val near by remember(pages) { derivedStateOf { at().let { p -> (p.toInt() - 1)..(p.toInt() + 2) } } }
    pages.forEachIndexed { i, p ->
        if (i !in near) return@forEachIndexed
        androidx.compose.runtime.key(p.key) {
            val clean by androidx.compose.runtime.produceState<String?>(null, p.key) {
                if (p.textlessLookup) value = runCatching { com.nuvio.app.features.tmdb.TmdbService.textlessBackdrop(p.key.substringAfter(':'), p.key.substringBefore(':')) }.getOrNull()
            }
            val art = clean ?: p.image ?: p.poster
            if (!art.isNullOrBlank()) AsyncImage(
                model = art, contentDescription = null, contentScale = ContentScale.Crop,
                // faces are usually in the upper middle
                alignment = BiasAlignment(0f, -0.35f),
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = MugiHeroBackdrop.strength(i, at()) },
            )
        }
    }
}

@Composable
private fun PopularPage(p: FenrirHeroPage, film: Float) {
    BoxWithConstraints(
        Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClickLabel = "Details for ${p.title}", onClick = p.onInfo),
    ) {
        val wide = maxWidth >= 560.dp
        // little room (the closed Fold): smaller letters, so Play always shows whole
        val tight = maxHeight < 196.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.25f)
        val playing = film > 0.5f
        Column(
            Modifier.align(Alignment.BottomStart).widthIn(max = 560.dp).fillMaxWidth()
                // room for the speaker button while the trailer is on
                .padding(start = MugiGlassCards.inner, bottom = 9.dp, end = if (playing) 60.dp else MugiGlassCards.inner),
        ) {
            if (playing) Text(
                "Trailer", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0x8C180F2A)).padding(horizontal = 8.dp, vertical = 2.dp),
            ) else if (!p.tag.isNullOrBlank()) Text(
                com.nuvio.app.readmode.heroTag(p.tag), color = MugiGlassCards.gold, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            val size = if (playing) 22 else mugiTitleSize(p.title) + (if (wide) 8 else 3) - if (tight) 6 else 0
            Text(
                p.title, color = Color.White, fontSize = size.sp, lineHeight = (size * 1.07f).sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.4).sp,
                maxLines = if (playing) 1 else 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp),
            )
            val details = (listOfNotNull(p.rating?.let { "★ $it" }) + p.meta.orEmpty().split(" • ", "  ·  ", " · ").map { it.trim() }.filter { it.isNotEmpty() } + listOfNotNull(p.audio)).distinct()
            if (!playing && details.isNotEmpty()) Text(
                details.joinToString("  ·  "), color = Color(0xFFF1ECF8), fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp),
            )
            Spacer(Modifier.height(if (tight || playing) 4.dp else 9.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.height(42.dp).clip(RoundedCornerShape(21.dp)).background(Color.White).clickable(role = Role.Button, onClickLabel = "Play ${p.title}", onClick = p.onPlay).padding(start = 18.dp, end = 21.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color(0xFF1A0A33), modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Play", color = Color(0xFF1A0A33), fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
                p.onToggleSave?.let { save ->
                    Spacer(Modifier.width(5.dp))
                    GlassRound(if (p.saved == true) Icons.Rounded.Check else Icons.Rounded.Add, if (p.saved == true) "Remove from My List" else "Add to My List", save)
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------- Continue watching

/** Continue watching on glass: the name, what's left and how far you are, on the picture itself. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MugiGlassResume(title: String, entries: List<ResumeUi>, thumbnail: @Composable (ResumeUi) -> Unit, onResume: (String) -> Unit, onMenu: (String) -> Unit, onSeeAll: (() -> Unit)?) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = MugiGlassCards.side).padding(bottom = MugiGlassCards.gap).mugiGlassBody().padding(top = 6.dp, bottom = 14.dp),
    ) {
        // the same words as in the approved picture; "Upcoming" keeps its own name
        MugiCardTitle(if (title == "Continue Watching") "Continue watching" else title, Modifier.padding(horizontal = MugiGlassCards.inner), icon = Icons.Rounded.Schedule, onAll = onSeeAll)
        Spacer(Modifier.height(4.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = MugiGlassCards.inner), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(entries, key = { it.id }) { item ->
                val shape = RoundedCornerShape(15.dp)
                // one on its own fills the card
                val size = if (entries.size == 1) Modifier.widthIn(max = 420.dp).fillParentMaxWidth().height(150.dp) else Modifier.width(222.dp).height(126.dp)
                Box(
                    size.clip(shape).background(Color(0xFF241A38)).border(1.dp, MugiGlass.PosterEdge, shape)
                        .combinedClickable(onClickLabel = "Resume ${item.title}", onLongClickLabel = "More for ${item.title}", onLongClick = { onMenu(item.id) }, onClick = { onResume(item.id) }),
                ) {
                    thumbnail(item)
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0x14120A20), 0.4f to Color(0x33120A20), 1f to Color(0xE0120A20))))
                    Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 13.dp, end = 13.dp, bottom = 12.dp)) {
                        Text(item.title, color = Color.White, fontSize = 16.5.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val line = listOf(item.subtitle.substringBefore(" • ").trim(), item.remaining).filter { it.isNotBlank() }.joinToString("  ·  ")
                        Text(line.ifEmpty { " " }, color = Color(0xFFE6DFF0), fontSize = 13.sp, lineHeight = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(4.dp).clip(CircleShape).background(Color(0x4DFFFFFF))) {
                            Box(Modifier.fillMaxWidth(item.progress.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f).fillMaxHeight().clip(CircleShape).background(MugiAether.Accent))
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------- a source's own page

/** Under the tabs on a source's page: whether its site works, and its own search. */
@Composable
internal fun MugiSourceBar(name: String, sourceId: String) {
    val entries by com.nuvio.app.readmode.FenrirSourceHealth.entries.collectAsStateWithLifecycle()
    val health = entries[sourceId]?.health
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = MugiGlassCards.side).padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (health != null) {
            Box(Modifier.size(9.dp).clip(CircleShape).background(Color(com.nuvio.app.readmode.FenrirSourceHealth.color(health))))
            Spacer(Modifier.width(8.dp))
        }
        Text(
            if (health == null) name else "$name, ${if (health == com.nuvio.app.readmode.FenrirSourceHealth.Health.ONLINE) "working" else health.label.replaceFirstChar { it.lowercase() }}",
            color = MugiModern.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(10.dp))
        Row(
            Modifier.height(44.dp).clip(RoundedCornerShape(22.dp)).background(MugiGlassCards.pill).border(1.dp, MugiGlassCards.pillEdge, RoundedCornerShape(22.dp))
                .clickable(role = Role.Button, onClickLabel = "Search $name") { com.nuvio.app.readmode.FenrirSourceHomeUi.searching.value = true }.padding(horizontal = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Search, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (name.length <= 12) "Search $name" else "Search here", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

/** One add-on on its own, with nothing for this tab. */
@Composable
internal fun MugiNothingHere() {
    MugiRowCard(top = 16.dp, bottom = 10.dp) {
        Column(Modifier.fillMaxWidth().padding(horizontal = MugiGlassCards.inner)) {
            Text("Nothing here from this add-on", color = MugiModern.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text("Try another tab, or go back to everything together.", color = Color(0xFFD3CCDF), fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
            Box(Modifier.height(48.dp).clip(RoundedCornerShape(24.dp)).clickable(role = Role.Button) { MugiStremioHome.pick(null) }, contentAlignment = Alignment.CenterStart) {
                Text("Show everything", color = MugiAether.Accent, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 12.dp))
            }
        }
    }
}
