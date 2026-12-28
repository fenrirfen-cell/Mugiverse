package com.nuvio.app.voyage

import com.nuvio.app.mugi.mugiPage
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.draw.clip
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.mugi_logo_modern
import nuvio.composeapp.generated.resources.island_anime
import nuvio.composeapp.generated.resources.island_kdrama
import nuvio.composeapp.generated.resources.island_manga
import nuvio.composeapp.generated.resources.island_movies
import nuvio.composeapp.generated.resources.island_novels
import nuvio.composeapp.generated.resources.island_tv
import nuvio.composeapp.generated.resources.mugi_compass
import nuvio.composeapp.generated.resources.map_ocean_sunset
import nuvio.composeapp.generated.resources.sailing_ship_small
import nuvio.composeapp.generated.resources.parchment_banner
import nuvio.composeapp.generated.resources.recap_ribbon
import nuvio.composeapp.generated.resources.sailing_ship
import nuvio.composeapp.generated.resources.voyage_map_read
import nuvio.composeapp.generated.resources.voyage_map_watch
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import kotlin.math.roundToInt

private val MapGold = Color(0xFFE1B65E)
private val MapInk = Color(0xFF35200D)

/** The two islands of a mode's map and how much of your voyage each holds. */
data class VoyageMapIsland(val name: String, val art: DrawableResource, val count: Long, val unit: String)

/**
 * Grand Line Map: your voyage in the mode you came from, drawn on that mode's ocean. Two islands
 * (Movies / TV Shows, Anime / Drama, Manga / Novels) joined by a dotted gold route; the ship sits
 * on the route nearer the island you've spent more of your voyage on. Watch, Ani-Drama and Read
 * are counted separately and only from what's on this phone.
 */
@Composable
internal fun VoyageMapScreen(onBack: () -> Unit, bottom: Dp) {
    val mode = remember {
        when {
            VoyageNav.fromRead -> VoyageMode.READ
            com.nuvio.app.mugi.MugiAniMode.on.value -> VoyageMode.ANI_DRAMA
            else -> VoyageMode.WATCH
        }
    }
    val inputs = rememberInputs()
    val showReading = LocalShowReading.current
    // Ani-Drama: which watched shows are K-, C- or J-dramas (looked up once each, kept on the phone)
    val dramaIds = rememberDramaIds(inputs)
    val islands = remember(inputs, mode, dramaIds) {
        when (mode) {
            VoyageMode.READ -> {
                val books = inputs.read?.books.orEmpty().filter { !VoyageBridge.isPrivateBook(it.mangaId) }.associateBy { it.mangaId }
                val read = inputs.read?.history.orEmpty().filter { it.chapterRead && it.mangaId in books }
                val novels = read.count { books[it.mangaId]?.isNovel == true }.toLong()
                listOf(
                    VoyageMapIsland("Manga Island", Res.drawable.island_manga, read.size - novels, "chapters"),
                    VoyageMapIsland("Novels Island", Res.drawable.island_novels, novels, "chapters"),
                )
            }
            VoyageMode.ANI_DRAMA -> if (com.nuvio.app.mugi.MugiAppStyle.modern) {
                // r734 p.3: separate Anime and Asian Drama episode counts (same rules as Captain's Log), all time
                fun ep(w: com.nuvio.app.features.watched.WatchedItem) = !w.type.equals("movie", true) && (w.season != null && w.episode != null || !w.videoId.isNullOrBlank())
                val eps = inputs.watched.filter { ep(it) }
                val anime = eps.count { logCategoryOf(it.id, it.type, true, dramaIds) == LogCategory.ANIME }.toLong()
                val drama = eps.count { logCategoryOf(it.id, it.type, true, dramaIds) == LogCategory.DRAMA }.toLong()
                listOf(
                    VoyageMapIsland("Anime Island", Res.drawable.island_anime, anime, if (anime == 1L) "episode" else "episodes"),
                    VoyageMapIsland("Asian Drama Island", Res.drawable.island_kdrama, drama, if (drama == 1L) "episode" else "episodes"),
                )
            } else {
                val anime = inputs.watched.count { voyageModeForWatch(it.id, it.type) == VoyageMode.ANI_DRAMA }.toLong()
                val drama = inputs.watched.count { it.id in dramaIds }.toLong()
                listOf(
                    VoyageMapIsland("Anime Island", Res.drawable.island_anime, anime, "watched"),
                    VoyageMapIsland("Drama Island", Res.drawable.island_kdrama, drama, "watched"),
                )
            }
            else -> {
                val watch = inputs.watched.filter { voyageModeForWatch(it.id, it.type) == VoyageMode.WATCH && it.id !in dramaIds }
                val movies = watch.count { it.type.equals("movie", true) }.toLong()
                listOf(
                    VoyageMapIsland("Movies Island", Res.drawable.island_movies, movies, "films"),
                    VoyageMapIsland("TV Shows Island", Res.drawable.island_tv, (watch.size - movies), "episodes"),
                )
            }
        }
    }
    val total = islands.sumOf { it.count }
    // 0 = at the first island, 1 = at the second; the middle when nothing is logged yet
    val target = if (total == 0L) 0.5f else (0.18f + 0.64f * islands[1].count.toFloat() / total.toFloat())
    val reduce = com.nuvio.app.mugi.MugiMotion.reduceMotion()
    var picked by remember { mutableStateOf<VoyageMapIsland?>(null) }
    val title = if (com.nuvio.app.mugi.MugiAppStyle.modern) "Voyage Map" else if (mode == VoyageMode.READ) "Reading Voyage" else "Grand Line Map"
    val subtitle = when (mode) { VoyageMode.READ -> "Your Reading Expedition"; VoyageMode.ANI_DRAMA -> "Your Ani-Drama Voyage"; else -> "Your Watching Voyage" }

    if (com.nuvio.app.mugi.MugiAppStyle.modern) {
        // Modern: no pirate islands or ocean; the same dark orbit style as Log Pose and Voyage Recap
        ModernVoyageMap(mode, islands, subtitle, onBack, bottom, hidden = mode == VoyageMode.READ && !showReading)
        return
    }
    Box(Modifier.fillMaxSize().background(Color(0xFF0B2442))) {
        // sunset sky over a deep navy ocean, full screen
        Image(painterResource(Res.drawable.map_ocean_sunset), null, contentScale = ContentScale.Crop, alignment = Alignment.TopCenter, modifier = Modifier.matchParentSize())
        Box(
            Modifier.matchParentSize().background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    0f to Color.Transparent, 0.17f to Color.Transparent, 0.24f to Color(0x8810264A), 1f to Color(0xAA0C1E3C),
                ),
            ),
        )
        if (mode == VoyageMode.READ && !showReading) {
            Column(Modifier.fillMaxSize()) {
                MapHeader(title, subtitle, onBack)
                VoyageEmpty("Reading is private", "Unlock Read to see your reading voyage.")
            }
            return@Box
        }
        val routeColor = when (mode) {
            VoyageMode.ANI_DRAMA -> Color(0xFFB98CFF)
            VoyageMode.READ -> Color(0xFFF0B35A)
            else -> MapGold
        }
        // The ship shows your real voyage: it rests where your activity leans (nearer the island you've
        // spent more of it on) and only moves when that changes or you tap an island. No idle animation.
        val shipPos = remember(mode) { androidx.compose.animation.core.Animatable(target.coerceIn(0f, 1f)) }
        var heading by remember(mode) { mutableStateOf(1f) }
        var sendTo by remember(mode, islands[0].count, islands[1].count) { mutableStateOf<Int?>(null) }
        val destination = when (sendTo) {
            0 -> 0f
            1 -> 1f
            else -> target.coerceIn(0f, 1f)
        }
        LaunchedEffect(destination, reduce) {
            val distance = kotlin.math.abs(destination - shipPos.value)
            if (reduce || distance < 0.001f) {
                shipPos.snapTo(destination)
                return@LaunchedEffect
            }
            heading = if (destination > shipPos.value) 1f else -1f
            shipPos.animateTo(destination, tween(durationMillis = 1400, easing = androidx.compose.animation.core.FastOutSlowInEasing))
        }
        Column(Modifier.fillMaxSize().padding(bottom = bottom)) {
            MapHeader(title, subtitle, onBack)
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                val mapDensity = androidx.compose.ui.platform.LocalDensity.current
                var measuredLabelH by remember { mutableStateOf(0.dp) }
                val w = maxWidth
                val h = maxHeight
                // big islands: first upper left, second lower right (about 40% of the width each)
                val islandW = minOf(w * 0.44f, h * 0.36f, 300.dp)
                val islandH = islandW * (380f / 420f)
                val aTop = h * 0.10f
                val bTop = h * 0.50f
                val aLeft = w * 0.04f
                val bLeft = w - islandW - w * 0.03f
                // route from the first island's dock (lower right of it) to the second's (lower left)
                val start = Offset(((aLeft + islandW * 0.78f) / w), ((aTop + islandH * 0.86f) / h))
                val end = Offset(((bLeft + islandW * 0.14f) / w), ((bTop + islandH * 0.84f) / h))
                val c1 = Offset(start.x + 0.02f, start.y + 0.22f)
                val c2 = Offset(end.x - 0.16f, end.y - 0.22f)
                fun point(t: Float): Offset {
                    val u = 1 - t
                    return Offset(
                        u * u * u * start.x + 3 * u * u * t * c1.x + 3 * u * t * t * c2.x + t * t * t * end.x,
                        u * u * u * start.y + 3 * u * u * t * c1.y + 3 * u * t * t * c2.y + t * t * t * end.y,
                    )
                }
                Canvas(Modifier.matchParentSize()) {
                    // fine dashed route with glowing points at the docks and halfway
                    val path = androidx.compose.ui.graphics.Path()
                    var t = 0f
                    val p0 = point(0f)
                    path.moveTo(p0.x * size.width, p0.y * size.height)
                    while (t <= 1f) {
                        val p = point(t)
                        path.lineTo(p.x * size.width, p.y * size.height)
                        t += 0.01f
                    }
                    drawPath(
                        path, routeColor,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(
                            width = 2.dp.toPx(),
                            pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 5.dp.toPx())),
                        ),
                    )
                    listOf(0f, 0.5f, 1f).forEach { k ->
                        val p = point(k)
                        val c = Offset(p.x * size.width, p.y * size.height)
                        drawCircle(routeColor.copy(alpha = 0.35f), radius = 7.dp.toPx(), center = c)
                        drawCircle(routeColor, radius = 4.dp.toPx(), center = c)
                        drawCircle(Color.White.copy(alpha = 0.8f), radius = 1.8.dp.toPx(), center = c)
                    }
                }
                listOf(Triple(aLeft, aTop, islands[0]), Triple(bLeft, bTop, islands[1])).forEachIndexed { idx, (x, y, island) ->
                    Column(
                        Modifier
                            .offset(x = x, y = y)
                            .width(islandW)
                            .clickable(onClickLabel = island.name) { picked = if (picked == island) null else island; sendTo = idx }
                            .semantics { contentDescription = "${island.name}, ${island.count} ${island.unit}" },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box {
                            Image(painterResource(island.art), null, contentScale = ContentScale.Fit, modifier = Modifier.width(islandW).height(islandH))
                            // Modern: a small location marker on each island (the picked one in the world's colour)
                            if (com.nuvio.app.mugi.MugiAppStyle.modern) androidx.compose.material3.Icon(
                                androidx.compose.material.icons.Icons.Rounded.Place, contentDescription = null,
                                tint = if (picked == island) routeColor else Color(0xFFF1CF7E),
                                modifier = Modifier.align(Alignment.TopCenter).offset(y = (-6).dp).size(30.dp),
                            )
                        }
                        Box(Modifier.onSizeChanged { measuredLabelH = maxOf(measuredLabelH, with(mapDensity) { it.height.toDp() }) }) {
                            MapLabel(island.name, if (picked == island) "${island.count} ${island.unit}" else null)
                        }
                    }
                }
                // compass rose, lower left (Voyage only)
                if (!com.nuvio.app.mugi.MugiAppStyle.modern) Image(
                    painterResource(Res.drawable.mugi_compass), null, contentScale = ContentScale.Fit,
                    modifier = Modifier.offset(x = w * 0.06f, y = h * 0.78f).size(minOf(w * 0.2f, 96.dp)).graphicsLayer { alpha = 0.9f },
                )
                // the ship, gently rocking as it sails the route
                // Responsive ship: its hull (waterline) sits on the route; the whole ship plus a margin
                // must be in open water, so it only sails the longest continuous clear stretch.
                val shipW = minOf(w * 0.14f, h * 0.16f, 84.dp)
                val shipH = shipW
                // the hull meets the water at ~90% of the artwork's height (96 × 92 px, no transparent margin)
                val waterline = 0.9f
                val clearance = 8.dp
                val labelH = maxOf(measuredLabelH, 40.dp) + 6.dp
                fun isSafeWater(t: Float): Boolean {
                    val p = point(t.coerceIn(0f, 1f))
                    val left = w * p.x - shipW / 2 - clearance
                    val right = left + shipW + clearance * 2
                    val top = h * p.y - shipH * waterline - clearance
                    val bottom = top + shipH + clearance * 2
                    fun overlapsIsland(x: Dp, y: Dp): Boolean =
                        right > x && left < x + islandW && bottom > y && top < y + islandH + labelH
                    return left >= 0.dp && right <= w && top >= 0.dp && bottom <= h &&
                        !overlapsIsland(aLeft, aTop) && !overlapsIsland(bLeft, bTop)
                }
                // the longest CONTINUOUS safe section of the route (not just its two ends)
                val safeRange = remember(w, h, islandW, shipW, labelH) {
                    val samples = 1000
                    var runStart = -1
                    var bestStart = -1
                    var bestEnd = -1
                    for (i in 0..samples) {
                        if (isSafeWater(i.toFloat() / samples)) {
                            if (runStart == -1) runStart = i
                            if (bestStart == -1 || i - runStart > bestEnd - bestStart) {
                                bestStart = runStart
                                bestEnd = i
                            }
                        } else {
                            runStart = -1
                        }
                    }
                    if (bestStart >= 0) (bestStart.toFloat() / samples) to (bestEnd.toFloat() / samples) else null
                }
                safeRange?.let { (start, end) ->
                    val along = start + (end - start) * shipPos.value.coerceIn(0f, 1f)
                    val sp = point(along)
                    val next = point((along + 0.01f * heading).coerceIn(0f, 1f))
                    val facingRight = if (kotlin.math.abs(next.x - sp.x) < 0.0005f) heading > 0f else next.x > sp.x
                    Image(
                        painter = painterResource(Res.drawable.sailing_ship_small),
                        contentDescription = "Your ship",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .offset(x = w * sp.x - shipW / 2, y = h * sp.y - shipH * waterline)
                            .size(shipW, shipH)
                            .graphicsLayer {
                                scaleX = if (facingRight) 1f else -1f
                                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, waterline)
                            },
                    )
                }
            }
            if (com.nuvio.app.mugi.MugiAppStyle.modern) {
                val shown = picked ?: islands.maxByOrNull { it.count } ?: islands[0]
                ModernIslandCard(shown, routeColor, if (mode == VoyageMode.READ) "View your reading activity" else "View your watch activity") {
                    VoyageNav.open(VoyageScreen.RECAP)
                }
            } else
            // the two island cards on a gold-edged glass panel
            Box(
                Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(22.dp))
                    .background(Color(0xCC0A1A30))
                    .border(1.4.dp, androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFFF1CF7E), Color(0xFF8A6526))), androidx.compose.foundation.shape.RoundedCornerShape(22.dp))
                    .padding(10.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    islands.forEachIndexed { idx, island ->
                        IslandCard(island, picked == island, routeColor, Modifier.weight(1f)) {
                            picked = island; sendTo = idx
                        }
                    }
                }
            }
        }
    }
}

/** The map's title bar: dark glass with a gold edge, back arrow, title and subtitle centred. */
@Composable
private fun MapHeader(title: String, subtitle: String, onBack: () -> Unit) {
    if (com.nuvio.app.mugi.MugiAppStyle.modern) {
        // Modern: a clean title and back button over the artwork
        Row(
            Modifier.fillMaxWidth().windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.statusBars).padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(48.dp).clip(androidx.compose.foundation.shape.CircleShape).clickable(onClickLabel = "Back", onClick = onBack), contentAlignment = Alignment.Center) {
                Text("←", color = Color.White, fontSize = 26.sp)
            }
            Column {
                Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 28.sp, maxLines = 1)
                Text(subtitle, color = Color(0xFFE6E8EE), fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, fontSize = 16.sp, maxLines = 1)
            }
        }
        return
    }
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.statusBars)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .clip(shape)
            .background(Color(0xCC0B0D16))
            .border(1.4.dp, androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFFF1CF7E), Color(0xFF8A6526))), shape)
            .heightIn(min = 74.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(Modifier.align(Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(52.dp).clip(androidx.compose.foundation.shape.CircleShape).clickable(onClickLabel = "Back", onClick = onBack), contentAlignment = Alignment.Center) {
                Text("←", color = Color(0xFFF4E5C7), fontSize = 26.sp)
            }
            Box(Modifier.width(1.dp).height(40.dp).background(Color(0x66E1B65E)))
        }
        Column(Modifier.padding(horizontal = 60.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("〜  $title  〜", color = Color(0xFFF2D592), fontFamily = VoyageSerif, fontWeight = FontWeight.Bold, fontSize = 28.sp, maxLines = 1)
            Text(subtitle, color = Color(0xFFE8D9BD), fontFamily = VoyageSerif, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, fontSize = 15.sp, maxLines = 1)
        }
    }
}

@Composable
private fun IslandCard(island: VoyageMapIsland, active: Boolean, accent: Color, modifier: Modifier, onClick: () -> Unit) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)
    Row(
        modifier
            .heightIn(min = 72.dp)
            .clip(shape)
            .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xE6182A44), Color(0xE60C1828))))
            .border(if (active) 2.dp else 1.dp, androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFFF1CF7E), Color(0x998A6526))), shape)
            .clickable(onClickLabel = "Sail to ${island.name}", onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(painterResource(island.art), null, contentScale = ContentScale.Fit, modifier = Modifier.size(44.dp))
        Spacer(Modifier.width(6.dp))
        Column(Modifier.weight(1f)) {
            Text(island.name, color = Color(0xFFF2D592), fontFamily = VoyageSerif, fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 18.sp, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text(if (active) "${island.count} ${island.unit}" else "View voyage", color = Color(0xFFE2D3B5), fontFamily = VoyageSerif, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, fontSize = 13.sp, maxLines = 1)
        }
        Text("›", color = Color(0xFFF1CF7E), fontSize = 26.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun MapLabel(name: String, detail: String?) {
    if (com.nuvio.app.mugi.MugiAppStyle.modern) {
        val shape = androidx.compose.foundation.shape.RoundedCornerShape(50)
        Column(
            Modifier.offset(y = (-10).dp).clip(shape).background(Color(0xE6111318)).border(1.dp, Color(0xFFF1CF7E).copy(alpha = 0.8f), shape)
                .padding(horizontal = 14.dp, vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, textAlign = TextAlign.Center, maxLines = 1)
            detail?.let { Text(it, color = Color(0xFFB9BEC9), fontSize = 11.sp) }
        }
        return
    }
    Box(Modifier.wrapContentSize().offset(y = (-14).dp), contentAlignment = Alignment.Center) {
        Image(painterResource(Res.drawable.parchment_banner), null, contentScale = ContentScale.FillBounds, modifier = Modifier.matchParentSize())
        Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(name, color = MapInk, fontFamily = VoyageSerif, fontWeight = FontWeight.Bold, fontSize = 13.sp, textAlign = TextAlign.Center)
            detail?.let { Text(it, color = MapInk.copy(alpha = 0.8f), fontSize = 11.sp) }
        }
    }
}


/** Modern Voyage Map: the selected island's card with View activity (Phase 2 picture 2, middle). */
@Composable
private fun ModernIslandCard(island: VoyageMapIsland, accent: Color, line: String, onView: () -> Unit) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp)
    Row(
        Modifier.fillMaxWidth().widthIn(max = 640.dp).padding(horizontal = 12.dp, vertical = 10.dp)
            .clip(shape).background(Color(0xE6111318)).border(1.5.dp, accent, shape).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(painterResource(island.art), null, contentScale = ContentScale.Fit, modifier = Modifier.size(64.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp)))
        Spacer(Modifier.width(10.dp))
        Box(Modifier.width(1.dp).height(44.dp).background(Color(0xFF3E2C60)))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(island.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp, maxLines = 1)
            Text("${island.count} ${island.unit} · $line", color = Color(0xFFB9BEC9), fontSize = 13.sp, maxLines = 2)
        }
        Box(
            Modifier.heightIn(min = 44.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(22.dp)).background(Color(0xFFFFBE32))
                .clickable(onClickLabel = "View activity", onClick = onView).padding(horizontal = 14.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) { Text("View activity ›", color = Color(0xFF0F0A1A), fontWeight = FontWeight.Bold, fontSize = 14.sp) }
    }
}


/** Modern Voyage Map: two "worlds" on one orbit, each card showing its real share of your voyage. */
@Composable
private fun ModernVoyageMap(mode: VoyageMode, islands: List<VoyageMapIsland>, subtitle: String, onBack: () -> Unit, bottom: Dp, hidden: Boolean) {
    val accent = when (mode) {
        VoyageMode.ANI_DRAMA -> Color(0xFF9345DB)
        VoyageMode.READ -> Color(0xFFC9A7FF)
        else -> Color(0xFFE91D42)
    }
    val bg = com.nuvio.app.mugi.MugiModern.Background
    Box(Modifier.fillMaxSize().mugiPage(bg)) {
        // static orbit lines in the world's colour (no idle animation)
        Canvas(Modifier.matchParentSize()) {
            val w = size.width; val h = size.height
            drawOval(accent.copy(alpha = 0.22f), topLeft = Offset(-w * 0.25f, h * 0.18f), size = androidx.compose.ui.geometry.Size(w * 1.5f, h * 0.42f), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f))
            drawOval(accent.copy(alpha = 0.12f), topLeft = Offset(-w * 0.1f, h * 0.24f), size = androidx.compose.ui.geometry.Size(w * 1.2f, h * 0.30f), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5f))
            drawCircle(accent.copy(alpha = 0.9f), radius = 6f, center = Offset(w * 0.12f, h * 0.36f))
            drawCircle(accent.copy(alpha = 0.7f), radius = 5f, center = Offset(w * 0.9f, h * 0.30f))
        }
        Column(
            Modifier.fillMaxSize().windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.statusBars).padding(bottom = bottom).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                Box(
                    Modifier.padding(start = 8.dp).size(48.dp).clip(androidx.compose.foundation.shape.CircleShape)
                        .clickable(onClickLabel = "Back", onClick = onBack).align(Alignment.CenterStart),
                    contentAlignment = Alignment.Center,
                ) {
                    androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = com.nuvio.app.mugi.MugiModern.Text)
                }
                Image(
                    painterResource(Res.drawable.mugi_logo_modern), "MugiVerse",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.align(Alignment.Center).height(28.dp).aspectRatio(995f / 246f),
                )
            }
            Text("Voyage Map", color = com.nuvio.app.mugi.MugiModern.Text, fontWeight = FontWeight.Bold, fontSize = 32.sp, modifier = Modifier.padding(top = 4.dp))
            Text(subtitle, color = com.nuvio.app.mugi.MugiModern.Muted, fontSize = 16.sp, modifier = Modifier.padding(top = 4.dp))
            Spacer(Modifier.height(28.dp))
            if (hidden) {
                VoyageEmpty("Reading is private", "Unlock Read to see your reading voyage.")
                return@Column
            }
            val total = islands.sumOf { it.count }
            val sameUnit = islands.map { it.unit.removeSuffix("s") }.distinct().size == 1
            // r734 p.3: the percentages are a share of viewing in this view, all time; say so and show the denominator
            Text(
                when {
                    mode == VoyageMode.READ -> "Share of chapters read · all time"
                    sameUnit -> "Share of viewing · all time"
                    else -> "Share of items watched · all time"
                },
                color = com.nuvio.app.mugi.MugiModern.Text, fontWeight = FontWeight.SemiBold, fontSize = 17.sp,
                modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
            )
            islands.forEach { isl ->
                val share = if (total > 0) isl.count.toFloat() / total else 0f
                val percent = (share * 100).roundToInt()
                val label = isl.name.removeSuffix(" Island")
                val shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp)
                Column(
                    Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(shape)
                        .background(com.nuvio.app.mugi.MugiGlass.Smoke).border(1.dp, com.nuvio.app.mugi.MugiGlass.Edge, shape)
                        .padding(16.dp)
                        .semantics { contentDescription = "$label: ${isl.count} ${isl.unit}, $percent percent of the total shown" },
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(androidx.compose.foundation.shape.CircleShape).background(accent))
                        Spacer(Modifier.width(10.dp))
                        Text(label, color = com.nuvio.app.mugi.MugiModern.Text, fontWeight = FontWeight.Bold, fontSize = 20.sp, modifier = Modifier.weight(1f))
                        Text("${isl.count} ${isl.unit} · $percent%", color = com.nuvio.app.mugi.MugiModern.Text, fontSize = 15.sp)
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f).height(8.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(4.dp)).background(com.nuvio.app.mugi.MugiModern.Border)) {
                            Box(Modifier.fillMaxWidth(share.coerceIn(0f, 1f)).height(8.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(4.dp)).background(accent))
                        }
                    }
                }
            }
            if (total > 0L) Text(
                if (sameUnit) "$total ${islands.first().unit.removeSuffix("s")}${if (total == 1L) "" else "s"} across these categories"
                else "$total items across these categories: ${islands.joinToString(" + ") { "${it.count} ${it.unit}" }} (all of your watch history)",
                color = com.nuvio.app.mugi.MugiModern.Muted, fontSize = 13.sp, textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 10.dp, start = 24.dp, end = 24.dp),
            )
            if (total == 0L) {
                Text(
                    "Your voyage is just beginning.",
                    color = com.nuvio.app.mugi.MugiModern.Muted,
                    fontSize = 15.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 20.dp, start = 24.dp, end = 24.dp),
                )
            }
        }
    }
}
