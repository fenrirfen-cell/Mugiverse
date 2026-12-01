package com.nuvio.app.voyage

import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.TheaterComedy
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.logpose_cabin_read
import nuvio.composeapp.generated.resources.logpose_cabin_watch
import nuvio.composeapp.generated.resources.mugi_log_pose_globe
import nuvio.composeapp.generated.resources.recap_icon_book_stack
import nuvio.composeapp.generated.resources.recap_icon_clapper
import nuvio.composeapp.generated.resources.recap_icon_masks
import nuvio.composeapp.generated.resources.recap_icon_open_book
import nuvio.composeapp.generated.resources.recap_icon_red_book
import nuvio.composeapp.generated.resources.recap_icon_tv
import nuvio.composeapp.generated.resources.recap_ribbon
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

private val PoseGold = Color(0xFFE1B65E)
private val PoseCream = Color(0xFFF4E4C4)
private val PoseInk = Color(0xFF35200D)

/** One heading the Log Pose tracks: real count, and the next waypoint on a fixed ladder. */
data class LogPoseHeading(val label: String, val icon: DrawableResource, val current: Long, val unit: String) {
    val target: Long get() = ladder(unit).firstOrNull { it > current } ?: ((current / 1000 + 1) * 1000)
    val percent: Int get() = ((current * 100) / target.coerceAtLeast(1)).toInt().coerceIn(0, 100)

    companion object {
        fun ladder(unit: String): List<Long> = when (unit) {
            "films" -> listOf(10, 25, 60, 100, 250, 500, 1000)
            else -> listOf(50, 100, 250, 500, 1000, 2500, 5000, 10000)
        }
    }
}

private fun Long.grouped(): String = toString().reversed().chunked(3).joinToString(",").reversed()

/**
 * Eternal Log Pose (Reading Log Pose on Read): the supplied glass compass on the captain's desk
 * of the mode's cabin, and how far you are toward your next waypoint in each kind of story.
 * Watch, Ani-Drama and Read keep separate headings; counts are real and stay on this phone.
 */
@Composable
internal fun VoyageLogPoseScreen(onBack: () -> Unit, bottom: Dp) {
    val mode = remember {
        when {
            VoyageNav.fromRead -> VoyageMode.READ
            com.nuvio.app.mugi.MugiAniMode.on.value -> VoyageMode.ANI_DRAMA
            else -> VoyageMode.WATCH
        }
    }
    val accent = when (mode) {
        VoyageMode.WATCH -> Color(0xFFC32B32)
        VoyageMode.ANI_DRAMA -> Color(0xFF9547DA)
        else -> PoseGold
    }
    val inputs = rememberInputs()
    val showReading = LocalShowReading.current
    var dramaIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(inputs.watched.size) {
        if (mode == VoyageMode.READ) return@LaunchedEffect
        val found = HashSet<String>()
        inputs.watched.filter { !it.type.equals("movie", true) && voyageModeForWatch(it.id, it.type) == VoyageMode.WATCH }
            .distinctBy { it.id }.take(80).forEach { w ->
                val tmdb = w.id.removePrefix("tmdb:").takeIf { w.id.startsWith("tmdb:") }?.toIntOrNull()
                val imdb = w.id.takeIf { it.startsWith("tt") }
                val region = runCatching { com.nuvio.app.features.anidrama.DramaRepository.regionOf(tmdb, imdb) }.getOrNull()
                if (region != null && region.isDrama) found += w.id
            }
        dramaIds = found
    }
    val headings = remember(inputs, mode, dramaIds) {
        fun isEpisode(w: com.nuvio.app.features.watched.WatchedItem) = !w.type.equals("movie", true)
        when (mode) {
            VoyageMode.READ -> {
                val books = inputs.read?.books.orEmpty().filter { !VoyageBridge.isPrivateBook(it.mangaId) }.associateBy { it.mangaId }
                val read = inputs.read?.history.orEmpty().filter { it.chapterRead && it.mangaId in books }
                val novels = read.count { books[it.mangaId]?.isNovel == true }.toLong()
                listOf(
                    LogPoseHeading("Manga", Res.drawable.recap_icon_open_book, read.size - novels, "ch."),
                    LogPoseHeading("Novels", Res.drawable.recap_icon_red_book, novels, "ch."),
                )
            }
            VoyageMode.ANI_DRAMA -> listOf(
                LogPoseHeading("Anime", Res.drawable.recap_icon_tv, inputs.watched.count { isEpisode(it) && voyageModeForWatch(it.id, it.type) == VoyageMode.ANI_DRAMA }.toLong(), "eps"),
                LogPoseHeading("Dramas", Res.drawable.recap_icon_masks, inputs.watched.count { isEpisode(it) && it.id in dramaIds }.toLong(), "eps"),
            )
            else -> {
                val watch = inputs.watched.filter { voyageModeForWatch(it.id, it.type) == VoyageMode.WATCH && it.id !in dramaIds }
                listOf(
                    LogPoseHeading("Movies", Res.drawable.recap_icon_clapper, watch.count { it.type.equals("movie", true) }.toLong(), "films"),
                    LogPoseHeading("TV Shows", Res.drawable.recap_icon_tv, watch.count { isEpisode(it) }.toLong(), "eps"),
                )
            }
        }
    }
    val title = if (mode == VoyageMode.READ) "Reading Log Pose" else "Eternal Log Pose"
    val subtitle = when (mode) { VoyageMode.READ -> "Track Your Reading Voyage"; VoyageMode.ANI_DRAMA -> "Track Your Ani-Drama Voyage"; else -> "Track Your Watching Voyage" }

    Box(Modifier.fillMaxSize().background(if (com.nuvio.app.mugi.MugiAppStyle.modern) com.nuvio.app.mugi.MugiModern.Background else if (mode == VoyageMode.READ) Color(0xFF1A100A) else Color(0xFF140C08))) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = bottom + 96.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "scene") {
                if (com.nuvio.app.mugi.MugiAppStyle.modern) {
                    // Modern: a floating glass orbital compass (vector), tinted for the world
                    val overall = headings.map { (it.percent / 100f).coerceIn(0f, 1f) }.average().toFloat().takeIf { !it.isNaN() } ?: 0f
                    ModernLogPoseScene(accent, if (mode == VoyageMode.READ) "Reading Log Pose" else "Log Pose", if (mode == VoyageMode.READ) "Track your reading voyage." else subtitle.replaceFirstChar { it.uppercase() }, overall, onBack)
                } else LogPoseScene(mode, title, subtitle, onBack)
            }
            if (mode == VoyageMode.READ && !showReading) {
                item(key = "private") { VoyageEmpty("Reading is private", "Unlock Read to see your reading Log Pose.") }
            } else {
                headings.forEach { h ->
                    item(key = h.label) { LogPoseRow(h, accent) }
                }
                item(key = "note") {
                    Text(
                        "Waypoints are fixed milestones; your counts come from what you've finished on this phone.",
                        color = PoseCream.copy(alpha = 0.6f), fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 24.dp),
                    )
                }
            }
        }
    }
}

/** The cabin scene with the glass Log Pose standing on the desk, and the title ribbon above. */
@Composable
private fun LogPoseScene(mode: VoyageMode, title: String, subtitle: String, onBack: () -> Unit) {
    BoxWithConstraints(Modifier.widthIn(max = 600.dp).fillMaxWidth().aspectRatio(0.86f)) {
        val w = maxWidth
        val h = maxHeight
        Image(
            painterResource(if (mode == VoyageMode.READ) Res.drawable.logpose_cabin_read else Res.drawable.logpose_cabin_watch),
            null,
            contentScale = ContentScale.Crop,
            alignment = Alignment.BottomCenter,
            modifier = Modifier.matchParentSize(),
        )
        if (mode == VoyageMode.ANI_DRAMA) Box(Modifier.matchParentSize().background(Color(0x4D3A1466)))
        // soft fade at the top so the ribbon reads well
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(0f to Color(0xCC0B0604), 0.28f to Color.Transparent)))
        // the globe, standing on the desk (its base on the desk top, aspect ratio kept)
        val globeW = minOf(w * 0.5f, 300.dp)
        val globeH = globeW * (520f / 399f)
        Box(
            Modifier
                .offset(x = (w - globeW) / 2, y = h * 0.86f - globeH)
                .size(globeW, globeH)
                .semantics { contentDescription = "$title globe" },
        ) {
            Image(painterResource(Res.drawable.mugi_log_pose_globe), null, contentScale = ContentScale.Fit, modifier = Modifier.matchParentSize())
            GlassReflection(
                Modifier
                    .offset(x = globeW * 0.03f, y = globeW * 0.005f)
                    .size(globeW * 0.94f)
                    .clip(CircleShape),
            )
        }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth()) { VoyageHeader("", onBack) }
            Box(Modifier.widthIn(max = 440.dp).fillMaxWidth(0.9f).aspectRatio(1100f / 150f), contentAlignment = Alignment.Center) {
                Image(painterResource(Res.drawable.recap_ribbon), null, contentScale = ContentScale.FillBounds, modifier = Modifier.matchParentSize())
                Text(title, color = PoseInk, fontFamily = VoyageSerif, fontWeight = FontWeight.Bold, fontSize = 22.sp, modifier = Modifier.padding(bottom = 8.dp))
            }
            Text(subtitle, style = androidx.compose.ui.text.TextStyle(shadow = androidx.compose.ui.graphics.Shadow(Color.Black, Offset(0f, 2f), 6f)), color = PoseCream, fontFamily = VoyageSerif, fontSize = 14.sp, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

/** A faint band of light sliding slowly across the glass (still when motion is reduced). */
@Composable
private fun GlassReflection(modifier: Modifier) {
    if (com.nuvio.app.mugi.MugiMotion.reduceMotion()) return
    // one slow sweep of light when the screen opens, then the glass rests
    val sweep = remember { androidx.compose.animation.core.Animatable(-0.6f) }
    LaunchedEffect(Unit) { sweep.animateTo(1.6f, tween(4200, delayMillis = 1800, easing = LinearEasing)) }
    val pos = sweep.value
    Canvas(modifier) {
        val x = size.width * pos
        drawRect(
            Brush.linearGradient(
                0f to Color.Transparent,
                0.45f to Color.White.copy(alpha = 0.0f),
                0.5f to Color.White.copy(alpha = 0.22f),
                0.55f to Color.White.copy(alpha = 0.0f),
                1f to Color.Transparent,
                start = Offset(x - size.width * 0.5f, 0f),
                end = Offset(x + size.width * 0.5f, size.height),
            ),
        )
    }
}

@Composable
private fun LogPoseRow(h: LogPoseHeading, accent: Color) {
    if (com.nuvio.app.mugi.MugiAppStyle.modern) { ModernLogPoseRow(h, accent); return }
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(Color(0xFF4A1414), Color(0xFF2A0B0B))))
            .border(1.5.dp, PoseGold, shape)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .semantics { contentDescription = "${h.label}: ${h.current} of ${h.target} ${h.unit}, ${h.percent} percent" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(46.dp).clip(RoundedCornerShape(8.dp)).border(1.dp, PoseGold.copy(alpha = 0.6f), RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
            Image(painterResource(h.icon), null, modifier = Modifier.size(34.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(h.label, color = PoseCream, fontFamily = VoyageSerif, fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f))
                Text("${h.current.grouped()} / ${h.target.grouped()} ${h.unit}", color = PoseCream, fontSize = 13.sp)
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).height(9.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF1A0A06)).border(0.5.dp, PoseGold.copy(alpha = 0.5f), RoundedCornerShape(6.dp))) {
                    Box(Modifier.fillMaxWidth((h.percent / 100f).coerceIn(0.02f, 1f)).height(9.dp).background(accent))
                }
                Spacer(Modifier.width(8.dp))
                Text("${h.percent}%", color = PoseCream, fontSize = 12.sp)
            }
        }
    }
}


/**
 * Modern Log Pose: a translucent orbital compass on a dark cosmic field, in the world's colour.
 * The needle points by overall milestone progress; it only moves when that progress changes
 * (no idle animation) and snaps when motion is reduced.
 */
@Composable
private fun ModernLogPoseScene(accent: Color, title: String, subtitle: String, progress: Float, onBack: () -> Unit) {
    val reduce = com.nuvio.app.mugi.MugiMotion.reduceMotion()
    val target = -60f + 120f * progress.coerceIn(0f, 1f)
    val angle = remember { androidx.compose.animation.core.Animatable(target) }
    LaunchedEffect(target, reduce) { if (reduce) angle.snapTo(target) else angle.animateTo(target, tween(900)) }
    Box(Modifier.widthIn(max = 600.dp).fillMaxWidth()) {
        // light sweeping in from the corners, behind everything (static)
        Canvas(Modifier.matchParentSize()) {
            val w = size.width; val h = size.height
            drawArc(
                Brush.sweepGradient(listOf(Color.Transparent, accent.copy(alpha = 0.9f), Color.Transparent), center = Offset(w * 1.05f, h * 0.05f)),
                150f, 90f, false, topLeft = Offset(w * 0.45f, -h * 0.25f), size = androidx.compose.ui.geometry.Size(w * 1.2f, h * 0.6f),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3f),
            )
            drawArc(
                Brush.sweepGradient(listOf(Color.Transparent, accent.copy(alpha = 0.6f), Color.Transparent), center = Offset(w * 0.5f, h * 1.2f)),
                200f, 110f, false, topLeft = Offset(-w * 0.2f, h * 0.88f), size = androidx.compose.ui.geometry.Size(w * 1.5f, h * 0.5f),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f),
            )
        }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth()) {
                VoyageHeader("", onBack)
                // the MugiVerse mark centred on the back-button row
                Row(Modifier.align(Alignment.Center).padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    com.nuvio.app.mugi.MugiPlanetMark(Modifier.size(width = 34.dp, height = 22.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("MugiVerse", color = com.nuvio.app.mugi.MugiModern.Text, fontSize = 20.sp, fontWeight = FontWeight.Medium)
                }
            }
            Text(title, color = com.nuvio.app.mugi.MugiModern.Text, fontWeight = FontWeight.Bold, fontSize = 32.sp, modifier = Modifier.padding(top = 4.dp))
            Text(subtitle, color = com.nuvio.app.mugi.MugiModern.Muted, fontSize = 17.sp, modifier = Modifier.padding(top = 4.dp))
            Canvas(Modifier.padding(vertical = 8.dp).fillMaxWidth().aspectRatio(1.15f).semantics { contentDescription = "$title compass" }) {
                val w = size.width; val h = size.height
                val c = Offset(w / 2, h / 2)
                val r = minOf(w, h) * 0.30f
                val ring = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.4f)
                // wide soft halo
                drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.30f), accent.copy(alpha = 0.08f), Color.Transparent), center = c, radius = r * 2.0f), radius = r * 2.0f, center = c)
                // orbits passing behind and in front, with bright beads
                drawOval(accent.copy(alpha = 0.55f), topLeft = Offset(w * 0.02f, c.y - r * 0.62f), size = androidx.compose.ui.geometry.Size(w * 0.96f, r * 1.24f), style = ring)
                drawOval(accent.copy(alpha = 0.30f), topLeft = Offset(-w * 0.12f, c.y - r * 1.05f), size = androidx.compose.ui.geometry.Size(w * 1.24f, r * 2.1f), style = ring)
                listOf(Offset(w * 0.06f, c.y + r * 0.55f), Offset(w * 0.93f, c.y - r * 0.2f), Offset(w * 0.18f, c.y - r * 0.95f), Offset(w * 0.8f, c.y + r * 0.8f)).forEach {
                    drawCircle(accent.copy(alpha = 0.35f), radius = 14f, center = it)
                    drawCircle(Color(0xFFFFE3A3), radius = 6f, center = it)
                }
                // the glass sphere: dark see-through middle, warm light inside, bright glowing rim
                drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.32f), Color(0x33000000), accent.copy(alpha = 0.18f)), center = Offset(c.x + r * 0.1f, c.y + r * 0.15f), radius = r), radius = r, center = c)
                drawCircle(Brush.radialGradient(listOf(Color.Transparent, Color.Transparent, accent.copy(alpha = 0.55f), Color(0xFFFFD27A)), center = c, radius = r), radius = r, center = c, style = androidx.compose.ui.graphics.drawscope.Stroke(width = r * 0.10f))
                drawCircle(Color(0xFFFFE3A3), radius = r, center = c, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3f))
                // glass shine: a soft white crescent at the top left
                drawArc(
                    Brush.linearGradient(listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.0f)), start = Offset(c.x - r, c.y - r), end = Offset(c.x, c.y)),
                    195f, 80f, false, topLeft = Offset(c.x - r * 0.86f, c.y - r * 0.86f), size = androidx.compose.ui.geometry.Size(r * 1.72f, r * 1.72f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = r * 0.07f, cap = androidx.compose.ui.graphics.StrokeCap.Round),
                )
                // dial: rings, a dotted inner ring and the cross
                drawCircle(accent.copy(alpha = 0.7f), radius = r * 0.62f, center = c, style = ring)
                drawCircle(accent.copy(alpha = 0.55f), radius = r * 0.36f, center = c, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.2f, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(3f, 6f))))
                drawLine(accent.copy(alpha = 0.7f), Offset(c.x, c.y - r * 0.92f), Offset(c.x, c.y + r * 0.92f), strokeWidth = 1.4f)
                drawLine(accent.copy(alpha = 0.7f), Offset(c.x - r * 0.92f, c.y), Offset(c.x + r * 0.92f, c.y), strokeWidth = 1.4f)
                // four sparkle points at the ends of the cross
                fun sparkle(p: Offset, s: Float) {
                    val path = androidx.compose.ui.graphics.Path().apply {
                        moveTo(p.x, p.y - s); quadraticTo(p.x, p.y, p.x + s, p.y); quadraticTo(p.x, p.y, p.x, p.y + s)
                        quadraticTo(p.x, p.y, p.x - s, p.y); quadraticTo(p.x, p.y, p.x, p.y - s); close()
                    }
                    drawPath(path, Color(0xFFFFE3A3))
                }
                sparkle(Offset(c.x, c.y - r * 0.82f), r * 0.07f)
                sparkle(Offset(c.x, c.y + r * 0.82f), r * 0.07f)
                sparkle(Offset(c.x - r * 0.82f, c.y), r * 0.07f)
                sparkle(Offset(c.x + r * 0.82f, c.y), r * 0.07f)
                // needle: two-tone blade (light side / deep side) and a gold hub
                rotate(angle.value + 45f, c) {
                    val len = r * 0.8f
                    val half = r * 0.09f
                    val light = androidx.compose.ui.graphics.Path().apply { moveTo(c.x, c.y - len); lineTo(c.x + half, c.y); lineTo(c.x, c.y + len); close() }
                    val dark = androidx.compose.ui.graphics.Path().apply { moveTo(c.x, c.y - len); lineTo(c.x - half, c.y); lineTo(c.x, c.y + len); close() }
                    drawPath(light, Brush.linearGradient(listOf(Color(0xFFFFE8B0), accent), start = Offset(c.x, c.y - len), end = Offset(c.x, c.y + len)))
                    drawPath(dark, Brush.linearGradient(listOf(accent, Color(0xFF9A5F0A)), start = Offset(c.x, c.y - len), end = Offset(c.x, c.y + len)))
                }
                drawCircle(Brush.radialGradient(listOf(Color(0xFFFFE8B0), accent, Color(0xFF8A560A)), center = Offset(c.x - r * 0.03f, c.y - r * 0.03f), radius = r * 0.12f), radius = r * 0.11f, center = c)
            }
        }
    }
}

@Composable
private fun ModernLogPoseRow(h: LogPoseHeading, accent: Color) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 16.dp).clip(shape)
            .background(com.nuvio.app.mugi.MugiModern.Surface).border(1.dp, com.nuvio.app.mugi.MugiModern.Border, shape)
            .padding(horizontal = 14.dp, vertical = 14.dp)
            .semantics { contentDescription = "${h.label}: ${h.current} of ${h.target} ${h.unit}, ${h.percent} percent" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)).border(1.dp, accent.copy(alpha = 0.7f), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
            val icon = when (h.label) {
                "Manga" -> androidx.compose.material.icons.Icons.AutoMirrored.Rounded.MenuBook
                "Novels" -> androidx.compose.material.icons.Icons.Rounded.Bookmark
                "Movies" -> androidx.compose.material.icons.Icons.Rounded.Movie
                "Dramas" -> androidx.compose.material.icons.Icons.Rounded.TheaterComedy
                else -> androidx.compose.material.icons.Icons.Rounded.Tv
            }
            androidx.compose.material3.Icon(icon, null, tint = accent, modifier = Modifier.size(30.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(h.label, color = com.nuvio.app.mugi.MugiModern.Text, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.weight(1f))
                Text("${h.current.grouped()} / ${h.target.grouped()} ${h.unit}", color = com.nuvio.app.mugi.MugiModern.Text, fontSize = 14.sp)
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(com.nuvio.app.mugi.MugiModern.SurfaceHigh)) {
                    Box(Modifier.fillMaxWidth((h.percent / 100f).coerceIn(0f, 1f)).height(10.dp).clip(RoundedCornerShape(5.dp)).background(accent))
                }
                Spacer(Modifier.width(10.dp))
                Text("${h.percent}%", color = com.nuvio.app.mugi.MugiModern.Text, fontSize = 13.sp)
            }
        }
    }
}
