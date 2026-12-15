package com.nuvio.app.voyage

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.LocalMovies
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.TheaterComedy
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.app.features.watched.WatchedItem
import com.nuvio.app.mugi.MugiGlass
import com.nuvio.app.mugi.MugiModern

/**
 * Captain's Log, Modern (r734 handoff p.3 / mockup p.5). Cinema only: reading never counts here.
 * Category = All · Movies · TV Shows · Anime · Asian Drama (as in Cinema); period = Week · Month · Year · All time.
 * Every number says what it counts and over which period; recorded player time and history counts are labelled apart.
 */
enum class LogCategory(val label: String) { ALL("All"), MOVIES("Movies"), TV("TV Shows"), ANIME("Anime"), DRAMA("Asian Drama") }

/** Which Cinema category a watched row belongs to (same rules as watchSplit / Media DNA). */
internal fun logCategoryOf(id: String, type: String?, isEpisode: Boolean, dramaIds: Set<String>): LogCategory {
    val drama = id in dramaIds || VoyageDramas.isDrama(id)
    val anime = !drama && (voyageModeForWatch(id, type) == VoyageMode.ANI_DRAMA || VoyageDramas.isAnime(id))
    return when {
        anime -> LogCategory.ANIME
        drama -> LogCategory.DRAMA
        type.equals("movie", true) && !isEpisode -> LogCategory.MOVIES
        else -> LogCategory.TV
    }
}

private fun WatchedItem.isEp(): Boolean = !type.equals("movie", true) && (season != null && episode != null || !videoId.isNullOrBlank())

data class LogActivity(
    val movies: Int, val tvEpisodes: Int, val animeEpisodes: Int, val dramaEpisodes: Int, val animeMovies: Int,
    /** Recorded player minutes in the period, for the categories the log can tell apart. */
    val recordedMinutes: Long,
    val currentStreak: Int, val bestStreak: Int,
    /** Last 7 local days of recorded minutes (oldest first). */
    val lastWeek: List<Pair<Long, Long>>,
)

/** Pure: the Log's counts for [category] over [range] (reading excluded). */
internal fun logActivity(inputs: VoyageInputs, category: LogCategory, range: VoyageRange, dramaIds: Set<String>): LogActivity {
    val day = VoyageBridge.localDay
    val start = VoyageBridge.rangeStartDay(range)
    fun inRange(ms: Long) = ms > 0 && (start == null || day(ms) >= start)
    fun ok(c: LogCategory) = category == LogCategory.ALL || c == category
    val cat = HashMap<String, LogCategory>()
    fun catOf(w: WatchedItem) = logCategoryOf(w.id, w.type, w.isEp(), dramaIds)
    val rows = inputs.watched.filter { inRange(it.markedAtEpochMs) }
    val byCat = rows.groupBy { catOf(it) }
    // the player log keeps two totals per day: Movies & TV, and Anime & Asian Drama
    fun logMinutes(v: Pair<Long, Long>) = when (category) {
        LogCategory.ALL -> v.first + v.second
        LogCategory.MOVIES, LogCategory.TV -> v.first
        LogCategory.ANIME, LogCategory.DRAMA -> v.second
    }
    val recorded = inputs.watchLog.filterKeys { start == null || it >= start }.values.sumOf { logMinutes(it) }
    // streak days: watched marks, progress updates and recorded play, all in this category; never reading
    val days = HashSet<Long>()
    inputs.watched.forEach { w -> if (w.markedAtEpochMs > 0 && ok(catOf(w))) days += day(w.markedAtEpochMs) }
    inputs.progress.forEach { p ->
        if (p.lastUpdatedEpochMs > 0) {
            val c = cat.getOrPut(p.parentMetaId) { logCategoryOf(p.parentMetaId, p.parentMetaType, p.parentMetaType != "movie", dramaIds) }
            if (ok(c)) days += day(p.lastUpdatedEpochMs)
        }
    }
    inputs.watchLog.forEach { (d, v) -> if (logMinutes(v) > 0) days += d }
    val today = day(nowMs())
    val (cur, best) = streaks(days.filter { it <= today }.toSet())
    return LogActivity(
        movies = byCat[LogCategory.MOVIES].orEmpty().count { !it.isEp() }.takeIf { ok(LogCategory.MOVIES) } ?: 0,
        tvEpisodes = byCat[LogCategory.TV].orEmpty().count { it.isEp() }.takeIf { ok(LogCategory.TV) } ?: 0,
        animeEpisodes = byCat[LogCategory.ANIME].orEmpty().count { it.isEp() }.takeIf { ok(LogCategory.ANIME) } ?: 0,
        dramaEpisodes = byCat[LogCategory.DRAMA].orEmpty().count { it.isEp() }.takeIf { ok(LogCategory.DRAMA) } ?: 0,
        animeMovies = byCat[LogCategory.ANIME].orEmpty().count { !it.isEp() }.takeIf { ok(LogCategory.ANIME) } ?: 0,
        recordedMinutes = recorded,
        currentStreak = cur, bestStreak = best,
        lastWeek = (6 downTo 0).map { back -> (today - back).let { d -> d to (inputs.watchLog[d]?.let { logMinutes(it) } ?: 0L) } },
    )
}

private fun periodCaption(range: VoyageRange): String = when (range) {
    VoyageRange.WEEK -> "This week (since Monday)"
    VoyageRange.MONTH -> "This month"
    VoyageRange.YEAR -> "This year"
    VoyageRange.ALL -> "All time"
}

private fun timeLabel(category: LogCategory): String = when (category) {
    LogCategory.ALL -> "Recorded watch time"
    LogCategory.MOVIES, LogCategory.TV -> "Recorded time · Movies & TV"
    LogCategory.ANIME, LogCategory.DRAMA -> "Recorded time · Anime & Asian Drama"
}

@Composable
internal fun ModernCaptainsLog(onBack: () -> Unit, bottom: Dp) {
    val inputs = rememberInputs()
    var category by remember { mutableStateOf(LogCategory.ALL) }
    var range by remember { mutableStateOf(VoyageRange.WEEK) }
    var how by remember { mutableStateOf(false) }
    val showReading = LocalShowReading.current
    val dramaIds = rememberDramaIds(inputs)
    val act = remember(inputs, category, range, dramaIds) { logActivity(inputs, category, range, dramaIds) }
    val board = remember(inputs) { bountyBoard(inputs).filter { !it.definition.isReading() } }
    // time of day, top genre and completion for the same category and period (computed off the main thread)
    val dna by produceState<com.nuvio.app.features.atlas.expansion.MediaDnaResult?>(null, inputs, category, range, dramaIds) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val hourCache = HashMap<Long, Long>()
            val watched = inputs.watched.filter { category == LogCategory.ALL || logCategoryOf(it.id, it.type, it.isEp(), dramaIds) == category }
            com.nuvio.app.features.atlas.expansion.mediaDna(
                watched = watched,
                progress = inputs.progress.filter { category == LogCategory.ALL || logCategoryOf(it.parentMetaId, it.parentMetaType, it.parentMetaType != "movie", dramaIds) == category },
                watchLog = emptyMap(), library = inputs.library, read = null,
                isPrivateBook = { true },
                isAnime = { id, type -> logCategoryOf(id, type, true, dramaIds) == LogCategory.ANIME },
                isDrama = { it in dramaIds || VoyageDramas.isDrama(it) },
                range = com.nuvio.app.features.atlas.expansion.DnaRange.ALL, now = nowMs(), localDay = VoyageBridge.localDay,
                hourOf = { ms ->
                    val d = VoyageBridge.localDay(ms)
                    val st = hourCache.getOrPut(d) {
                        com.nuvio.app.features.anidrama.AniDramaTime.localStartOfDayMs(com.nuvio.app.features.anidrama.AniDramaTime.isoFromEpochDay(d))
                    }
                    (((ms - st) / 3_600_000L).coerceIn(0, 23)).toInt()
                },
                fromDayOverride = VoyageBridge.rangeStartDay(range), useOverride = true,
            )
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottom + 24.dp)) {
        item(key = "head") {
            VoyageFramedHeader("Captain's Log", onBack)
            // the one privacy note (r734 p.3): Cinema stats never include reading
            Row(Modifier.padding(start = 20.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("🔒", fontSize = 12.sp)
                Spacer(Modifier.width(6.dp))
                Text(
                    if (showReading) "Watching only · Reading stays in Library" else "Watching only · Reading is private",
                    color = MugiModern.Muted, fontSize = 13.sp, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                )
            }
        }
        item(key = "filters") {
            Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LogChipRow(LogCategory.entries.map { it.label }, category.ordinal) { category = LogCategory.entries[it] }
                LogChipRow(VoyageRange.entries.map { if (it == VoyageRange.ALL) "All time" else it.label }, range.ordinal) { range = VoyageRange.entries[it] }
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LogShortcut("Voyage Recap", Icons.Outlined.BarChart, Modifier.weight(1f)) { VoyageNav.open(VoyageScreen.RECAP) }
                    LogShortcut("Voyage Map", Icons.Outlined.Map, Modifier.weight(1f)) { VoyageNav.open(VoyageScreen.MAP) }
                    LogShortcut("Log Pose", Icons.Outlined.Explore, Modifier.weight(1f)) { VoyageNav.open(VoyageScreen.LOG_POSE) }
                }
            }
        }
        item(key = "activity") {
            LogCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Watch activity", color = MugiModern.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text(periodCaption(range), color = MugiModern.Muted, fontSize = 12.sp)
                }
                Spacer(Modifier.height(8.dp))
                val lines = buildList {
                    if (category == LogCategory.ALL || category == LogCategory.TV) add(Triple(Icons.Outlined.Tv, act.tvEpisodes, if (act.tvEpisodes == 1) "TV episode" else "TV episodes"))
                    if (category == LogCategory.ALL || category == LogCategory.DRAMA) add(Triple(Icons.Outlined.TheaterComedy, act.dramaEpisodes, if (act.dramaEpisodes == 1) "Asian Drama episode" else "Asian Drama episodes"))
                    if (category == LogCategory.ALL || category == LogCategory.ANIME) {
                        add(Triple(Icons.Outlined.AutoAwesome, act.animeEpisodes, if (act.animeEpisodes == 1) "Anime episode" else "Anime episodes"))
                        if (act.animeMovies > 0) add(Triple(Icons.Outlined.LocalMovies, act.animeMovies, if (act.animeMovies == 1) "Anime movie finished" else "Anime movies finished"))
                    }
                    if (category == LogCategory.ALL || category == LogCategory.MOVIES) add(Triple(Icons.Outlined.Movie, act.movies, if (act.movies == 1) "Movie finished" else "Movies finished"))
                }
                // All: only the kinds with something in this period (all four when the period is empty)
                val shown = if (category == LogCategory.ALL && lines.any { it.second > 0 }) lines.filter { it.second > 0 } else lines
                shown.forEach { (icon, n, label) ->
                    Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(icon, null, tint = MugiModern.Muted, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(12.dp))
                        Text("$n", color = MugiModern.Text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text("  $label", color = MugiModern.Text, fontSize = 14.sp)
                    }
                }
                Text("Counted from your watch history (titles and episodes marked watched).", color = MugiModern.Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                Box(Modifier.fillMaxWidth().padding(vertical = 10.dp).height(1.dp).background(MugiModern.Border))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Schedule, null, tint = MugiModern.Muted, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(formatMinutes(act.recordedMinutes), color = MugiModern.Text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(timeLabel(category), color = MugiModern.Muted, fontSize = 11.sp)
                            Icon(
                                Icons.AutoMirrored.Outlined.HelpOutline, "How it's calculated", tint = MugiModern.Muted,
                                modifier = Modifier.padding(start = 4.dp).size(14.dp).clickable(role = Role.Button) { how = !how },
                            )
                        }
                    }
                    Box(Modifier.width(1.dp).height(36.dp).background(MugiModern.Border))
                    Spacer(Modifier.width(12.dp))
                    Icon(Icons.Outlined.CalendarMonth, null, tint = MugiModern.Muted, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${act.bestStreak} ${if (act.bestStreak == 1) "day" else "days"}", color = MugiModern.Text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        Text("Best streak · now ${act.currentStreak}", color = MugiModern.Muted, fontSize = 11.sp)
                    }
                }
            }
        }
        item(key = "chart") {
            LogCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Activity", color = MugiModern.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text("Last 7 days · recorded minutes", color = MugiModern.Muted, fontSize = 12.sp)
                }
                Spacer(Modifier.height(10.dp))
                LogMinutesChart(act.lastWeek)
            }
        }
        item(key = "when") {
            val d = dna
            LogCard {
                Text("When you watch", color = MugiModern.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                when {
                    d == null -> Text("Working it out…", color = MugiModern.Muted, fontSize = 13.sp)
                    d.events == 0 -> Text("Nothing marked watched in this period yet.", color = MugiModern.Muted, fontSize = 13.sp)
                    else -> {
                        // night first, as in the mockup
                        val order = listOf("Night (22–5)", "Morning (5–12)", "Evening (17–22)", "Afternoon (12–17)")
                        order.mapNotNull { k -> d.dayparts.firstOrNull { it.label == k } ?: com.nuvio.app.features.atlas.expansion.DnaShare(k, 0, 0) }
                            .forEach { LogShareBar(it.label, it.percent) }
                        d.weekendPercent?.let { Text("$it% on weekends", color = MugiModern.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp)) }
                    }
                }
            }
        }
        item(key = "genre-completion") {
            val d = dna
            if (d != null && d.events > 0) LogCard {
                val top = d.genres.firstOrNull { it.label != "Other" }
                Text(
                    top?.let { "Top genre: ${it.label}" } ?: "Top genre: not enough genre data yet",
                    color = MugiModern.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                )
                top?.let { Text("${it.percent}% of titles with genre data · ${d.genreCoverage.first} of ${d.genreCoverage.second} titles", color = MugiModern.Muted, fontSize = 12.sp) }
                Spacer(Modifier.height(8.dp))
                Text("Completion", color = MugiModern.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "Movies finished: ${d.moviesFinished} · Shows with episodes watched: ${d.seriesStarted} · Unfinished: ${d.unfinishedNow}",
                    color = MugiModern.Text, fontSize = 13.sp,
                )
            }
        }
        item(key = "how") {
            Text(
                if (how) "Hide how it's calculated" else "How it's calculated", color = com.nuvio.app.mugi.MugiAether.Accent, fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 12.dp).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { how = !how }.padding(8.dp),
            )
            if (how) Text(
                "Counts come from your watch history: titles and episodes marked watched in the period. Recorded time is what the player " +
                    "logged while playing, never estimated; it keeps two daily totals (Movies & TV, and Anime & Asian Drama), so Movies and " +
                    "TV Shows share one total, as do Anime and Asian Drama. Week starts on Monday; the chart always shows the last 7 days. " +
                    "Streaks count days with a watched mark, a progress update or recorded play in this category. Reading is never counted " +
                    "in Cinema stats. Nothing here leaves the phone.",
                color = MugiModern.Muted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
        }
        item(key = "bounties") { ModernBountiesCard(board.count { it.unlocked }, board.size) }
        item(key = "media-dna") { com.nuvio.app.features.atlas.expansion.MediaDnaSection(inputs, showReading = false, statsInLog = true) }
    }
}

@Composable
private fun LogCard(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(16.dp))
            .background(MugiGlass.Smoke).border(1.dp, MugiGlass.Edge, RoundedCornerShape(16.dp)).padding(16.dp),
        content = content,
    )
}

@Composable
private fun LogChipRow(labels: List<String>, selected: Int, onPick: (Int) -> Unit) {
    val accent = com.nuvio.app.mugi.MugiAether.Accent
    androidx.compose.foundation.lazy.LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(labels.size) { i ->
            val on = i == selected
            Box(
                Modifier.heightIn(min = 36.dp).clip(RoundedCornerShape(50))
                    .background(if (on) androidx.compose.ui.graphics.SolidColor(accent) else MugiGlass.Smoke)
                    .border(1.dp, if (on) androidx.compose.ui.graphics.SolidColor(accent) else MugiGlass.Edge, RoundedCornerShape(50))
                    .clickable(role = Role.Tab, onClickLabel = labels[i]) { onPick(i) }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(labels[i], color = if (on) Color(0xFF06222E) else MugiModern.Text, fontSize = 14.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
            }
        }
    }
}

@Composable
private fun LogShortcut(label: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.heightIn(min = 52.dp).clip(RoundedCornerShape(12.dp)).background(MugiGlass.Smoke)
            .border(1.dp, MugiGlass.Edge, RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MugiModern.Text, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, color = MugiModern.Text, fontSize = 13.sp, lineHeight = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun LogShareBar(label: String, percent: Int) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).semantics(mergeDescendants = true) { contentDescription = "$label $percent percent" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = MugiModern.Text, fontSize = 13.sp, modifier = Modifier.width(128.dp), maxLines = 1)
        Box(Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(50)).background(MugiModern.Border)) {
            Box(Modifier.fillMaxWidth(percent / 100f).fillMaxHeight().clip(RoundedCornerShape(50)).background(com.nuvio.app.mugi.MugiAether.Accent))
        }
        Text("$percent%", color = MugiModern.Muted, fontSize = 12.sp, textAlign = TextAlign.End, modifier = Modifier.width(44.dp))
    }
}

/** Last 7 days in recorded minutes: bars scale to the busiest day, so a 14-minute day is still visible. */
@Composable
private fun LogMinutesChart(days: List<Pair<Long, Long>>) {
    val max = (days.maxOfOrNull { it.second } ?: 0L).coerceAtLeast(1L)
    val labels = listOf("M", "T", "W", "T", "F", "S", "S")
    val empty = days.all { it.second <= 0 }
    Box(Modifier.fillMaxWidth().height(120.dp)) {
        Row(Modifier.fillMaxSize().padding(bottom = 18.dp), verticalAlignment = Alignment.Bottom) {
            days.forEach { (_, m) ->
                Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                    if (m > 0) {
                        Text(formatMinutes(m), color = MugiModern.Muted, fontSize = 10.sp, maxLines = 1, softWrap = false)
                        Box(
                            Modifier.padding(top = 2.dp).width(16.dp).fillMaxHeight((m.toFloat() / max).coerceIn(0.06f, 0.8f))
                                .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)).background(com.nuvio.app.mugi.MugiAether.Accent),
                        )
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().align(Alignment.BottomCenter)) {
            days.forEach { (d, _) ->
                Text(labels[weekdayOf(d)], color = MugiModern.Muted, fontSize = 11.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            }
        }
        if (empty) Text(
            "No recorded watch time in the last 7 days", color = MugiModern.Muted, fontSize = 13.sp,
            textAlign = TextAlign.Center, modifier = Modifier.align(Alignment.Center),
        )
    }
}
