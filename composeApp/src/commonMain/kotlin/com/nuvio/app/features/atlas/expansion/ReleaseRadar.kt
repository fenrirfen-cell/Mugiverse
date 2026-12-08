package com.nuvio.app.features.atlas.expansion

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.nuvio.app.features.anidrama.AniDramaDiskCache
import com.nuvio.app.features.anidrama.AniDramaTime
import com.nuvio.app.features.atlas.AtlasFranchise
import com.nuvio.app.features.atlas.AtlasRelation
import com.nuvio.app.features.atlas.AtlasRepository
import com.nuvio.app.features.atlas.AtlasStatus
import com.nuvio.app.features.atlas.AtlasStore
import com.nuvio.app.features.home.MetaPreview
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

enum class RadarCategory(val label: String) { ADAPTATIONS("Adaptations"), SEQUELS("Sequels & movies"), RETURNS("Returns & new episodes"), STREAMING("Streaming now") }

/** Different kinds of "when" stay different: nothing partial is turned into a day. */
enum class RadarWhen(val label: String) { AVAILABLE("Available now"), EXACT("Date"), MONTH("Month only"), YEAR("Year only"), ANNOUNCED("Announced · no date") }

data class RadarEntry(
    val key: String,
    val franchiseKey: String,
    val franchiseTitle: String,
    val title: String,
    val poster: String?,
    val category: RadarCategory,
    val whenKind: RadarWhen,
    /** As the source states it. */
    val dateText: String?,
    val sortKey: String,
    val detail: String,
    val source: String,
    val openId: String?,
    val openType: String?,
    val aniListId: Int? = null,
    val malId: Int? = null,
)

/**
 * Pure part of Release Radar (unit-tested): followed franchises → upcoming / just-released entries.
 * Exact dates, month-only, year-only and announced-only stay distinct; recent releases (last 21 days)
 * you haven't watched are "Available now". Dates are release dates from TMDB / AniList — never
 * streaming dates.
 */
fun radarFromAtlas(franchises: List<AtlasFranchise>, follows: Set<String>, today: String): List<RadarEntry> {
    val recent = AniDramaTime.addDays(today, -21)
    return franchises.filter { it.key in follows }.flatMap { f ->
        f.entries.mapNotNull { e ->
            val upcoming = e.status == AtlasStatus.UPCOMING || (e.status == AtlasStatus.UNKNOWN && e.dateText != null)
            val justOut = e.status == AtlasStatus.NOT_STARTED && e.date != null && e.date in recent..today
            if (!upcoming && !justOut) return@mapNotNull null
            val w = when {
                justOut -> RadarWhen.AVAILABLE
                e.date != null -> RadarWhen.EXACT
                e.dateText != null && Regex("[A-Za-z]{3} \\d{4}").matches(e.dateText) -> RadarWhen.MONTH
                e.dateText != null && Regex("\\d{4}").matches(e.dateText) -> RadarWhen.YEAR
                else -> RadarWhen.ANNOUNCED
            }
            val cat = when {
                f.key.startsWith("tmdb:tv:") -> RadarCategory.RETURNS
                else -> RadarCategory.SEQUELS
            }
            RadarEntry(
                key = e.key, franchiseKey = f.key, franchiseTitle = f.title, title = e.title, poster = e.poster ?: f.poster,
                category = cat, whenKind = w, dateText = e.date ?: e.dateText,
                sortKey = e.date ?: e.dateText?.let { t -> Regex("\\d{4}").find(t)?.value?.let { "$it-99" } } ?: "9999",
                detail = listOfNotNull(
                    if (e.relation == AtlasRelation.SEASON) "Season" else e.relation.label,
                    e.detail,
                    if (f.kind == "Movies") "release date, not a streaming date" else null,
                ).joinToString(" · "),
                source = e.source.label, openId = e.openId, openType = e.openType, aniListId = e.aniListId, malId = e.malId,
            )
        }
    }.sortedBy { it.sortKey }
}

private object RadarSources {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }

    @Serializable data class NextEp(
        @SerialName("air_date") val airDate: String? = null,
        @SerialName("season_number") val season: Int = 0,
        @SerialName("episode_number") val episode: Int = 0,
    )
    @Serializable data class Show(@SerialName("next_episode_to_air") val next: NextEp? = null, val name: String? = null)

    /** Next episode of followed TMDB shows (TMDB's own next_episode_to_air; same cache as Atlas). */
    suspend fun nextEpisodes(franchises: List<AtlasFranchise>, today: String): List<RadarEntry> =
        franchises.filter { it.key.startsWith("tmdb:tv:") }.take(15).mapNotNull { f ->
            val id = f.key.removePrefix("tmdb:tv:")
            val show = runCatching { json.decodeFromString<Show>(AtlasUniverseRepository.tmdbText("tv/$id", 12 * AniDramaDiskCache.HOUR) ?: return@mapNotNull null) }.getOrNull()
            val n = show?.next ?: return@mapNotNull null
            val d = n.airDate?.takeIf { Regex("\\d{4}-\\d{2}-\\d{2}").matches(it) && it >= today } ?: return@mapNotNull null
            RadarEntry(
                key = "tmdb:tv:$id:next:${n.season}:${n.episode}", franchiseKey = f.key, franchiseTitle = f.title,
                title = "Season ${n.season} · episode ${n.episode}", poster = f.poster, category = RadarCategory.RETURNS,
                whenKind = RadarWhen.EXACT, dateText = d, sortKey = d, detail = "Next episode (air date)", source = "TMDB",
                openId = "tmdb:$id", openType = "series",
            )
        }

    /** Upcoming anime adaptations / spin-offs of followed anime franchises, as AniList relations state them. */
    suspend fun adaptations(franchises: List<AtlasFranchise>, today: String): List<RadarEntry> =
        franchises.filter { it.key.startsWith("anilist:") }.take(6).flatMap { f ->
            val u = runCatching { AtlasUniverseRepository.universe(f.seed()) }.getOrNull() ?: return@flatMap emptyList()
            val known = f.entries.map { it.key }.toSet()
            u.nodes.values.filter { n ->
                !n.kind.reading && n.key !in known && (n.releaseStatus == "NOT_YET_RELEASED" || (n.date != null && n.date > today))
            }.map { n ->
                val w = when (n.precision) {
                    DatePrecision.DAY -> RadarWhen.EXACT
                    DatePrecision.MONTH -> RadarWhen.MONTH
                    DatePrecision.YEAR -> RadarWhen.YEAR
                    DatePrecision.NONE -> RadarWhen.ANNOUNCED
                }
                val via = u.links.firstOrNull { it.to == n.key || it.from == n.key }?.type?.label
                RadarEntry(
                    key = n.key, franchiseKey = f.key, franchiseTitle = f.title, title = n.title, poster = n.cover,
                    category = RadarCategory.ADAPTATIONS, whenKind = w, dateText = n.dateText,
                    sortKey = n.date ?: n.dateText?.let { t -> Regex("\\d{4}").find(t)?.value?.let { "$it-99" } } ?: "9999",
                    detail = listOfNotNull(via, n.format).joinToString(" · "), source = "AniList",
                    openId = n.openId, openType = n.openType, aniListId = n.aniListId, malId = n.malId,
                )
            }
        }

    /**
     * Official streaming availability now (JustWatch via TMDB), for released entries of followed movie /
     * TV franchises you haven't finished; your country and picked services apply. ≤ 8 lookups, cached.
     */
    suspend fun streaming(franchises: List<AtlasFranchise>): List<RadarEntry> {
        val region = com.nuvio.app.mugi.MugiServices.region()
        val picked = com.nuvio.app.mugi.MugiServices.selected.value
        val candidates = franchises.flatMap { f ->
            f.entries.filter { it.status == AtlasStatus.NOT_STARTED && it.source == com.nuvio.app.features.atlas.AtlasSource.TMDB }
                .map { f to it }
        }.distinctBy { it.second.openId }.take(8)
        return candidates.mapNotNull { (f, e) ->
            val tmdbId = e.openId.removePrefix("tmdb:").toIntOrNull() ?: return@mapNotNull null
            val offers = runCatching { com.nuvio.app.mugi.MugiServices.availability(if (e.openType == "movie") "movie" else "tv", tmdbId, region) }.getOrDefault(emptyList())
                .filter { it.kind == "Subscription" || it.kind == "Free" || it.kind == "With ads" }
                .filter { picked.isEmpty() || it.provider.id in picked }
            if (offers.isEmpty()) return@mapNotNull null
            RadarEntry(
                key = "stream:${e.openId}", franchiseKey = f.key, franchiseTitle = f.title, title = if (f.kind == "Movies") e.title else f.title,
                poster = e.poster ?: f.poster, category = RadarCategory.STREAMING, whenKind = RadarWhen.AVAILABLE, dateText = null, sortKey = "0000",
                detail = "On " + offers.map { it.provider.name }.distinct().take(3).joinToString(", ") + " in $region",
                source = "JustWatch via TMDB", openId = e.openId, openType = e.openType,
            )
        }
    }
}

/**
 * Release Radar (Calendar + Alerts): what's coming for franchises you follow — seasons, next episodes,
 * sequels and movies, anime adaptations — plus official streaming availability now. Reminders reuse
 * Atlas's follow alerts and the existing notification settings (one alert system); only exact future
 * dates can remind. Library titles are not part of the Cinema Radar; the Secret Library never is.
 */
@Composable
internal fun ReleaseRadar(onlyFranchise: String?, onBack: () -> Unit, onOpen: (MetaPreview) -> Unit) {
    val state by AtlasRepository.state.collectAsState()
    val store by AtlasStore.data.collectAsState()
    val x by AtlasXStore.data.collectAsState()
    val scope = rememberCoroutineScope()
    var extra by remember { mutableStateOf<List<RadarEntry>>(emptyList()) }
    var loadingExtra by remember { mutableStateOf(false) }
    var category by remember { mutableStateOf<RadarCategory?>(null) }
    var only by remember { mutableStateOf(onlyFranchise) }
    LaunchedEffect(Unit) {
        AtlasStore.ensureProfile(com.nuvio.app.features.profiles.ProfileRepository.activeProfileId)
        if (state.franchises.isEmpty()) runCatching { AtlasRepository.load() }
    }
    val followed = state.franchises.filter { it.key in store.follows }
    LaunchedEffect(followed.map { it.key }) {
        if (followed.isEmpty()) return@LaunchedEffect
        loadingExtra = true
        val today = AniDramaTime.todayIso()
        extra = runCatching {
            RadarSources.nextEpisodes(followed, today) + RadarSources.adaptations(followed, today) + RadarSources.streaming(followed)
        }.getOrDefault(emptyList())
        loadingExtra = false
    }
    val today = AniDramaTime.todayIso()
    val all = remember(state.franchises, store.follows, extra, x.radarHidden) {
        (radarFromAtlas(state.franchises, store.follows, today) + extra).distinctBy { it.key }.filter { it.key !in x.radarHidden }
    }
    XPage(
        "Release Radar", onBack, subtitle = "Franchises you follow",
        onRefresh = { scope.launch { runCatching { AtlasRepository.load(force = true) } } }, refreshing = state.loading || loadingExtra,
    ) {
        when {
            state.loading && state.franchises.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = X.Accent) }
            followed.isEmpty() -> Note(
                "You're not following any franchise yet. In Atlas, tap Follow on a franchise and its seasons, sequels, adaptations and " +
                    "streaming news show up here.",
                Modifier.padding(top = 16.dp),
            )
            else -> {
                val shown = all.filter { (category == null || it.category == category) && (only == null || it.franchiseKey == only) }
                LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
                    item(key = "chips") {
                        ChipRow {
                            XChip("All", category == null) { category = null }
                            RadarCategory.entries.forEach { c ->
                                val n = all.count { it.category == c && (only == null || it.franchiseKey == only) }
                                if (n > 0) XChip("${c.label} ($n)", category == c) { category = if (category == c) null else c }
                            }
                        }
                        if (only != null) Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Only ${followed.firstOrNull { it.key == only }?.title ?: "one franchise"}", color = X.Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
                            GhostButton("Show all") { only = null }
                        }
                        Note("Reminders use your release notification setting and permission. Only exact dates can remind; month, year and announced dates are never turned into a day.")
                    }
                    if (shown.isEmpty()) item(key = "empty") {
                        Note(if (loadingExtra) "Looking for news…" else "Nothing new or announced right now.", Modifier.padding(top = 8.dp))
                    }
                    RadarCategory.entries.forEach { c ->
                        val list = shown.filter { it.category == c }
                        if (list.isNotEmpty()) {
                            item(key = "h-$c") { SectionTitle("${c.label} (${list.size})") }
                            items(list, key = { "r-" + it.key }) { e -> RadarRow(e, today, x, onOpen, onBack) }
                        }
                    }
                    item(key = "foot") {
                        Note(
                            "Dates: TMDB and AniList (release dates, not streaming dates). Streaming now: JustWatch via TMDB for " +
                                "${com.nuvio.app.mugi.MugiServices.region()}${if (com.nuvio.app.mugi.MugiServices.selected.value.isNotEmpty()) " on your services" else ""}; " +
                                "that's official availability, separate from your add-on sources.",
                            Modifier.padding(top = 8.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RadarRow(e: RadarEntry, today: String, x: AtlasXStore.Data, onOpen: (MetaPreview) -> Unit, close: () -> Unit) {
    val remindable = e.whenKind == RadarWhen.EXACT && e.dateText != null && e.dateText > today && !e.key.startsWith("stream:") &&
        !e.key.contains(":next:") && e.category != RadarCategory.ADAPTATIONS
    val muted = e.key in x.radarMuted
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp).clip(RoundedCornerShape(14.dp)).background(X.Glass)
            .clickable(onClickLabel = "Open ${e.title}") {
                val p = when {
                    e.aniListId != null -> com.nuvio.app.features.anidrama.atlasAniListPreview(e.aniListId, e.malId, e.openType == "movie", e.title, e.poster)
                    e.openId != null -> MetaPreview(id = e.openId, type = e.openType ?: "series", name = e.title, poster = e.poster)
                    else -> null
                }
                if (p != null) {
                    AtlasXNav.close(); close()
                    com.nuvio.app.features.atlas.AtlasNav.open.value = false
                    onOpen(p)
                }
            }
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(width = 54.dp, height = 78.dp).clip(RoundedCornerShape(8.dp)).background(X.Glass)) {
            if (e.poster != null) AsyncImage(model = e.poster, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(e.franchiseTitle, color = X.Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(e.title, color = X.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(e.detail, color = X.Muted, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Tag(
                    when (e.whenKind) {
                        RadarWhen.EXACT -> prettyDate(e.dateText)
                        RadarWhen.MONTH, RadarWhen.YEAR -> "${e.dateText} · ${e.whenKind.label.lowercase()}"
                        else -> e.whenKind.label
                    },
                    if (e.whenKind == RadarWhen.AVAILABLE) X.Good else X.Accent,
                )
                Spacer(Modifier.width(6.dp))
                Text(e.source, color = X.Muted, fontSize = 10.sp)
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            if (remindable) Switch(
                checked = !muted,
                onCheckedChange = { on ->
                    AtlasXStore.update { d -> d.copy(radarMuted = if (on) d.radarMuted - e.key else d.radarMuted + e.key) }
                    AtlasAlerts.publish()
                },
                colors = SwitchDefaults.colors(checkedThumbColor = X.OnAccent, checkedTrackColor = X.Accent, uncheckedTrackColor = X.Border),
                modifier = Modifier.semantics { contentDescription = if (muted) "Reminder off for ${e.title}" else "Reminder on for ${e.title}" },
            )
            Text(
                "Dismiss", color = X.Muted, fontSize = 12.sp,
                modifier = Modifier.defaultMinSize(minHeight = 40.dp).clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClickLabel = "Dismiss ${e.title}") {
                        AtlasXStore.update { d -> d.copy(radarHidden = d.radarHidden + e.key) }
                        AtlasAlerts.publish()
                    }.padding(10.dp),
            )
        }
    }
}

/** Calendar header / Alerts menu entry point. */
@Composable
fun ReleaseRadarButton(modifier: Modifier = Modifier) {
    Text(
        "Release Radar", color = X.Accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
        modifier = modifier.defaultMinSize(minHeight = 48.dp).clip(RoundedCornerShape(50))
            .clickable(role = Role.Button, onClickLabel = "Open Release Radar") { AtlasXNav.open(AtlasXScreen.Radar()) }
            .padding(horizontal = 14.dp, vertical = 13.dp),
    )
}

/** Count for the Alerts menu: upcoming exact dates in the next 30 days of followed franchises (local data only). */
fun radarSoonCount(): Int {
    val state = AtlasRepository.state.value
    if (state.franchises.isEmpty()) return 0
    val today = AniDramaTime.todayIso()
    val soon = AniDramaTime.addDays(today, 30)
    val hidden = AtlasXStore.data.value.radarHidden
    return radarFromAtlas(state.franchises, AtlasStore.data.value.follows, today)
        .count { it.key !in hidden && (it.whenKind == RadarWhen.AVAILABLE || (it.whenKind == RadarWhen.EXACT && it.dateText != null && it.dateText <= soon)) }
}

/** The Alerts menu row (Modern): Release Radar with how many releases are close. */
@Composable
fun RadarAlertsRow(onOpened: () -> Unit) {
    val count = remember { radarSoonCount() }
    Row(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClickLabel = "Open Release Radar") { onOpened(); AtlasXNav.open(AtlasXScreen.Radar()) }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Release Radar", color = X.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(if (count > 0) "$count out now or within 30 days" else "Franchises you follow", color = X.Muted, fontSize = 11.sp)
        }
        Text("›", color = X.Accent, fontSize = 20.sp)
    }
}
