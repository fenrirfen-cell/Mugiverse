package com.nuvio.app.voyage

import com.nuvio.app.mugi.mugiPage
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.LibraryBooks
import androidx.compose.material.icons.rounded.TheaterComedy
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.mugi_library_cabin
import nuvio.composeapp.generated.resources.bounty_parchment
import nuvio.composeapp.generated.resources.sailing_ship_small
import nuvio.composeapp.generated.resources.recap_icon_book_stack
import nuvio.composeapp.generated.resources.recap_icon_clapper
import nuvio.composeapp.generated.resources.recap_icon_compass_star
import nuvio.composeapp.generated.resources.recap_icon_crown
import nuvio.composeapp.generated.resources.recap_icon_heart
import nuvio.composeapp.generated.resources.recap_icon_masks
import nuvio.composeapp.generated.resources.recap_icon_open_book
import nuvio.composeapp.generated.resources.recap_icon_pocket_watch
import nuvio.composeapp.generated.resources.recap_icon_red_book
import nuvio.composeapp.generated.resources.recap_icon_swords
import nuvio.composeapp.generated.resources.recap_icon_tv
import nuvio.composeapp.generated.resources.recap_medallion
import nuvio.composeapp.generated.resources.recap_parchment_laurel
import nuvio.composeapp.generated.resources.recap_ribbon
import nuvio.composeapp.generated.resources.recap_wood_plate
import nuvio.composeapp.generated.resources.watch_ocean_map
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

private val RecapGold get() = if (com.nuvio.app.mugi.MugiAppStyle.modern) Color(0xFFFFBE32) else Color(0xFFE1B65E)
private val RecapCream get() = if (com.nuvio.app.mugi.MugiAppStyle.modern) Color(0xFFF5F7FA) else Color(0xFFF4E4C4)
private val RecapInk = Color(0xFF35200D)

data class RecapMetric(val label: String, val value: String, val icon: DrawableResource)
data class RecapGenre(val name: String, val percentage: Int, val icon: DrawableResource)

data class VoyageRecapData(
    val metrics: List<RecapMetric>,
    val topTitle: String?,
    val topTitleDetails: String,
    val topTitleCover: String?,
    val genres: List<RecapGenre>,
    val milestone: String?,
    val hasAnyData: Boolean,
)

private fun genreIcon(name: String): DrawableResource {
    val n = name.lowercase()
    return when {
        "action" in n || "adventure" in n || "war" in n || "martial" in n -> Res.drawable.recap_icon_swords
        "romance" in n || "love" in n -> Res.drawable.recap_icon_heart
        "drama" in n || "comedy" in n || "slice" in n -> Res.drawable.recap_icon_masks
        "fantasy" in n || "historical" in n || "isekai" in n -> Res.drawable.recap_icon_crown
        "mystery" in n || "thriller" in n || "crime" in n || "horror" in n -> Res.drawable.recap_icon_red_book
        else -> Res.drawable.recap_icon_compass_star
    }
}

private fun hours(min: Long): String {
    val tenths = (min * 10 + 30) / 60
    return "${tenths / 10}.${tenths % 10} h"
}

/** Everything for one mode's recap; Watch, Ani-Drama and Read never mix. All numbers are real and local. */
fun voyageRecap(inputs: VoyageInputs, mode: VoyageMode, range: VoyageRange, dramaIds: Set<String> = emptySet()): VoyageRecapData {
    val stats = captainStats(inputs, mode, range)
    val split = watchSplit(inputs, range, dramaIds, mode)
    val day = VoyageBridge.localDay
    val start = VoyageBridge.rangeStartDay(range)
    fun inRange(ms: Long) = ms > 0 && (start == null || day(ms) >= start)
    val genreCount = HashMap<String, Int>()
    var topTitle: String? = null
    var topDetails = ""
    var topCover: String? = null
    val metrics: List<RecapMetric>
    if (mode == VoyageMode.READ) {
        val history = inputs.read?.history.orEmpty().filter { inRange(it.readAt) && it.chapterRead }
        val byBook = history.groupingBy { it.mangaId }.eachCount()
        val books = inputs.read?.books.orEmpty().associateBy { it.mangaId }
        // books in the Private Library never appear here
        val visible = byBook.filterKeys { id -> !VoyageBridge.isPrivateBook(id) }
        visible.maxByOrNull { it.value }?.let { (id, n) ->
            books[id]?.let { b ->
                topTitle = b.title
                topCover = b.coverUrl
                topDetails = "$n chapter${if (n == 1) "" else "s"} read · ${if (b.isNovel) "Novel" else "Manga"}"
            }
        }
        visible.forEach { (id, n) -> books[id]?.genres?.forEach { g -> val k = g.trim(); if (k.isNotEmpty()) genreCount[k] = (genreCount[k] ?: 0) + n } }
        metrics = listOf(
            RecapMetric("Chapters Read", "${stats.chaptersRead}", Res.drawable.recap_icon_open_book),
            RecapMetric("Books Read", "${stats.booksCompleted}", Res.drawable.recap_icon_book_stack),
            RecapMetric("Reading Time", hours(stats.readingMinutes), Res.drawable.recap_icon_pocket_watch),
        )
    } else {
        // Ani-Drama = anime + K/C/J-dramas; Watch = everything else
        val watched = inputs.watched.filter {
            val m = if (it.id in dramaIds) VoyageMode.ANI_DRAMA else watchModeOf(it.id, it.type)
            m == mode && inRange(it.markedAtEpochMs)
        }
        val byTitle = watched.groupBy { it.id }
        byTitle.maxByOrNull { it.value.size }?.let { (_, rows) ->
            val first = rows.first()
            topTitle = first.name
            // the poster: watched rows often have none (episodes), so look in progress, library and
            // Continue Watching too; IMDb titles can fall back to the public poster service
            val id = first.id
            topCover = rows.firstNotNullOfOrNull { it.poster?.takeIf { p -> p.isNotBlank() } }
                ?: inputs.progress.firstNotNullOfOrNull { e -> e.poster?.takeIf { e.parentMetaId == id && it.isNotBlank() } }
                ?: inputs.library.firstOrNull { it.id == id }?.let { it.poster ?: it.banner }
                ?: VoyageData.watchContinue.value.firstOrNull { it.parentMetaId == id }?.let { it.poster ?: it.rawPosterUrl ?: it.imageUrl }
                ?: id.substringBefore(':').takeIf { it.startsWith("tt") }?.let { "https://images.metahub.space/poster/medium/$it/img" }
                ?: id.removePrefix("kitsu:").substringBefore(':').takeIf { id.startsWith("kitsu:") && it.all(Char::isDigit) }
                    ?.let { "https://media.kitsu.app/anime/poster_images/$it/medium.jpg" }
            val eps = rows.count { it.season != null && it.episode != null }
            topDetails = if (first.type.equals("movie", true)) "Movie${first.releaseInfo?.let { " · $it" }.orEmpty()}" else "$eps episode${if (eps == 1) "" else "s"} watched"
        }
        val ids = byTitle.keys
        inputs.library.filter { it.id in ids }.forEach { item -> item.genres.forEach { g -> val k = g.trim(); if (k.isNotEmpty()) genreCount[k] = (genreCount[k] ?: 0) + (byTitle[item.id]?.size ?: 1) } }
        metrics = if (mode == VoyageMode.ANI_DRAMA) {
            listOf(
                RecapMetric("Anime Episodes", "${split.animeEpisodes}", Res.drawable.recap_icon_tv),
                RecapMetric("Drama Episodes", "${split.dramaEpisodes}", Res.drawable.recap_icon_masks),
                RecapMetric("Watch Time", hours(stats.watchingMinutes), Res.drawable.recap_icon_pocket_watch),
            )
        } else {
            listOf(
                RecapMetric("Films Watched", "${split.movies}", Res.drawable.recap_icon_clapper),
                RecapMetric("TV Episodes", "${split.tvEpisodes}", Res.drawable.recap_icon_tv),
                RecapMetric("Watch Time", hours(stats.watchingMinutes), Res.drawable.recap_icon_pocket_watch),
            )
        }
    }
    val total = genreCount.values.sum().coerceAtLeast(1)
    val genres = genreCount.entries.sortedByDescending { it.value }.take(4).map { RecapGenre(it.key, (it.value * 100) / total, genreIcon(it.key)) }
    // the latest bounty earned in this period for this mode
    val milestone = bountyBoard(inputs)
        .filter { it.unlockedAt?.let(::inRange) == true }
        .filter { if (mode == VoyageMode.READ) it.definition.isReading() else !it.definition.isReading() && (mode == VoyageMode.ANI_DRAMA) == it.definition.animeOnly }
        .maxByOrNull { it.unlockedAt ?: 0L }
        ?.definition?.let { "${it.name}: ${it.description}" }
    val any = stats.hasAnyData || (mode != VoyageMode.READ && (split.movies + split.tvEpisodes + split.animeEpisodes + split.dramaEpisodes > 0 || topTitle != null))
    return VoyageRecapData(metrics, topTitle, topDetails, topCover, genres, milestone, any)
}

/**
 * Voyage Recap for the mode you came from (Watch, Ani-Drama or Read), this month or this year.
 * Supplied artwork with real text over it, on that mode's own background.
 */
@Composable
internal fun VoyageRecapScreen(onBack: () -> Unit, bottom: androidx.compose.ui.unit.Dp) {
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
        else -> Color(0xFFE39A2D) // amber
    }
    var range by remember { mutableStateOf(VoyageRange.MONTH) }
    val inputs = rememberInputs()
    val showReading = LocalShowReading.current
    val dramaIds = rememberDramaIds(inputs)
    val data = remember(inputs, mode, range, dramaIds) { voyageRecap(inputs, mode, range, dramaIds) }
    val period = if (range == VoyageRange.YEAR) "Year" else "Month"
    // the real month / year in the title: "Your November Voyage", "Your 2026 Voyage"
    val titleWhen = remember(range) {
        val (y, m) = recapYearMonth(VoyageBridge.localDay(nowMs()))
        if (range == VoyageRange.YEAR) y.toString() else RecapMonths[m - 1]
    }
    val noun = when (mode) { VoyageMode.READ -> "Reading"; VoyageMode.ANI_DRAMA -> "Ani-Drama"; else -> "Watching" }

    Box(Modifier.fillMaxSize()) {
        RecapBackground(mode)
        LazyColumn(
            state = com.nuvio.app.mugi.rememberToTopList(),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottom + 96.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // r736: Back is pinned above the list (it used to scroll away with it)
            item(key = "back-room") { Spacer(Modifier.height(56.dp)) }
            item(key = "banner") {
                // the ribbon banner with the title as real text
                if (com.nuvio.app.mugi.MugiAppStyle.modern) Text(
                    "Your $titleWhen Voyage", color = com.nuvio.app.mugi.MugiModern.Text, fontWeight = FontWeight.Bold, fontSize = 26.sp,
                    modifier = Modifier.fillMaxWidth(),
                ) else
                Box(Modifier.widthIn(max = 480.dp).fillMaxWidth().aspectRatio(1100f / 150f), contentAlignment = Alignment.Center) {
                    Image(painterResource(Res.drawable.recap_ribbon), null, contentScale = ContentScale.FillBounds, modifier = Modifier.matchParentSize())
                    Text(
                        "Your $titleWhen Voyage",
                        color = RecapInk, fontFamily = VoyageSerif, fontWeight = FontWeight.Bold, fontSize = 22.sp,
                        maxLines = 1, modifier = Modifier.padding(bottom = 10.dp),
                    )
                }
            }
            item(key = "intro") {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("A look back at your $noun journey on MugiVerse.", color = RecapCream, textAlign = TextAlign.Center, fontSize = 14.sp)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(VoyageRange.MONTH, VoyageRange.YEAR).forEach { r ->
                            VoyagePill(if (r == VoyageRange.MONTH) "This month" else "This year", range == r, accent, borderColor = RecapGold.copy(alpha = if (range == r) 1f else 0.5f)) { range = r }
                        }
                    }
                }
            }
            if (mode == VoyageMode.READ && !showReading) {
                item(key = "private") { VoyageEmpty("Reading is private", "Unlock Read to see your reading recap.") }
                return@LazyColumn
            }
            item(key = "metrics") { RecapStatsPanel(data.metrics, accent) }
            if (!data.hasAnyData) {
                item(key = "empty") {
                    RecapEmpty(
                        // r734 p.3: the empty state names the selected period
                        title = if (com.nuvio.app.mugi.MugiAppStyle.modern) {
                            "No ${if (mode == VoyageMode.READ) "reading" else "viewing"} activity ${if (range == VoyageRange.YEAR) "this year" else "this month"}"
                        } else null,
                        message = when (mode) {
                        VoyageMode.READ -> "Start reading a manga or novel and your ${period.lowercase()}'s recap fills in here."
                        VoyageMode.ANI_DRAMA -> "Start watching an anime or a drama and your ${period.lowercase()}'s recap fills in here."
                        else -> "Start watching a film or a show and your ${period.lowercase()}'s recap fills in here."
                    })
                }
            }
            data.topTitle?.let { title ->
                item(key = "top") {
                    Row(Modifier.widthIn(max = 520.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Box(
                            Modifier.size(96.dp, 130.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF14262E))
                                .border(2.dp, RecapGold, RoundedCornerShape(8.dp)),
                        ) {
                            data.topTitleCover?.let { AsyncImage(model = it, contentDescription = title, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize()) }
                        }
                        Column(Modifier.weight(1f)) {
                            Text("Top Title", color = RecapGold, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            // the title on the parchment strip with the laurel
                            if (com.nuvio.app.mugi.MugiAppStyle.modern) Text(title, color = com.nuvio.app.mugi.MugiModern.Text, fontWeight = FontWeight.Bold, fontSize = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            else Box(Modifier.fillMaxWidth().heightIn(min = 44.dp), contentAlignment = Alignment.CenterStart) {
                                Image(painterResource(Res.drawable.recap_parchment_laurel), null, contentScale = ContentScale.FillBounds, modifier = Modifier.matchParentSize())
                                Text(title, color = RecapInk, fontFamily = VoyageSerif, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(start = 14.dp, end = 40.dp, top = 6.dp, bottom = 6.dp))
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(data.topTitleDetails, color = RecapCream.copy(alpha = 0.8f), fontSize = 13.sp)
                        }
                    }
                }
            }
            if (data.genres.isNotEmpty()) {
                item(key = "genre-head") {
                    if (com.nuvio.app.mugi.MugiAppStyle.modern) Text("Your Genres", color = com.nuvio.app.mugi.MugiModern.Text, fontWeight = FontWeight.Bold, fontSize = 20.sp, modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth())
                    else Box(Modifier.widthIn(max = 520.dp).fillMaxWidth().aspectRatio(1000f / 158f), contentAlignment = Alignment.Center) {
                        Image(painterResource(Res.drawable.recap_wood_plate), null, contentScale = ContentScale.FillBounds, modifier = Modifier.matchParentSize())
                        Text("Your Genre Voyage", color = RecapGold, fontFamily = VoyageSerif, fontWeight = FontWeight.Bold, fontSize = 19.sp)
                    }
                }
                data.genres.forEach { g ->
                    item(key = "genre-${g.name}") {
                        Row(Modifier.widthIn(max = 520.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Image(painterResource(g.icon), null, modifier = Modifier.size(26.dp))
                            Text(g.name, color = RecapCream, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(92.dp))
                            Box(Modifier.weight(1f).height(9.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF1C1712)).border(0.5.dp, RecapGold.copy(alpha = 0.4f), RoundedCornerShape(6.dp))) {
                                Box(Modifier.fillMaxWidth((g.percentage / 100f).coerceIn(0.02f, 1f)).height(9.dp).clip(RoundedCornerShape(6.dp)).background(Brush.horizontalGradient(listOf(Color(0xFF9A6A22), RecapGold, Color(0xFFF7DE95)))))
                            }
                            Text("${g.percentage}%", color = RecapCream, fontSize = 13.sp, modifier = Modifier.width(38.dp), textAlign = TextAlign.End)
                        }
                    }
                }
            }
            data.milestone?.let { m ->
                item(key = "milestone") {
                    // parchment with the compass medal
                    Box(Modifier.widthIn(max = 520.dp).fillMaxWidth().heightIn(min = 84.dp)) {
                        if (com.nuvio.app.mugi.MugiAppStyle.modern) Box(Modifier.matchParentSize().clip(RoundedCornerShape(14.dp)).background(com.nuvio.app.mugi.MugiModern.Surface).border(1.dp, Color(0xFFFFBE32), RoundedCornerShape(14.dp)))
                        else Image(painterResource(Res.drawable.bounty_parchment), null, contentScale = ContentScale.FillBounds, modifier = Modifier.matchParentSize().clip(RoundedCornerShape(8.dp)))
                        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Image(painterResource(Res.drawable.recap_medallion), null, modifier = Modifier.size(width = 70.dp, height = 52.dp))
                            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                                Text("Voyage Milestone Unlocked!", color = if (com.nuvio.app.mugi.MugiAppStyle.modern) Color(0xFFFFBE32) else RecapInk, fontFamily = VoyageSerif, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                Text(m, color = if (com.nuvio.app.mugi.MugiAppStyle.modern) com.nuvio.app.mugi.MugiModern.Text else RecapInk.copy(alpha = 0.85f), fontSize = 13.sp, lineHeight = 16.sp)
                            }
                        }
                    }
                }
            }
            item(key = "log") {
                Box(
                    Modifier.clip(RoundedCornerShape(24.dp)).background(Brush.verticalGradient(listOf(accent, accent.copy(alpha = 0.75f))))
                        .then(if (com.nuvio.app.mugi.MugiAppStyle.modern) Modifier.heightIn(min = 48.dp) else Modifier.border(1.5.dp, Brush.verticalGradient(listOf(Color(0xFFF7DE95), Color(0xFF9A6A22))), RoundedCornerShape(20.dp)))
                        .clickable(onClickLabel = "View Captain's Log") { VoyageNav.open(VoyageScreen.LOG) }
                        .padding(horizontal = 22.dp, vertical = 10.dp),
                ) {
                    Text("View Captain's Log", color = RecapCream, fontWeight = FontWeight.Bold, fontStyle = FontStyle.Normal)
                }
            }
        }
        // pinned Back (stays reachable however far the recap is scrolled), on a soft shade so it reads over the art
        Box(
            Modifier.align(Alignment.TopStart).padding(start = 12.dp, top = 8.dp).size(44.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(Color.Black.copy(alpha = 0.38f))
                .clickable(onClickLabel = "Back", onClick = onBack),
            contentAlignment = Alignment.Center,
        ) {
            androidx.compose.material3.Icon(
                androidx.compose.material.icons.Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back",
                tint = if (com.nuvio.app.mugi.MugiAppStyle.modern) com.nuvio.app.mugi.MugiModern.Text else VoyageColors.Gold,
            )
        }
    }
}

/** Compact brass-edged panel: three numbers with dividers. */
@Composable
private fun RecapStatsPanel(metrics: List<RecapMetric>, accent: Color) {
    val shape = RoundedCornerShape(12.dp)
    if (com.nuvio.app.mugi.MugiAppStyle.modern) {
        // Modern: one graphite card, plain icons in the world's colour, a short accent line under each
        Row(
            Modifier.widthIn(max = 520.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(com.nuvio.app.mugi.MugiModern.Surface.copy(alpha = 0.92f))
                .border(1.dp, com.nuvio.app.mugi.MugiModern.Border, RoundedCornerShape(18.dp)).padding(vertical = 16.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            metrics.forEachIndexed { i, m ->
                if (i > 0) Box(Modifier.width(1.dp).height(64.dp).background(com.nuvio.app.mugi.MugiModern.Border))
                Column(Modifier.weight(1f).padding(horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    androidx.compose.material3.Icon(modernRecapIcon(m.label), null, tint = accent, modifier = Modifier.size(30.dp))
                    Spacer(Modifier.height(6.dp))
                    Text(m.value, color = com.nuvio.app.mugi.MugiModern.Text, fontWeight = FontWeight.Bold, fontSize = 22.sp, maxLines = 1)
                    Text(m.label, color = com.nuvio.app.mugi.MugiModern.Muted, fontSize = 12.sp, textAlign = TextAlign.Center, maxLines = 2, lineHeight = 14.sp)
                    Box(Modifier.padding(top = 6.dp).width(18.dp).height(2.dp).clip(RoundedCornerShape(1.dp)).background(accent))
                }
            }
        }
        return
    }
    Row(
        Modifier.widthIn(max = 520.dp).fillMaxWidth()
            .clip(shape)
            .background(Brush.verticalGradient(listOf(Color(0xF01A1410), Color(0xF00E0A08))))
            .border(2.dp, Brush.verticalGradient(listOf(Color(0xFFF7DE95), Color(0xFFB8862E), Color(0xFF6E4A18))), shape)
            .padding(3.dp)
            .border(0.75.dp, RecapGold.copy(alpha = 0.45f), RoundedCornerShape(9.dp))
            .padding(vertical = 12.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        metrics.forEachIndexed { i, m ->
            if (i > 0) Box(Modifier.width(1.dp).height(52.dp).background(Brush.verticalGradient(listOf(Color.Transparent, RecapGold.copy(alpha = 0.6f), Color.Transparent))))
            Column(Modifier.weight(1f).padding(horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Image(painterResource(m.icon), null, modifier = Modifier.size(24.dp))
                Text(m.value, color = RecapGold, fontFamily = VoyageSerif, fontWeight = FontWeight.Bold, fontSize = 22.sp, maxLines = 1)
                Text(m.label, color = RecapCream, fontSize = 11.sp, textAlign = TextAlign.Center, maxLines = 2, lineHeight = 13.sp)
                Box(Modifier.padding(top = 4.dp).width(18.dp).height(2.dp).clip(RoundedCornerShape(1.dp)).background(accent))
            }
        }
    }
}

/** Nothing yet in this period: a small ship and a nudge to start. */
@Composable
private fun RecapEmpty(title: String? = null, message: String) {
    Column(Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(top = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (com.nuvio.app.mugi.MugiAppStyle.modern) androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.AutoAwesome, null, tint = Color(0xFFFFBE32), modifier = Modifier.size(48.dp))
        else Image(painterResource(Res.drawable.sailing_ship_small), null, modifier = Modifier.size(width = 84.dp, height = 80.dp))
        Spacer(Modifier.height(6.dp))
        Text(title ?: if (com.nuvio.app.mugi.MugiAppStyle.modern) "Your voyage is just beginning." else "Your voyage awaits", color = if (com.nuvio.app.mugi.MugiAppStyle.modern) com.nuvio.app.mugi.MugiModern.Text else RecapGold, fontFamily = VoyageSerif, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        Spacer(Modifier.height(4.dp))
        Text(message, color = RecapCream.copy(alpha = 0.85f), fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 12.dp))
    }
}

/** Each mode keeps its own nautical background: ocean map (Watch), purple sea (Ani-Drama), library cabin (Read). */
@Composable
private fun RecapBackground(mode: VoyageMode) {
    if (com.nuvio.app.mugi.MugiAppStyle.modern) {
        // Modern: dark graphite with a few quiet orbit lines lit in the world's colour (static)
        val acc = mode.accent()
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize().mugiPage(com.nuvio.app.mugi.MugiModern.Background)) {
            val w = size.width; val h = size.height
            drawCircle(Brush.radialGradient(listOf(acc.copy(alpha = 0.22f), Color.Transparent), center = androidx.compose.ui.geometry.Offset(w, 0f), radius = w * 0.8f), radius = w * 0.8f, center = androidx.compose.ui.geometry.Offset(w, 0f))
            drawCircle(Brush.radialGradient(listOf(acc.copy(alpha = 0.18f), Color.Transparent), center = androidx.compose.ui.geometry.Offset(w, h), radius = w * 0.7f), radius = w * 0.7f, center = androidx.compose.ui.geometry.Offset(w, h))
            val orbit = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.2f)
            drawOval(acc.copy(alpha = 0.35f), topLeft = androidx.compose.ui.geometry.Offset(-w * 0.3f, h * 0.02f), size = androidx.compose.ui.geometry.Size(w * 1.6f, h * 0.22f), style = orbit)
            drawOval(acc.copy(alpha = 0.25f), topLeft = androidx.compose.ui.geometry.Offset(-w * 0.2f, h * 0.84f), size = androidx.compose.ui.geometry.Size(w * 1.5f, h * 0.24f), style = orbit)
            listOf(0.18f to 0.12f, 0.82f to 0.1f, 0.12f to 0.88f, 0.76f to 0.9f).forEach { (x, y) ->
                drawCircle(acc.copy(alpha = 0.8f), radius = 3f, center = androidx.compose.ui.geometry.Offset(w * x, h * y))
            }
        }
        return
    }
    val decorations = com.nuvio.app.mugi.MugiMotion.showDecorations()
    Box(Modifier.fillMaxSize().background(if (mode == VoyageMode.READ) Color(0xFF1A100A) else Color(0xFF061C25))) {
        if (decorations) {
            Image(
                painterResource(if (mode == VoyageMode.READ) Res.drawable.mugi_library_cabin else Res.drawable.watch_ocean_map),
                null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
        }
        // a wash for readability (purple for Ani-Drama)
        Box(
            Modifier.matchParentSize().background(
                when (mode) {
                    VoyageMode.ANI_DRAMA -> Color(0x8C2A0F45)
                    VoyageMode.READ -> Color(0x99140A04)
                    else -> Color(0x66030E14)
                },
            ),
        )
    }
}


private val RecapMonths = listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")

/** Year and month (1–12) of an epoch day (days since 1970-01-01). */
private fun recapYearMonth(epochDay: Long): Pair<Int, Int> {
    val z = epochDay + 719_468
    val era = (if (z >= 0) z else z - 146_096) / 146_097
    val doe = z - era * 146_097
    val yoe = (doe - doe / 1_460 + doe / 36_524 - doe / 146_096) / 365
    val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
    val mp = (5 * doy + 2) / 153
    val m = (if (mp < 10) mp + 3 else mp - 9).toInt()
    val y = (yoe + era * 400 + if (m <= 2) 1 else 0).toInt()
    return y to m
}


/** Modern Recap: plain symbols (film, TV, masks, clock, book). */
private fun modernRecapIcon(label: String): androidx.compose.ui.graphics.vector.ImageVector {
    val l = label.lowercase()
    return when {
        "film" in l -> androidx.compose.material.icons.Icons.Rounded.Movie
        "anime" in l -> androidx.compose.material.icons.Icons.Rounded.AutoAwesome
        "drama" in l -> androidx.compose.material.icons.Icons.Rounded.TheaterComedy
        "chapter" in l -> androidx.compose.material.icons.Icons.AutoMirrored.Rounded.MenuBook
        "book" in l -> androidx.compose.material.icons.Icons.Rounded.LibraryBooks
        "time" in l -> androidx.compose.material.icons.Icons.Rounded.Schedule
        else -> androidx.compose.material.icons.Icons.Rounded.Tv
    }
}
