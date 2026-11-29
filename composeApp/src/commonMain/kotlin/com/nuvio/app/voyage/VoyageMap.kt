package com.nuvio.app.voyage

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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.island_anime
import nuvio.composeapp.generated.resources.island_kdrama
import nuvio.composeapp.generated.resources.island_manga
import nuvio.composeapp.generated.resources.island_movies
import nuvio.composeapp.generated.resources.island_novels
import nuvio.composeapp.generated.resources.island_tv
import nuvio.composeapp.generated.resources.mugi_compass
import nuvio.composeapp.generated.resources.parchment_banner
import nuvio.composeapp.generated.resources.recap_ribbon
import nuvio.composeapp.generated.resources.sailing_ship
import nuvio.composeapp.generated.resources.voyage_map_read
import nuvio.composeapp.generated.resources.voyage_map_watch
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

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
            VoyageMode.ANI_DRAMA -> {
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
    val title = if (mode == VoyageMode.READ) "Reading Voyage" else "Grand Line Map"
    val subtitle = when (mode) { VoyageMode.READ -> "Your Reading Expedition"; VoyageMode.ANI_DRAMA -> "Your Ani-Drama Voyage"; else -> "Your Watching Voyage" }

    Box(Modifier.fillMaxSize().background(Color(0xFF061C25))) {
        if (com.nuvio.app.mugi.MugiMotion.showDecorations()) {
            Image(
                painterResource(if (mode == VoyageMode.READ) Res.drawable.voyage_map_read else Res.drawable.voyage_map_watch),
                null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize(),
            )
        }
        if (mode == VoyageMode.ANI_DRAMA) Box(Modifier.matchParentSize().background(Color(0x552A0F45)))
        if (mode == VoyageMode.READ && !showReading) {
            Column(Modifier.fillMaxSize()) {
                VoyageHeader("", onBack)
                VoyageEmpty("Reading is private", "Unlock Read to see your reading voyage.")
            }
            return@Box
        }
        val routeColor = when (mode) {
            VoyageMode.ANI_DRAMA -> Color(0xFFC79BF0)
            VoyageMode.READ -> Color(0xFFF0B35A)
            else -> MapGold
        }
        // ship position along the route: it sails between the islands; tapping an island card sends it there
        val shipPos = remember { androidx.compose.animation.core.Animatable(0.5f) }
        var heading by remember { mutableStateOf(1f) }
        var sendTo by remember { mutableStateOf<Int?>(null) }
        LaunchedEffect(reduce, sendTo, total) {
            if (reduce) { shipPos.snapTo(sendTo?.let { if (it == 0) 0.06f else 0.94f } ?: target); return@LaunchedEffect }
            sendTo?.let { idx ->
                val goal = if (idx == 0) 0.06f else 0.94f
                heading = if (goal > shipPos.value) 1f else -1f
                shipPos.animateTo(goal, tween(((kotlin.math.abs(goal - shipPos.value)) * 7000).toInt().coerceAtLeast(400), easing = androidx.compose.animation.core.FastOutSlowInEasing))
                return@LaunchedEffect
            }
            // start where your voyage leans, then keep sailing the route, slow in and out at each island
            shipPos.snapTo(target)
            while (true) {
                for (goal in listOf(0.94f, 0.06f)) {
                    heading = if (goal > shipPos.value) 1f else -1f
                    shipPos.animateTo(goal, tween(((kotlin.math.abs(goal - shipPos.value)) * 9000).toInt().coerceAtLeast(600), easing = androidx.compose.animation.core.FastOutSlowInEasing))
                    kotlinx.coroutines.delay(900)
                }
            }
        }
        Column(Modifier.fillMaxSize().padding(bottom = bottom)) {
            // title above the islands, never on top of them
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth()) { VoyageHeader("", onBack) }
                Box(Modifier.widthIn(max = 440.dp).fillMaxWidth(0.9f).aspectRatio(1100f / 150f), contentAlignment = Alignment.Center) {
                    Image(painterResource(Res.drawable.recap_ribbon), null, contentScale = ContentScale.FillBounds, modifier = Modifier.matchParentSize())
                    Text(title, color = MapInk, fontFamily = VoyageSerif, fontWeight = FontWeight.Bold, fontSize = 22.sp, maxLines = 1, modifier = Modifier.padding(bottom = 8.dp))
                }
                Text(subtitle, style = androidx.compose.ui.text.TextStyle(shadow = androidx.compose.ui.graphics.Shadow(Color.Black, Offset(0f, 2f), 6f)), color = Color(0xFFF4E4C4), fontFamily = VoyageSerif, fontSize = 14.sp, modifier = Modifier.padding(top = 2.dp))
            }
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                val w = maxWidth
                val h = maxHeight
                // first island upper left, second lower right, an S-shaped route between them
                val a = Offset(0.28f, 0.27f)
                val b = Offset(0.72f, 0.73f)
                val c1 = Offset(0.86f, 0.30f)
                val c2 = Offset(0.14f, 0.70f)
                fun point(t: Float): Offset {
                    val u = 1 - t
                    return Offset(
                        u * u * u * a.x + 3 * u * u * t * c1.x + 3 * u * t * t * c2.x + t * t * t * b.x,
                        u * u * u * a.y + 3 * u * u * t * c1.y + 3 * u * t * t * c2.y + t * t * t * b.y,
                    )
                }
                Canvas(Modifier.matchParentSize()) {
                    // thin dotted route
                    var t = 0f
                    while (t <= 1f) {
                        val p = point(t)
                        drawCircle(routeColor.copy(alpha = 0.9f), radius = 1.6.dp.toPx(), center = Offset(p.x * size.width, p.y * size.height))
                        t += 0.016f
                    }
                }
                // islands keep their shape and stay inside the map area
                val islandW = minOf(w * 0.42f, h * 0.42f, 260.dp)
                listOf(a to islands[0], b to islands[1]).forEachIndexed { idx, (pos, island) ->
                    Column(
                        Modifier
                            .offset(
                                x = (w * pos.x - islandW / 2).coerceIn(0.dp, w - islandW),
                                y = (h * pos.y - islandW * 0.55f).coerceIn(0.dp, (h - islandW * 1.1f).coerceAtLeast(0.dp)),
                            )
                            .size(islandW, islandW * 1.1f)
                            .clickable(onClickLabel = island.name) { picked = if (picked == island) null else island; sendTo = idx }
                            .semantics { contentDescription = "${island.name}, ${island.count} ${island.unit}" },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Image(painterResource(island.art), null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().aspectRatio(420f / 380f))
                        MapLabel(island.name, if (picked == island) "${island.count} ${island.unit}" else null)
                    }
                }
                // the ship (about 15% of the screen width), gently rocking as it sails the route
                val rock = rememberInfiniteTransition(label = "shipRock")
                val tilt by rock.animateFloat(-3f, 3f, infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Reverse), label = "tilt")
                val bob by rock.animateFloat(0f, 1f, infiniteRepeatable(tween(1700, easing = LinearEasing), RepeatMode.Reverse), label = "bob")
                val sp = point(shipPos.value)
                val ahead = point((shipPos.value + 0.01f * heading).coerceIn(0f, 1f))
                val facingRight = if (kotlin.math.abs(ahead.x - sp.x) < 0.0005f) heading > 0 else ahead.x > sp.x
                val shipW = (w * 0.15f).coerceIn(48.dp, 140.dp)
                Box(
                    Modifier
                        .offset(x = w * sp.x - shipW / 2, y = h * sp.y - shipW * 0.8f + (if (reduce) 0f else bob * 4f).dp)
                        .size(shipW, shipW * (420f / 440f))
                        .graphicsLayer {
                            rotationZ = if (reduce) 0f else tilt
                            scaleX = if (facingRight) 1f else -1f
                        },
                ) {
                    Image(painterResource(Res.drawable.sailing_ship), "Your ship", contentScale = ContentScale.Fit, modifier = Modifier.matchParentSize())
                    Image(
                        painterResource(Res.drawable.mugi_compass), null,
                        modifier = Modifier.offset(x = shipW * 0.36f, y = shipW * 0.24f).size(shipW * 0.2f),
                    )
                }
            }
            // two island shortcut cards
            Row(
                Modifier.fillMaxWidth().widthIn(max = 640.dp).padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                islands.forEachIndexed { idx, island ->
                    IslandCard(island, picked == island, routeColor, Modifier.weight(1f)) {
                        picked = island; sendTo = idx
                    }
                }
            }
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
            .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xF0241A12), Color(0xF0140E0A))))
            .border(if (active) 2.dp else 1.5.dp, androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFFF1CF7E), Color(0xFF8A6526))), shape)
            .clickable(onClickLabel = "Sail to ${island.name}", onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(painterResource(island.art), null, contentScale = ContentScale.Fit, modifier = Modifier.size(44.dp))
        Spacer(Modifier.width(6.dp))
        Column(Modifier.weight(1f)) {
            Text(island.name, color = Color(0xFFF7EBD2), fontFamily = VoyageSerif, fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 17.sp, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text(if (active) "${island.count} ${island.unit}" else "View voyage", color = Color(0xFFE2D3B5), fontFamily = VoyageSerif, fontSize = 12.sp, maxLines = 1)
        }
        Text("›", color = Color(0xFFF1CF7E), fontSize = 26.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun MapLabel(name: String, detail: String?) {
    Box(Modifier.wrapContentSize().offset(y = (-14).dp), contentAlignment = Alignment.Center) {
        Image(painterResource(Res.drawable.parchment_banner), null, contentScale = ContentScale.FillBounds, modifier = Modifier.matchParentSize())
        Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(name, color = MapInk, fontFamily = VoyageSerif, fontWeight = FontWeight.Bold, fontSize = 13.sp, textAlign = TextAlign.Center)
            detail?.let { Text(it, color = MapInk.copy(alpha = 0.8f), fontSize = 11.sp) }
        }
    }
}
