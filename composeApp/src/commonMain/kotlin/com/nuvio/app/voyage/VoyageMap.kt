package com.nuvio.app.voyage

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
    // Ani-Drama: which watched shows TMDB says are K-, C- or J-dramas (looked up once each)
    var dramaIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(inputs.watched.size) {
        if (mode == VoyageMode.READ) return@LaunchedEffect
        val shows = inputs.watched.filter { !it.type.equals("movie", true) && voyageModeForWatch(it.id, it.type) == VoyageMode.WATCH }
            .distinctBy { it.id }.take(80)
        val found = HashSet<String>()
        shows.forEach { w ->
            val tmdb = w.id.removePrefix("tmdb:").takeIf { w.id.startsWith("tmdb:") }?.toIntOrNull()
            val imdb = w.id.takeIf { it.startsWith("tt") }
            val region = runCatching { com.nuvio.app.features.anidrama.DramaRepository.regionOf(tmdb, imdb) }.getOrNull()
            if (region != null && region.isDrama) found += w.id
        }
        dramaIds = found
    }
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
    val along by animateFloatAsState(target, tween(if (reduce) 0 else 1400), label = "shipAlong")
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
        BoxWithConstraints(Modifier.fillMaxSize().padding(bottom = bottom + 84.dp)) {
            val w = maxWidth
            val h = maxHeight
            val routeColor = if (mode == VoyageMode.ANI_DRAMA) Color(0xFFC79BF0) else MapGold
            // island centres (fractions of the space), the route passes from one to the other
            // spread down the screen: first island upper left, second lower right, an S-shaped route
            val a = Offset(0.29f, 0.33f)
            val b = Offset(0.71f, 0.70f)
            val c1 = Offset(0.85f, 0.36f)
            val c2 = Offset(0.15f, 0.68f)
            fun point(t: Float): Offset {
                val u = 1 - t
                return Offset(
                    u * u * u * a.x + 3 * u * u * t * c1.x + 3 * u * t * t * c2.x + t * t * t * b.x,
                    u * u * u * a.y + 3 * u * u * t * c1.y + 3 * u * t * t * c2.y + t * t * t * b.y,
                )
            }
            Canvas(Modifier.matchParentSize()) {
                // dotted gold route
                var t = 0f
                while (t <= 1f) {
                    val p = point(t)
                    drawCircle(routeColor, radius = 3.2.dp.toPx(), center = Offset(p.x * size.width, p.y * size.height))
                    drawCircle(routeColor.copy(alpha = 0.35f), radius = 6.dp.toPx(), center = Offset(p.x * size.width, p.y * size.height))
                    t += 0.028f
                }
            }
            val islandW = minOf(w * 0.4f, 240.dp)
            listOf(a to islands[0], b to islands[1]).forEach { (pos, island) ->
                Column(
                    Modifier
                        .offset(x = w * pos.x - islandW / 2, y = h * pos.y - islandW * 0.55f)
                        .size(islandW, islandW * 1.1f)
                        .clickable(onClickLabel = island.name) { picked = if (picked == island) null else island }
                        .semantics { contentDescription = "${island.name}, ${island.count} ${island.unit}" },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Image(painterResource(island.art), null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().aspectRatio(420f / 380f))
                    MapLabel(island.name, if (picked == island) "${island.count} ${island.unit}" else null)
                }
            }
            // the ship, gently rocking, on the route
            val rock = rememberInfiniteTransition(label = "shipRock")
            val tilt by rock.animateFloat(-3f, 3f, infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Reverse), label = "tilt")
            val bob by rock.animateFloat(0f, 1f, infiniteRepeatable(tween(1700, easing = LinearEasing), RepeatMode.Reverse), label = "bob")
            val sp = point(along)
            val shipW = minOf(w * 0.15f, 96.dp).coerceAtLeast(56.dp)
            Box(
                Modifier
                    .offset(x = w * sp.x - shipW / 2, y = h * sp.y - shipW * 0.8f + (if (reduce) 0f else bob * 5f).dp)
                    .size(shipW, shipW * (420f / 440f))
                    .graphicsLayer { rotationZ = if (reduce) 0f else tilt },
            ) {
                Image(painterResource(Res.drawable.sailing_ship), "Your ship", contentScale = ContentScale.Fit, modifier = Modifier.matchParentSize())
                // the original MugiVerse compass on the mainsail
                Image(
                    painterResource(Res.drawable.mugi_compass), null,
                    modifier = Modifier.offset(x = shipW * 0.36f, y = shipW * 0.24f).size(shipW * 0.2f),
                )
            }
            // title on the ribbon
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth()) { VoyageHeader("", onBack) }
                Box(Modifier.widthIn(max = 440.dp).fillMaxWidth(0.9f).aspectRatio(1100f / 150f), contentAlignment = Alignment.Center) {
                    Image(painterResource(Res.drawable.recap_ribbon), null, contentScale = ContentScale.FillBounds, modifier = Modifier.matchParentSize())
                    Text(title, color = MapInk, fontFamily = VoyageSerif, fontWeight = FontWeight.Bold, fontSize = 22.sp, modifier = Modifier.padding(bottom = 8.dp))
                }
                Text(subtitle, style = androidx.compose.ui.text.TextStyle(shadow = androidx.compose.ui.graphics.Shadow(Color.Black, Offset(0f, 2f), 6f)), color = Color(0xFFF4E4C4), fontFamily = VoyageSerif, fontSize = 14.sp, modifier = Modifier.padding(top = 2.dp))
            }
        }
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
