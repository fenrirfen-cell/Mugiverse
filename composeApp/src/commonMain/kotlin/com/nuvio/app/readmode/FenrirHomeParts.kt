package com.nuvio.app.readmode

import com.nuvio.app.mugi.mugiHeroBackdrop
import com.nuvio.app.mugi.mugiGlassCover
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage

private val Gold = Color(0xFFF5C518)
// Modern uses its accent (ice blue); Fenrir and Voyage keep coral red
private val HomeOnRed: Color get() = if (com.nuvio.app.mugi.MugiAppStyle.modern && com.nuvio.app.mugi.mugiOnNow()) Color(0xFF1A0A33) else Color.White
private val HomeRed: Color get() = if (com.nuvio.app.mugi.MugiAppStyle.modern && com.nuvio.app.mugi.mugiOnNow()) com.nuvio.app.mugi.MugiAether.Accent else Color(0xFFFF4D57)
private val MutedText = Color(0xFF8C8C98)

/** Fenrir Home: a row title, a small grey "where it's from" line, and a round › for See all. */
@Composable
fun FenrirRowHeader(title: String, subtitle: String?, horizontalPadding: Dp, onSeeAll: (() -> Unit)?) {
    if (com.nuvio.app.mugi.mugiWatchOn()) {
        // MugiVerse Watch: title plates, medallions and a gold rope (supplied artwork)
        com.nuvio.app.mugi.MugiWatchRowHeader(title, subtitle, horizontalPadding, onSeeAll)
        return
    }
    if (com.nuvio.app.mugi.mugiOn()) {
        com.nuvio.app.mugi.MugiRowHeader(title, subtitle, horizontalPadding, onSeeAll)
        return
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = horizontalPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, color = MutedText, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (onSeeAll != null) {
            Box(
                Modifier.size(32.dp).clip(CircleShape).background(Color(0xFF1E1E26)).clickable(onClick = onSeeAll),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "See all", tint = Color(0xFFDCDCE4), modifier = Modifier.size(22.dp))
            }
        }
    }
}

/** Small gold "★ 8.7" chip for posters. */
@Composable
fun FenrirRatingChip(rating: String, modifier: Modifier = Modifier) {
    Text(
        "★ $rating",
        color = Gold, fontSize = 10.sp, fontWeight = FontWeight.Bold,
        modifier = modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xD9000000)).padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

/** SUB / DUB chip for posters: red when dubbed. */
@Composable
fun FenrirAudioChip(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        color = if ("DUB" in text) HomeOnRed else Color.White, fontSize = 9.5.sp, fontWeight = FontWeight.Bold,
        modifier = modifier.clip(RoundedCornerShape(8.dp))
            .background(if ("DUB" in text) HomeRed else Color(0xD9202028))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

/** One entry of the Top 10 row. */
class FenrirTopEntry(val key: String, val title: String, val image: String?, val onClick: () -> Unit)

/** "Top 10" row: posters with big outlined numbers beside them. */
@Composable
fun FenrirTop10Row(title: String, subtitle: String?, entries: List<FenrirTopEntry>, horizontalPadding: Dp) {
    if (com.nuvio.app.mugi.mugiWatchOn()) {
        // MugiVerse Watch: the engraved gold numbers beside gold-edged posters
        com.nuvio.app.mugi.MugiTop10Row(title, subtitle, entries, horizontalPadding)
        return
    }
    if (entries.size < 3) return
    Column(Modifier.fillMaxWidth().padding(top = 18.dp)) {
        FenrirRowHeader(title, subtitle, horizontalPadding, onSeeAll = null)
        Spacer(Modifier.height(10.dp))
        LazyRow(
            contentPadding = PaddingValues(start = (horizontalPadding - 6.dp).coerceAtLeast(0.dp), end = horizontalPadding),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            itemsIndexed(entries.take(10), key = { _, e -> e.key }) { index, e ->
                Row(Modifier.clickable(onClick = e.onClick), verticalAlignment = Alignment.Bottom) {
                    Text(
                        "${index + 1}",
                        style = TextStyle(
                            color = Color(0xFFA0A0B4),
                            fontSize = 96.sp,
                            fontWeight = FontWeight.Black,
                            drawStyle = Stroke(width = 4f),
                            lineHeight = 96.sp,
                        ),
                        modifier = Modifier.offset(x = 14.dp, y = 14.dp),
                    )
                    Box(
                        Modifier.width(100.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(12.dp)).background(Color(0xFF1C1C24)),
                    ) {
                        if (!e.image.isNullOrBlank()) {
                            AsyncImage(model = e.image, contentDescription = e.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().mugiGlassCover(com.nuvio.app.mugi.MugiAppStyle.modern, 12.dp))
                        }
                    }
                }
            }
        }
    }
}

/**
 * Lets a full-width banner start at the very top of the screen, behind the FENRIR WATCH bar,
 * while the rest of the page keeps its place.
 */
fun Modifier.fenrirUnderTopBar(shift: Dp): Modifier = this.layout { measurable, constraints ->
    val s = shift.roundToPx()
    val p = measurable.measure(constraints)
    layout(p.width, (p.height - s).coerceAtLeast(0)) { p.place(0, -s) }
}

/** One page of the featured banner. */
class FenrirHeroPage(
    val key: String,
    val image: String?,
    val logo: String?,
    val title: String,
    val tag: String?,
    val meta: String?,
    val rating: String?,
    val audio: String?,
    val onPlay: () -> Unit,
    val onInfo: () -> Unit,
    val saved: Boolean? = null,
    val onToggleSave: (() -> Unit)? = null,
    /** True when [image] is a wide background with no words on it (so the title may go over it). */
    val imageTextless: Boolean = false,
    /** Spotlight: look up a word-free TMDB backdrop for "type:id" in [key]. */
    val textlessLookup: Boolean = true,
    /** Spotlight: fill the 16:9 area (for very wide banners) instead of showing the picture whole. */
    val fill: Boolean = false,
    /** r736 (Asian Drama hero): year · genre and the rating on ONE line, so the footer is tighter. */
    val compactMeta: Boolean = false,
    /** The upright poster, for the fan on the glass card (null: [image]). */
    val poster: String? = null,
)

/**
 * Fenrir Home's featured banner: full width from the top of the screen, the picture fading into
 * the page, with rank, title, details, rating, a white Play button and round My list / Info.
 * Swipe or wait to move on.
 */
@Composable
fun FenrirBleedHero(pages: List<FenrirHeroPage>, height: Dp, topBarRoom: Dp, modifier: Modifier = Modifier, heading: String = "Popular now", onAll: (() -> Unit)? = null) {
    if (pages.isEmpty()) return
    // Modern (owner, Jan 2): the featured titles on a glass card, on all four tabs and on a source's own page
    if (com.nuvio.app.mugi.MugiGlassCards.on()) {
        com.nuvio.app.mugi.MugiPopularCard(pages, modifier, heading, onAll)
        return
    }
    val currentPages = androidx.compose.runtime.rememberUpdatedState(pages)
    val heroMugi = com.nuvio.app.mugi.mugiOn()
    // Modern (Aether): the approved full-bleed layout (owner, Dec 14: "La Bola Negra" at 1:06 in 38713.mp4) on all
    // four Cinema tabs, drawn with this hero's plain (non-Voyage) styling; the card carousel stays for other looks
    val aetherBleed = com.nuvio.app.mugi.MugiAether.on && com.nuvio.app.mugi.MugiAppStyle.modern
    val mugiWatch = com.nuvio.app.mugi.mugiWatchOn() && !aetherBleed
    val pagerState = androidx.compose.foundation.pager.rememberPagerState(pageCount = { currentPages.value.size })
    androidx.compose.runtime.LaunchedEffect(pagerState, pages.size, mugiWatch) {
        if (pages.size <= 1) return@LaunchedEffect
        // MugiVerse Watch Spotlight: no automatic movement (swipe by hand)
        if (mugiWatch) return@LaunchedEffect
        // MugiVerse: every 10 s (each turn loads a new picture); not at all with reduced motion / Battery Saver
        if (heroMugi && com.nuvio.app.mugi.MugiMotion.reduceMotion()) return@LaunchedEffect
        while (true) {
            kotlinx.coroutines.delay(if (heroMugi) 10_000 else 7_000)
            if (!pagerState.isScrollInProgress && pages.isNotEmpty()) pagerState.animateScrollToPage((pagerState.currentPage + 1) % pages.size)
        }
    }
    if (mugiWatch) {
        // MugiVerse Watch: the Spotlight carousel (below the header and Movies | TV, never behind them)
        MugiSpotlightCarousel(pages, purple = false, modifier = modifier)
        return
    }
    // MugiVerse Watch: the picture fades into the ocean map instead of the plain page colour
    val bg = if (mugiWatch) com.nuvio.app.mugi.MugiWatchColors.Ocean else androidx.compose.material3.MaterialTheme.colorScheme.background
    // Modern (owner, Dec 27): the picture is drawn behind the page and the header, with no edges (MugiHeroBackdrop)
    val images = remember(pages) { pages.map { it.image } }
    val behind = if (aetherBleed) Modifier.mugiHeroBackdrop(images) { pagerState.currentPage + pagerState.currentPageOffsetFraction } else Modifier
    Column(modifier.fillMaxWidth().fenrirUnderTopBar(topBarRoom).then(behind)) {
        androidx.compose.foundation.pager.HorizontalPager(
            state = pagerState,
            // MugiVerse Watch: about 20% shorter, so more of Continue Watching shows beneath it
            modifier = Modifier.fillMaxWidth().height((if (aetherBleed) aetherSpotlightHeight() else if (mugiWatch) height * 0.7f else height) + topBarRoom),
            key = { pages.getOrNull(it)?.key ?: "gone-$it" },
        ) { i ->
            val p = pages.getOrNull(i) ?: return@HorizontalPager
            Box(Modifier.fillMaxSize().clickable(onClick = p.onInfo)) {
                if (!aetherBleed) Box(Modifier.fillMaxSize()) {
                if (!p.image.isNullOrBlank()) {
                    AsyncImage(
                        model = p.image, contentDescription = p.title, contentScale = ContentScale.Crop,
                        // keep faces (usually in the upper middle of a backdrop) in the shorter banner
                        alignment = if (mugiWatch) androidx.compose.ui.BiasAlignment(0f, -0.3f) else Alignment.Center,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                // dark at the top (behind the bar) and fading into the page at the bottom
                Box(
                    Modifier.fillMaxSize().background(
                        if (mugiWatch) {
                            // a long, gradual fade into the ocean below
                            androidx.compose.ui.graphics.Brush.verticalGradient(
                                0f to bg.copy(alpha = 0.55f),
                                0.18f to Color.Transparent,
                                0.4f to Color.Transparent,
                                0.62f to bg.copy(alpha = 0.35f),
                                0.8f to bg.copy(alpha = 0.78f),
                                0.93f to bg.copy(alpha = 0.96f),
                                1f to bg,
                            )
                        } else {
                            androidx.compose.ui.graphics.Brush.verticalGradient(
                                0f to bg.copy(alpha = 0.75f),
                                0.22f to Color.Transparent,
                                0.5f to Color.Transparent,
                                0.82f to bg.copy(alpha = 0.85f),
                                1f to bg,
                            )
                        },
                    ),
                )
                }
                if (mugiWatch) {
                    // soft shade behind the words on the left, melting into the picture
                    Box(
                        Modifier.fillMaxSize().background(
                            androidx.compose.ui.graphics.Brush.horizontalGradient(
                                0f to bg.copy(alpha = 0.72f), 0.45f to bg.copy(alpha = 0.25f), 0.7f to Color.Transparent,
                            ),
                        ),
                    )
                }
                Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 18.dp, end = 18.dp, bottom = 14.dp)) {
                    val heroShadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.75f), androidx.compose.ui.geometry.Offset(0f, 2f), 8f)
                    if (!p.tag.isNullOrBlank() && aetherBleed) {
                        Text(
                            heroTag(p.tag), color = Color(0xFFD9C2FF), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = androidx.compose.ui.text.TextStyle(shadow = heroShadow),
                        )
                        Spacer(Modifier.height(3.dp))
                    } else if (!p.tag.isNullOrBlank()) {
                        Text(
                            p.tag, color = HomeOnRed, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp,
                            modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(HomeRed).padding(horizontal = 9.dp, vertical = 3.dp),
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    // Modern: the title is always text with one left edge for every line (a logo image can have its
                    // lines centred inside it: "YOU CAN SEE / EVERYTHING" in 38768)
                    if (aetherBleed) {
                        Text(
                            p.title, color = Color.White, fontSize = 32.sp, lineHeight = 35.sp, fontWeight = FontWeight.ExtraBold,
                            maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Start,
                            style = androidx.compose.ui.text.TextStyle(shadow = heroShadow),
                            modifier = Modifier.fillMaxWidth(0.86f),
                        )
                    } else if (!p.logo.isNullOrBlank()) {
                        AsyncImage(
                            model = p.logo, contentDescription = p.title, contentScale = ContentScale.Fit, alignment = Alignment.CenterStart,
                            modifier = Modifier.fillMaxWidth(0.7f).height(70.dp),
                        )
                    } else {
                        if (mugiWatch) {
                            Text(p.title, color = Color(0xFFFFF0CF), fontSize = 32.sp, lineHeight = 35.sp, fontFamily = com.nuvio.app.mugi.MugiPlayfair, fontWeight = FontWeight.Bold, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth(0.62f))
                        } else {
                            Text(p.title, color = Color.White, fontSize = 30.sp, lineHeight = 33.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    val inlineRating = aetherBleed && p.audio == null
                    if (inlineRating && (!p.meta.isNullOrBlank() || p.rating != null)) {
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            p.rating?.let {
                                Text("★ $it", color = Color(0xFFFFD45E), fontSize = 14.sp, fontWeight = FontWeight.Bold, style = androidx.compose.ui.text.TextStyle(shadow = heroShadow))
                                Spacer(Modifier.width(10.dp))
                            }
                            if (!p.meta.isNullOrBlank()) Text(
                                p.meta, color = Color(0xFFF4F4F7), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = androidx.compose.ui.text.TextStyle(shadow = heroShadow),
                            )
                        }
                    } else if (!p.meta.isNullOrBlank()) {
                        Spacer(Modifier.height(6.dp))
                        if (mugiWatch) {
                            Text(p.meta, color = Color(0xFFF1E4C8), fontSize = 14.sp, fontFamily = com.nuvio.app.mugi.MugiPlayfair, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        } else if (aetherBleed) {
                            Text(
                                p.meta, color = Color(0xFFF4F4F7), fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = androidx.compose.ui.text.TextStyle(shadow = heroShadow),
                            )
                        } else {
                            Text(p.meta, color = Color(0xFFCDCDD7), fontSize = 12.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (!inlineRating && (p.rating != null || p.audio != null)) {
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            p.rating?.let {
                                Text(
                                    "★ $it", color = Color(0xFF141414), fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clip(RoundedCornerShape(5.dp)).background(Gold).padding(horizontal = 7.dp, vertical = 2.dp),
                                )
                                Spacer(Modifier.width(10.dp))
                            }
                            p.audio?.let { Text(it, color = Color(0xFFCDCDD7), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold) }
                        }
                    }
                    Spacer(Modifier.height(if (inlineRating) 10.dp else 14.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (mugiWatch) {
                            com.nuvio.app.mugi.MugiPlayButton(p.onPlay)
                        } else Row(
                            Modifier.height(46.dp).width(if (aetherBleed) 156.dp else 180.dp).clip(RoundedCornerShape(23.dp)).background(Color.White).clickable(onClick = p.onPlay),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(androidx.compose.material.icons.Icons.Rounded.PlayArrow, contentDescription = null, tint = Color(0xFF0C0C10), modifier = Modifier.size(24.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Play", color = Color(0xFF0C0C10), fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                        }
                        if (p.onToggleSave != null) {
                            Spacer(Modifier.width(10.dp))
                            HeroRoundButton(
                                if (p.saved == true) androidx.compose.material.icons.Icons.Rounded.Check else androidx.compose.material.icons.Icons.Rounded.Add,
                                if (p.saved == true) "Remove from My list" else "Add to My list",
                                p.onToggleSave,
                                gold = mugiWatch,
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        HeroRoundButton(androidx.compose.material.icons.Icons.Rounded.Info, "Details", p.onInfo, gold = mugiWatch)
                        if (aetherBleed && pages.size > 1) {
                            // the dots, on the same line as the buttons
                            Spacer(Modifier.weight(1f))
                            pages.indices.forEach { d ->
                                Box(
                                    Modifier.padding(start = 5.dp).size(width = if (d == i) 15.dp else 6.dp, height = 6.dp).clip(CircleShape)
                                        .background(if (d == i) Color.White else Color(0x59FFFFFF)),
                                )
                            }
                        }
                    }
                }
            }
        }
        if (pages.size > 1 && !aetherBleed) {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 2.dp), horizontalArrangement = Arrangement.Center) {
                pages.indices.forEach { i ->
                    val on = i == pagerState.currentPage
                    Box(
                        Modifier.padding(horizontal = if (mugiWatch) 4.dp else 3.dp).size(if (mugiWatch) 9.dp else if (on) 7.dp else 6.dp).clip(CircleShape)
                            .background(if (mugiWatch) (if (on) Color(0xFFE0262E) else Color(0xFF6E7A80)) else if (on) Color.White else Color(0xFF5A5A66)),
                    )
                }
            }
        }
    }
}

/** "#1 TRENDING" and "Popular #1" read the same: "#1 trending", "#1 popular" (unit-tested). */
internal fun heroTag(tag: String): String {
    val m = Regex("^(.*?)\\s*(#\\d+)\\s*(.*)$").find(tag.trim()) ?: return tag
    val words = (m.groupValues[1] + " " + m.groupValues[3]).trim().trimStart('·', ' ').let { w -> if (w.any { it.isLetter() } && w == w.uppercase()) w.lowercase().replaceFirstChar { it.uppercase() } else w }
    return if (words.isBlank()) m.groupValues[2] else m.groupValues[2] + " " + words.replaceFirstChar { it.lowercase() }
}

@Composable
private fun HeroRoundButton(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, onClick: () -> Unit, gold: Boolean = false) {
    if (gold) {
        // MugiVerse: dark round button with a gold ring and a gold symbol
        Box(
            Modifier.size(44.dp).clip(CircleShape)
                .background(androidx.compose.ui.graphics.Brush.radialGradient(listOf(Color(0xFF1B2A30), Color(0xFF0A1418))))
                .border(2.dp, androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFFF6DA92), Color(0xFFB0812F))), CircleShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = description, tint = Color(0xFFF2D592), modifier = Modifier.size(24.dp))
        }
        return
    }
    Box(
        Modifier.size(46.dp).clip(CircleShape).background(Color(0x99282832))
            .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, tint = Color.White, modifier = Modifier.size(22.dp))
    }
}


/**
 * MugiVerse Watch Spotlight: a "Spotlight" parchment heading, then one gold-edged landscape card
 * per featured title. The picture keeps its own 16:9 shape (never cropped or zoomed); the card's
 * footer holds the title, rating · year · runtime, Play and round Add / Info. The next card peeks
 * in at the edge; swipe by hand (it never moves by itself). Same for Movies and TV Shows.
 */
@Composable
fun MugiSpotlightCarousel(pages: List<FenrirHeroPage>, purple: Boolean, modifier: Modifier = Modifier) {
    if (pages.isEmpty()) return
    // Modern (Aether): Anime / Asian Drama use the same full-bleed Spotlight as Movies / TV (owner, Dec 14)
    if (com.nuvio.app.mugi.MugiAether.on && com.nuvio.app.mugi.MugiAppStyle.modern) {
        FenrirBleedHero(pages = pages, height = aetherSpotlightHeight(), topBarRoom = 0.dp, modifier = modifier)
        return
    }
    val currentPages = androidx.compose.runtime.rememberUpdatedState(pages)
    val pagerState = androidx.compose.foundation.pager.rememberPagerState(pageCount = { currentPages.value.size })
    // a new category (Movies / TV, Anime / a drama region): start again from its first title
    val firstKey = pages.first().key
    androidx.compose.runtime.LaunchedEffect(firstKey) { if (pagerState.currentPage != 0) pagerState.scrollToPage(0) }

    // Autoplay: every 8 s, only while Home is on screen and the app is in front, and never while you
    // scroll the page, drag or press the cards, or with reduced motion / the setting off. One timer
    // that restarts on each change, so nothing runs in the background.
    val motion by com.nuvio.app.mugi.MugiMotion.settings.collectAsStateWithLifecycle()
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val resumed by lifecycle.currentStateAsState()
    val active = resumed.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) && com.nuvio.app.readmode.SpotlightGate.homeShowing.value
    val dragged by pagerState.interactionSource.collectIsDraggedAsState()
    val pressed by pagerState.interactionSource.collectIsPressedAsState()
    val autoplay = motion.spotlightAutoplay && !com.nuvio.app.mugi.MugiMotion.reduceMotion()
    androidx.compose.runtime.LaunchedEffect(autoplay, active, dragged, pressed, pagerState.isScrollInProgress, pagerState.currentPage, pages.size) {
        if (!autoplay || !active || dragged || pressed || pagerState.isScrollInProgress || pages.size < 2) return@LaunchedEffect
        var waited = 0L
        while (waited < 8_000L) {
            kotlinx.coroutines.delay(250)
            // the page is being scrolled: start the 8 seconds again
            waited = if (com.nuvio.app.mugi.MugiScrollGuard.recentlyScrolled) 0L else waited + 250
        }
        val next = (pagerState.currentPage + 1) % pages.size
        // back to the first card: jump (don't sweep past every card in between)
        if (next == 0 && pages.size > 2) pagerState.scrollToPage(0)
        else pagerState.animateScrollToPage(next, animationSpec = androidx.compose.animation.core.tween(350))
    }
    // fetch the next card's picture ahead of time, so it's there when the card slides in
    val context = coil3.compose.LocalPlatformContext.current
    val nextImage = pages.getOrNull((pagerState.currentPage + 1) % pages.size)?.image
    androidx.compose.runtime.LaunchedEffect(nextImage) {
        if (!nextImage.isNullOrBlank()) runCatching {
            coil3.SingletonImageLoader.get(context).enqueue(coil3.request.ImageRequest.Builder(context).data(nextImage).build())
        }
    }
    MugiSpotlight(pages, pagerState, modifier, purple)
}

/** Whether a Home with a Spotlight is the screen showing (the tabs set this). */
object SpotlightGate {
    val homeShowing = androidx.compose.runtime.mutableStateOf(true)
}

/**
 * Full-bleed Spotlight height (Modern): on the Fold cover screen the Spotlight, Continue Watching and the start of
 * the Featured shelf share the room between the header and the dock (owner, Dec 14). Starting split: 52% of that
 * room, 260–420 dp. TO VERIFY on the emulator against 38713.mp4 @ 1:06 and PDF p.3/p.5.
 */
@Composable
internal fun aetherSpotlightHeight(): Dp {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val winH = with(density) { androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.height.toDp() }
    val headerRoom = with(density) { com.nuvio.app.readmode.MugiHeaderScroll.listRoomPx.toDp() }
    val dock = com.nuvio.app.mugi.MugiBarSpace.height.value.takeIf { it > 0.dp } ?: 100.dp
    return ((winH - headerRoom - dock) * 0.52f).coerceIn(260.dp, 420.dp)
}

/** Tallest Spotlight artwork that keeps its footer (title, rating, Play / Add / Info) above the dock at rest. */
internal fun spotlightImageMax(window: Dp, headerRoom: Dp, dock: Dp): Dp =
    (window - headerRoom - dock - 36.dp - 84.dp - 8.dp).coerceAtLeast(110.dp)

@Composable
private fun MugiSpotlight(pages: List<FenrirHeroPage>, pagerState: androidx.compose.foundation.pager.PagerState, modifier: Modifier, purple: Boolean) {
    // Modern: graphite card, thin border, the world's accent; Voyage: the gold-framed card
    val modern = com.nuvio.app.mugi.MugiAppStyle.modern
    val accent = if (purple) com.nuvio.app.mugi.MugiMode.ANI_DRAMA.accent else com.nuvio.app.mugi.MugiMode.WATCH.accent
    val goldEdge = if (modern) androidx.compose.ui.graphics.SolidColor(com.nuvio.app.mugi.MugiModern.Border)
        else androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFFF6DA92), Color(0xFFC99A45), Color(0xFF8A6526)))
    val serif = if (modern) null else com.nuvio.app.mugi.MugiPlayfair
    val cream = if (modern) com.nuvio.app.mugi.MugiModern.Text else Color(0xFFFFF0CF)
    val cardShape = RoundedCornerShape(16.dp)
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.fillMaxWidth()) {
        // phones: one card the same width as the header and rows (8 dp each side, no peeking);
        // tablets / unfolded: wider room, more cards show
        val wide = maxWidth >= 600.dp
        // wide: whole cards only (2 across, 3 on big tablets), so every swipe lands evenly with no
        // half card cut off at the edge
        val across = if (maxWidth >= 1100.dp) 3 else 2
        // phones: the card lines up with the page edges like the rows below (approved fix)
        val side = if (wide) 16.dp else 8.dp
        val cardW = if (wide) (maxWidth - 32.dp - 12.dp * (across - 1)) / across else maxWidth - side * 2
        // Fold cover rule (owner, Dec 14): at the top of all four Cinema tabs, with the full header open, the
        // Spotlight title, rating and Play / Add / Info sit above the dock. The artwork gives up height on short
        // windows: room = window − header list room − dock − tab (≈36 dp) − footer (≈84 dp, two-line title) − 8 dp.
        val density = androidx.compose.ui.platform.LocalDensity.current
        val winH = with(density) { androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.height.toDp() }
        val headerRoom = with(density) { com.nuvio.app.readmode.MugiHeaderScroll.listRoomPx.toDp() }
        val dockRoom = com.nuvio.app.mugi.MugiBarSpace.height.value.takeIf { it > 0.dp } ?: 100.dp
        val imageMax = if (modern && headerRoom > 0.dp) spotlightImageMax(winH, headerRoom, dockRoom) else androidx.compose.ui.unit.Dp.Infinity
        val imageH = minOf(cardW / (if (wide) 16f / 9f else if (modern) 1.85f else 2f), imageMax)
        Column(Modifier.fillMaxWidth()) {
            com.nuvio.app.mugi.MugiParchmentTab("Spotlight", Modifier.padding(start = if (modern) 16.dp else 10.dp, bottom = 8.dp))
            androidx.compose.foundation.pager.HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxWidth(),
                pageSize = androidx.compose.foundation.pager.PageSize.Fixed(cardW),
                pageSpacing = if (wide) 12.dp else side * 2,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(start = side, end = side),
                verticalAlignment = Alignment.Top,
                key = { pages.getOrNull(it)?.key ?: "gone-$it" },
            ) { i ->
                val p = pages.getOrNull(i) ?: return@HorizontalPager
                val type = p.key.substringBefore(':')
                val id = p.key.substringAfter(':')
                // a word-free backdrop when TMDB has one, so the title isn't on the picture and in the footer
                val textless by androidx.compose.runtime.produceState<String?>(null, p.key) {
                    if (p.textlessLookup) value = runCatching { com.nuvio.app.features.tmdb.TmdbService.textlessBackdrop(id, type) }.getOrNull()
                }
                val image = textless ?: p.image
                Column(
                    Modifier
                        .width(cardW)
                        .clip(cardShape)
                        .background(if (modern) com.nuvio.app.mugi.MugiModern.Surface else if (purple) Color(0xFF140A1E) else Color(0xFF0A1418))
                        .border(if (modern) 1.dp else 2.dp, goldEdge, cardShape)
                        .padding(if (modern) 0.dp else 2.dp),
                ) {
                    // the artwork at its own 16:9 shape
                    Box(
                        Modifier
                            .fillMaxWidth()
                            // a little shorter than 16:9 on phones so the card sits in line with the page
                            // Modern phones: 1.85 so a 16:9 backdrop fills edge to edge with little cropping
                            // (capped on short windows so the footer clears the dock, see imageMax)
                            .height(imageH)
                            .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
                            .background(Color(0xFF06121A))
                            .clickable(onClickLabel = "Details for ${p.title}", onClick = p.onInfo),
                    ) {
                        if (!image.isNullOrBlank()) {
                            AsyncImage(
                                model = image, contentDescription = p.title,
                                // a very wide banner fills the card from its middle; everything else is shown whole
                                // Modern: always fill the card (no side bars); Voyage keeps the whole picture
                                contentScale = if (modern || (p.fill && textless == null)) ContentScale.Crop else ContentScale.Fit,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        if (!p.tag.isNullOrBlank()) {
                            Text(
                                p.tag, color = if (modern) com.nuvio.app.mugi.mugiOnFill(accent) else Color(0xFFFFF0CF), fontSize = 13.sp, fontWeight = FontWeight.Bold,
                                fontFamily = serif, fontStyle = if (modern) null else androidx.compose.ui.text.font.FontStyle.Italic,
                                maxLines = 1,
                                modifier = Modifier.align(Alignment.TopStart).padding(10.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (modern) androidx.compose.ui.graphics.SolidColor(accent) else androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFFB3161F), Color(0xFF7A0D14))))
                                    .border(1.dp, goldEdge, RoundedCornerShape(12.dp))
                                    .padding(horizontal = 10.dp, vertical = 3.dp),
                            )
                        }
                    }
                    // gold seam between picture and footer
                    if (!modern) Box(Modifier.fillMaxWidth().height(1.5.dp).background(goldEdge))
                    // footer: title and details on the left, Play / Add / Info on the right
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(
                                if (modern) androidx.compose.ui.graphics.SolidColor(com.nuvio.app.mugi.MugiModern.Surface)
                                else if (purple) androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFF34182A), Color(0xFF190A16)))
                                else androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFF3A1A12), Color(0xFF1C0C08))),
                            )
                            .padding(start = 12.dp, end = 10.dp, top = 8.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                p.title, color = cream, fontSize = 18.sp, lineHeight = 21.sp,
                                fontFamily = serif, fontWeight = FontWeight.Bold,
                                maxLines = 2, overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(3.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                p.rating?.let {
                                    Text(
                                        "★ $it", color = Color(0xFFF7EBD2), fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                                        modifier = Modifier.clip(RoundedCornerShape(50)).border(1.dp, goldEdge, RoundedCornerShape(50))
                                            .padding(horizontal = 7.dp, vertical = 1.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                }
                                if (!p.meta.isNullOrBlank()) {
                                    Text(
                                        p.meta.split(" • ", " · ").filter { it.isNotBlank() }.joinToString("  |  "),
                                        color = if (modern) com.nuvio.app.mugi.MugiModern.Muted else Color(0xFFF1E4C8), fontSize = 12.sp, fontFamily = serif,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        if (!modern) Box(Modifier.padding(horizontal = 8.dp).width(1.dp).height(36.dp).background(Color(0x80D4AF65))) else Spacer(Modifier.width(8.dp))
                        // Play: red pill with a gold rim
                        Row(
                            Modifier
                                .height(38.dp)
                                .clip(RoundedCornerShape(50))
                                .background(
                                    if (modern) androidx.compose.ui.graphics.SolidColor(accent)
                                    else if (purple) androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFFA24BEA), Color(0xFF5E159E)))
                                    else androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFFE0262E), Color(0xFF9E1219))),
                                )
                                .then(if (modern) Modifier else Modifier.border(1.5.dp, goldEdge, RoundedCornerShape(50)))
                                .clickable(onClickLabel = "Play ${p.title}", onClick = p.onPlay)
                                .padding(horizontal = if (wide) 18.dp else 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(androidx.compose.material.icons.Icons.Rounded.PlayArrow, contentDescription = null, tint = if (modern) com.nuvio.app.mugi.mugiOnFill(accent) else Color.White, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(3.dp))
                            Text("Play", color = if (modern) com.nuvio.app.mugi.mugiOnFill(accent) else Color.White, fontSize = 15.sp, fontFamily = serif, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                        if (p.onToggleSave != null) {
                            Spacer(Modifier.width(6.dp))
                            SpotlightRoundButton(
                                if (p.saved == true) androidx.compose.material.icons.Icons.Rounded.Check else androidx.compose.material.icons.Icons.Rounded.Add,
                                if (p.saved == true) "Remove from My list" else "Add to My list",
                                p.onToggleSave,
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        SpotlightRoundButton(androidx.compose.material.icons.Icons.Rounded.Info, "Details", p.onInfo)
                    }
                }
            }
            if (pages.size > 1) {
                Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 2.dp), horizontalArrangement = Arrangement.Center) {
                    pages.indices.forEach { i ->
                        val on = i == pagerState.currentPage
                        Box(
                            Modifier.padding(horizontal = 4.dp).size(9.dp).clip(CircleShape)
                                .background(if (on) (if (modern) accent else Color(0xFFF2B33D)) else Color(0xFF55606A)),
                        )
                    }
                }
            }
        }
    }
}

/** A small dark round button with a gold ring, for the Spotlight footer. */
@Composable
private fun SpotlightRoundButton(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, onClick: () -> Unit) {
    if (com.nuvio.app.mugi.MugiAppStyle.modern) {
        Box(
            Modifier.size(40.dp).clip(CircleShape)
                .border(1.5.dp, com.nuvio.app.mugi.MugiModern.Text.copy(alpha = 0.7f), CircleShape)
                .clickable(onClickLabel = description, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, contentDescription = description, tint = com.nuvio.app.mugi.MugiModern.Text, modifier = Modifier.size(20.dp)) }
        return
    }
    Box(
        Modifier.size(36.dp).clip(CircleShape)
            .background(Color(0xFF1A0B07))
            .border(1.5.dp, androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFFF6DA92), Color(0xFFB0812F))), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, tint = Color(0xFFF2D592), modifier = Modifier.size(20.dp))
    }
}
