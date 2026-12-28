package com.nuvio.app.features.atlas.expansion

import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.foundation.border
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

/**
 * Pure (unit-tested): works followed from Reading Atlas → Release Radar entries. Announced works keep the precision
 * the catalog states (exact / month / year / announced); released anime are "Available now". Books open in the
 * Library (by their exact catalog id), anime in Cinema.
 */
fun radarFromReading(follows: Collection<AtlasXStore.ReadingFollow>, today: String): List<RadarEntry> = follows.mapNotNull { f ->
    val released = f.status == "RELEASING" || f.status == "FINISHED"
    if (released && !f.isAnime) return@mapNotNull null // a released book is in your sources, not on a radar
    val exact = f.dateText?.takeIf { Regex("\\d{4}-\\d{2}-\\d{2}").matches(it) }
    val w = when {
        released -> RadarWhen.AVAILABLE
        exact != null -> RadarWhen.EXACT
        f.dateText != null && Regex("[A-Za-z]{3} \\d{4}").matches(f.dateText) -> RadarWhen.MONTH
        f.dateText != null && Regex("\\d{4}").matches(f.dateText) -> RadarWhen.YEAR
        else -> RadarWhen.ANNOUNCED
    }
    if (w == RadarWhen.EXACT && exact!! < AniDramaTime.addDays(today, -21)) return@mapNotNull null
    RadarEntry(
        key = "read:${f.ref}", franchiseKey = "reading", franchiseTitle = "From your Library",
        title = f.title, poster = f.cover,
        category = if (f.isAnime) RadarCategory.ADAPTATIONS else RadarCategory.SEQUELS,
        whenKind = w, dateText = if (released) null else f.dateText,
        sortKey = if (released) "0000" else exact ?: f.dateText?.let { t -> Regex("\\d{4}").find(t)?.value?.let { "$it-99" } } ?: "9999",
        detail = listOfNotNull(f.kind, "followed in Reading Atlas").joinToString(" · "),
        source = "AniList",
        openId = if (f.isAnime) null else f.ref, openType = if (f.isAnime) (if (f.isMovie) "movie" else "series") else "book",
        aniListId = if (f.isAnime) f.aniListId else null, malId = f.malId,
    )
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
    var group by remember { mutableStateOf<RadarGroup?>(null) }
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
    val all = remember(state.franchises, store.follows, extra, x.radarHidden, x.readingFollows) {
        (radarFromAtlas(state.franchises, store.follows, today) + extra + radarFromReading(x.readingFollows.values, today))
            .distinctBy { it.key }.filter { it.key !in x.radarHidden }
    }
    // three groups (Release Radar 2.0): upcoming releases, new episodes, streaming now
    var lastHidden by remember { mutableStateOf<RadarEntry?>(null) }
    LaunchedEffect(lastHidden) { if (lastHidden != null) { kotlinx.coroutines.delay(6000); lastHidden = null } }
    XPage(
        "Release Radar", onBack, subtitle = "Your followed franchises",
        onRefresh = { scope.launch { runCatching { AtlasRepository.load(force = true) } } }, refreshing = state.loading || loadingExtra,
    ) {
        when {
            state.loading && state.franchises.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = X.Accent) }
            followed.isEmpty() && x.readingFollows.isEmpty() -> Note(
                "You're not following anything yet. In Atlas, tap Follow on a franchise (or on an announced work in Reading Atlas) and its " +
                    "seasons, sequels, adaptations and streaming news show up here.",
                Modifier.padding(top = 16.dp),
            )
            else -> Box(Modifier.fillMaxSize()) {
                val scoped = all.filter { only == null || it.franchiseKey == only }
                val shown = scoped.filter { group == null || it.group() == group }
                LazyColumn(state = AtlasKept.list("radar:${onlyFranchise ?: "all"}").also { com.nuvio.app.mugi.ReturnToTop(it) }, contentPadding = PaddingValues(bottom = 96.dp)) {
                    item(key = "chips") {
                        // compact, scrollable filters; counts only for groups that have entries
                        androidx.compose.foundation.lazy.LazyRow(
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                        ) {
                            item { XChip("All ${scoped.size}", group == null) { group = null } }
                            RadarGroup.entries.forEach { g ->
                                val n = scoped.count { it.group() == g }
                                if (n > 0) item { XChip("${g.chip} $n", group == g) { group = if (group == g) null else g } }
                            }
                        }
                        if (only != null) Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Only ${followed.firstOrNull { it.key == only }?.title ?: "one franchise"}", color = X.Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
                            GhostButton("Show all") { only = null }
                        }
                    }
                    // next exact release (never a partial date)
                    val next = scoped.filter { it.whenKind == RadarWhen.EXACT && it.dateText != null && it.dateText >= today }.minByOrNull { it.dateText!! }
                    if (group == null && next != null) item(key = "next") { NextReleaseCard(today, next) { openRadar(next, onOpen, onBack) } }
                    if (shown.isEmpty()) item(key = "empty") {
                        Note(if (loadingExtra) "Looking for news…" else "Nothing new or announced right now.", Modifier.padding(top = 8.dp))
                    }
                    RadarGroup.entries.forEach { g ->
                        val list = shown.filter { it.group() == g }
                        if (list.isNotEmpty()) {
                            item(key = "h-$g") { SectionTitle("${g.title} (${list.size})") }
                            items(list, key = { "r-" + it.key }) { e ->
                                RadarRow(e, today, x, onOpen, onBack) {
                                    AtlasXStore.update { d -> d.copy(radarHidden = d.radarHidden + e.key) }
                                    AtlasAlerts.publish()
                                    lastHidden = e
                                }
                            }
                        }
                    }
                    item(key = "foot") {
                        Note(
                            "Dates: TMDB and AniList (release dates, not streaming dates). Streaming now: JustWatch via TMDB for " +
                                "${com.nuvio.app.mugi.MugiServices.region()}${if (com.nuvio.app.mugi.MugiServices.selected.value.isNotEmpty()) " on your services" else ""}; " +
                                "that's official availability, separate from your add-on sources. Reminders use your release notification setting; " +
                                "only exact dates can remind.",
                            Modifier.padding(top = 8.dp),
                        )
                    }
                }
                // Undo for "Hide from Radar"
                lastHidden?.let { h ->
                    Row(
                        Modifier.align(Alignment.BottomCenter).padding(12.dp).fillMaxWidth().xGlass(XGlass.Frosted, 16.dp).padding(horizontal = 14.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Hidden: ${h.title}", color = X.Text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text(
                            "Undo", color = X.Accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp).clip(RoundedCornerShape(8.dp))
                                .clickable(role = Role.Button, onClickLabel = "Undo hiding ${h.title}") {
                                    AtlasXStore.update { d -> d.copy(radarHidden = d.radarHidden - h.key) }
                                    AtlasAlerts.publish()
                                    lastHidden = null
                                }.padding(horizontal = 12.dp, vertical = 14.dp),
                        )
                    }
                }
            }
        }
    }
}

/** Radar 2.0 groups over the existing categories (data unchanged). */
internal enum class RadarGroup(val title: String, val chip: String) {
    UPCOMING("Upcoming releases", "Upcoming"), EPISODES("New episodes", "Episodes"), STREAMING("Streaming now", "Streaming")
}

internal fun RadarEntry.group(): RadarGroup = when (category) {
    RadarCategory.STREAMING -> RadarGroup.STREAMING
    RadarCategory.RETURNS -> RadarGroup.EPISODES
    else -> RadarGroup.UPCOMING
}

private fun openRadar(e: RadarEntry, onOpen: (MetaPreview) -> Unit, close: () -> Unit) {
    // a book followed in Reading Atlas: the Library opens your copy or searches your sources (exact catalog id)
    if (e.openType == "book") {
        val ref = e.openId ?: return
        val (k, v) = ref.split(':', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } ?: return
        AtlasXHooks.findInLibraryIds?.invoke(e.title, mapOf(k to v))
        return
    }
    val p = when {
        e.aniListId != null -> com.nuvio.app.features.anidrama.atlasAniListPreview(e.aniListId, e.malId, e.openType == "movie", e.title, e.poster)
        e.openId != null -> MetaPreview(id = e.openId, type = e.openType ?: "series", name = e.title, poster = e.poster)
        else -> null
    } ?: return
    com.nuvio.app.features.atlas.AtlasNav.putAwayForDetails() // hide, not close: Back returns to Release Radar
    onOpen(p)
}

@Composable
private fun NextReleaseCard(today: String, e: RadarEntry, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).xGlass(XGlass.Frosted, 18.dp)
            .clickable(role = Role.Button, onClickLabel = "Open ${e.title}", onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.CalendarMonth, contentDescription = null, tint = X.Text, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(12.dp))
        Column {
            Text("Today", color = X.Muted, fontSize = 12.sp)
            Text(prettyDate(today).substringAfter(", "), color = X.Accent, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        }
        Box(Modifier.padding(horizontal = 12.dp).width(1.dp).size(width = 1.dp, height = 40.dp).background(X.Border))
        Column(Modifier.weight(1f)) {
            Text(if (e.dateText == today) "Releasing today" else "Next release · ${prettyDate(e.dateText)}", color = X.Muted, fontSize = 12.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text(e.franchiseTitle, color = X.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!e.title.equals(e.franchiseTitle, ignoreCase = true)) Text(e.title, color = X.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text("›", color = X.Text, fontSize = 22.sp)
    }
}

@Composable
private fun RadarRow(e: RadarEntry, today: String, x: AtlasXStore.Data, onOpen: (MetaPreview) -> Unit, close: () -> Unit, onHide: () -> Unit) {
    val remindable = e.whenKind == RadarWhen.EXACT && e.dateText != null && e.dateText > today && !e.key.startsWith("stream:") &&
        !e.key.contains(":next:") && e.category != RadarCategory.ADAPTATIONS
    val muted = e.key in x.radarMuted
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp).xGlass(radius = 18.dp)
            .clickable(onClickLabel = "Open ${e.title}") { openRadar(e, onOpen, close) }
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        XArt(e.poster, Modifier.size(width = 76.dp, height = 108.dp), radius = 12.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            // franchise line only when it adds something (no "The Rookie / The Rookie")
            if (!e.franchiseTitle.equals(e.title, ignoreCase = true)) {
                Text(e.franchiseTitle, color = X.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(e.title, color = X.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 20.sp)
            Text(e.detail, color = X.Muted, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.size(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val c = if (e.whenKind == RadarWhen.AVAILABLE) X.Good else X.Accent
                Text(
                    when (e.whenKind) {
                        RadarWhen.EXACT -> prettyDate(e.dateText)
                        RadarWhen.MONTH, RadarWhen.YEAR -> "${e.dateText} · ${e.whenKind.label}"
                        else -> e.whenKind.label
                    },
                    color = c, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                    modifier = Modifier.clip(RoundedCornerShape(50)).border(1.dp, c.copy(alpha = 0.8f), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(e.source, color = X.Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box {
                Box(
                    Modifier.size(44.dp).clip(RoundedCornerShape(50)).clickable(role = Role.Button, onClickLabel = "More for ${e.title}") { menu = true },
                    contentAlignment = Alignment.Center,
                ) { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.MoreVert, contentDescription = "More options for ${e.title}", tint = X.Text) }
                androidx.compose.material3.DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    androidx.compose.material3.DropdownMenuItem(text = { Text("Open") }, onClick = { menu = false; openRadar(e, onOpen, close) })
                    androidx.compose.material3.DropdownMenuItem(text = { Text("Hide from Radar") }, onClick = { menu = false; onHide() })
                }
            }
            if (remindable) {
                Spacer(Modifier.size(8.dp))
                Box(
                    Modifier.size(44.dp).xGlass(if (muted) XGlass.Smoked else XGlass.Frosted, 14.dp)
                        .clickable(role = Role.Switch, onClickLabel = if (muted) "Turn reminder on" else "Turn reminder off") {
                            AtlasXStore.update { d -> d.copy(radarMuted = if (muted) d.radarMuted - e.key else d.radarMuted + e.key) }
                            AtlasAlerts.publish()
                        }
                        .semantics { contentDescription = if (muted) "Reminder off for ${e.title}" else "Reminder on for ${e.title}" },
                    contentAlignment = Alignment.Center,
                ) {
                    androidx.compose.material3.Icon(
                        androidx.compose.material.icons.Icons.Rounded.NotificationsNone, contentDescription = null,
                        tint = if (muted) X.Muted else X.Accent,
                    )
                }
            }
        }
    }
}

/** Calendar header / Alerts menu entry point. */
@Composable
fun ReleaseRadarButton(modifier: Modifier = Modifier) {
    // Atlas hidden: no Release Radar entry (its data and alerts keep working)
    if (!com.nuvio.app.core.build.AppFeaturePolicy.atlasEnabled) return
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
    if (state.franchises.isEmpty() && AtlasXStore.data.value.readingFollows.isEmpty()) return 0
    val today = AniDramaTime.todayIso()
    val soon = AniDramaTime.addDays(today, 30)
    val hidden = AtlasXStore.data.value.radarHidden
    return (radarFromAtlas(state.franchises, AtlasStore.data.value.follows, today) + radarFromReading(AtlasXStore.data.value.readingFollows.values, today))
        .count { it.key !in hidden && (it.whenKind == RadarWhen.AVAILABLE || (it.whenKind == RadarWhen.EXACT && it.dateText != null && it.dateText <= soon)) }
}

/** The Alerts menu row (Modern): Release Radar with how many releases are close. */
@Composable
fun RadarAlertsRow(onOpened: () -> Unit) {
    // Atlas hidden: no Release Radar entry (its data and alerts keep working)
    if (!com.nuvio.app.core.build.AppFeaturePolicy.atlasEnabled) return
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
