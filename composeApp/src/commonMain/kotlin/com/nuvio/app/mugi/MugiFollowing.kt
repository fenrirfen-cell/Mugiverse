package com.nuvio.app.mugi

import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.nuvio.app.features.anidrama.AniDramaTime
import com.nuvio.app.features.anidrama.MediaClass
import com.nuvio.app.features.anidrama.MediaClassifier
import com.nuvio.app.features.details.MetaDetails
import com.nuvio.app.features.home.MetaPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** A title followed from its title page (PDF p.9), filed under one of the four media categories (p.8). */
@Serializable
data class FollowedTitle(
    val id: String,
    val type: String,
    val name: String,
    val poster: String? = null,
    /** [MugiFollowing.MOVIES] … [MugiFollowing.DRAMA]. */
    val category: Int,
    /** ISO day it was followed (alerts start from here). */
    val since: String,
)

/** One upcoming (or just released) release of a followed title. */
data class FollowingEntry(
    val title: FollowedTitle,
    /** ISO day, or null when only a year is announced. */
    val dateIso: String?,
    val yearOnly: String? = null,
    val label: String,
) {
    val sortKey: String get() = dateIso ?: yearOnly?.let { "$it-99" } ?: "9999"
}

/**
 * Calendar → Following without Atlas (owner, Dec 14 17:56 ET; PDF p.7–9): Follow on a title page keeps the title here
 * (per profile, works for titles you have never watched); Following inside Calendar lists their upcoming releases per
 * category; Release alerts (Settings → Notifications) include them. Atlas stays paused and is not used.
 */
object MugiFollowing {
    const val MOVIES = 0
    const val TV = 1
    const val ANIME = 2
    const val DRAMA = 3
    val labels = listOf("Movies", "TV Shows", "Anime", "Asian Drama")

    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    private val _titles = MutableStateFlow<List<FollowedTitle>>(emptyList())
    val titles: StateFlow<List<FollowedTitle>> = _titles.asStateFlow()
    private var loadedFor: Int? = null

    private fun key() = "mugi_following_${com.nuvio.app.features.profiles.ProfileRepository.activeProfileId}"

    fun ensureLoaded() {
        val profile = com.nuvio.app.features.profiles.ProfileRepository.activeProfileId
        if (loadedFor == profile) return
        loadedFor = profile
        _titles.value = com.nuvio.app.voyage.VoyageBridge.load(key())
            ?.let { runCatching { json.decodeFromString<List<FollowedTitle>>(it) }.getOrNull() }
            .orEmpty()
    }

    fun isFollowed(id: String): Boolean { ensureLoaded(); return _titles.value.any { it.id == id } }

    fun toggle(meta: MetaDetails) {
        ensureLoaded()
        val now = _titles.value
        _titles.value = if (now.any { it.id == meta.id }) now.filterNot { it.id == meta.id } else now + FollowedTitle(
            id = meta.id, type = meta.type, name = meta.name, poster = meta.poster,
            category = categoryOf(meta.id, meta.type, meta.genres, meta.country, meta.language),
            since = AniDramaTime.todayIso(),
        )
        runCatching { com.nuvio.app.voyage.VoyageBridge.save(key(), json.encodeToString(_titles.value)) }
        // Release alerts include followed titles (same setting and permission)
        runCatching { com.nuvio.app.features.notifications.EpisodeReleaseNotificationsRepository.refreshAsync() }
    }

    // ---------------------------------------------------------------- shared classification (p.8)

    private val countryCodes = mapOf(
        "japan" to "JP", "south korea" to "KR", "korea" to "KR", "republic of korea" to "KR", "china" to "CN",
        "taiwan" to "TW", "hong kong" to "HK", "thailand" to "TH", "philippines" to "PH", "vietnam" to "VN",
        "singapore" to "SG", "malaysia" to "MY", "indonesia" to "ID",
    )
    private val languageCodes = mapOf("japanese" to "ja", "korean" to "ko", "chinese" to "zh", "mandarin" to "zh", "cantonese" to "zh", "thai" to "th")

    /**
     * Pure (unit-tested): the category a title is filed under, by the one shared rule (MediaClassifier, p.8) applied
     * to the title page's own facts. Anime ids (Kitsu / MAL / AniList) and titles already known as anime or Asian
     * drama keep that; animation from Japan → Anime; live action from Korea, China, Japan, Taiwan, Thailand… → Asian
     * Drama; the rest → Movies or TV Shows by type. Missing metadata → Movies / TV Shows.
     */
    fun categoryOf(
        id: String, type: String, genres: List<String>, country: String?, language: String?,
        knownAnime: Boolean = false, knownDrama: Boolean = false,
    ): Int {
        if (com.nuvio.app.voyage.voyageModeForWatch(id, type, genres) == com.nuvio.app.voyage.VoyageMode.ANI_DRAMA || knownAnime) return ANIME
        if (knownDrama) return DRAMA
        val countries = country.orEmpty().split(',', '/', '·').map { it.trim() }.filter { it.isNotEmpty() }
            .map { c -> countryCodes[c.lowercase()] ?: c.uppercase().takeIf { it.length == 2 } ?: c }
        val lang = language?.trim()?.lowercase()?.let { languageCodes[it] ?: it.take(2) }
        val genreIds = if (genres.any { it.equals("Animation", true) || it.equals("Anime", true) }) setOf(MediaClassifier.ANIMATION_GENRE) else emptySet()
        val movie = type.equals("movie", true)
        if (movie && MediaClassifier.isAnimeFilm(countries, lang, genreIds)) return ANIME
        val c = MediaClassifier.classifyTv(countries, lang, genreIds)
        return when {
            c == MediaClass.ANIME -> ANIME
            c.isDrama && !movie -> DRAMA
            // live-action films from these regions: Asian Drama keeps films too (p.8 "live-action from …")
            c.isDrama && movie -> DRAMA
            movie -> MOVIES
            else -> TV
        }
    }

    fun categoryOf(meta: MetaDetails): Int = categoryOf(
        meta.id, meta.type, meta.genres, meta.country, meta.language,
        knownAnime = runCatching { com.nuvio.app.voyage.VoyageDramas.isAnime(meta.id) }.getOrDefault(false),
        knownDrama = runCatching { com.nuvio.app.voyage.VoyageDramas.isDrama(meta.id) }.getOrDefault(false),
    )

    // ---------------------------------------------------------------- upcoming releases

    /** Pure (unit-tested): this week = the last 7 days through the next 7; later = after that (incl. year-only). */
    fun split(entries: List<FollowingEntry>, today: String): Pair<List<FollowingEntry>, List<FollowingEntry>> {
        val weekEnd = AniDramaTime.addDays(today, 7)
        val weekStart = AniDramaTime.addDays(today, -7)
        val sorted = entries.sortedBy { it.sortKey }
        val week = sorted.filter { it.dateIso != null && it.dateIso in weekStart..weekEnd }
        val later = sorted.filter { it.dateIso == null || it.dateIso > weekEnd }
        return week to later
    }

    /** Releases of one followed title from the last week on (episodes with their air date; a film's release date). */
    suspend fun upcoming(t: FollowedTitle, today: String): List<FollowingEntry> {
        val from = AniDramaTime.addDays(today, -7)
        val meta = runCatching { com.nuvio.app.features.details.MetaDetailsRepository.fetch(t.type, t.id) }.getOrNull()
        val episodes = meta?.videos.orEmpty().mapNotNull { v ->
            val d = com.nuvio.app.features.notifications.releaseDateIso(v.released) ?: return@mapNotNull null
            if (d < from || (v.season == null && v.episode == null)) return@mapNotNull null
            val code = listOfNotNull(v.season?.let { "S$it" }, v.episode?.let { "E$it" }).joinToString(" ")
            FollowingEntry(t, d, label = if (v.season == 0 || code.isBlank()) v.title.ifBlank { "Special" } else if (t.category == ANIME || t.category == DRAMA) "Episode ${v.episode ?: ""}".trim() else code)
        }
        if (episodes.isNotEmpty() || !t.type.equals("movie", true)) return episodes.sortedBy { it.sortKey }.distinctBy { it.label }.take(6)
        // films: TMDB release date (or the year the title page states)
        val date = movieDate(t.id) ?: meta?.releaseInfo?.let { com.nuvio.app.features.notifications.releaseDateIso(it) }
        if (date != null) return if (date >= from) listOf(FollowingEntry(t, date, label = "Premiere")) else emptyList()
        val year = meta?.releaseInfo?.let { Regex("\\d{4}").find(it)?.value }
        return if (year != null && year >= today.take(4)) listOf(FollowingEntry(t, null, yearOnly = year, label = "Premiere · $year")) else emptyList()
    }

    private suspend fun movieDate(id: String): String? = runCatching {
        val repo = com.nuvio.app.features.atlas.expansion.AtlasUniverseRepository
        val tmdb = when {
            id.startsWith("tmdb:") -> id.removePrefix("tmdb:").substringBefore(':')
            id.startsWith("tt") -> repo.tmdbTextWith("find/${id.substringBefore(':')}", "external_source=imdb_id", 24 * 3_600_000L)
                ?.let { json.parseToJsonElement(it).jsonObject["movie_results"]?.jsonArray?.firstOrNull()?.jsonObject?.get("id")?.jsonPrimitive?.content }
            else -> null
        } ?: return@runCatching null
        repo.tmdbText("movie/$tmdb", 12 * 3_600_000L)
            ?.let { json.parseToJsonElement(it).jsonObject["release_date"]?.jsonPrimitive?.content }
            ?.takeIf { Regex("\\d{4}-\\d{2}-\\d{2}").matches(it) }
    }.getOrNull()
}

/** Title page Follow (PDF p.9): beside the normal title actions; follows the title, not a franchise. */
@Composable
fun MugiFollowChip(meta: MetaDetails) {
    val titles by MugiFollowing.titles.collectAsState()
    LaunchedEffect(Unit) { MugiFollowing.ensureLoaded() }
    val on = titles.any { it.id == meta.id }
    val shape = RoundedCornerShape(50)
    Row(
        Modifier.height(40.dp).clip(shape)
            .then(if (on) Modifier.background(MugiAether.Accent.copy(alpha = 0.14f)) else Modifier.background(MugiGlass.Smoke))
            .then(if (on) Modifier.border(1.dp, MugiAether.Accent, shape) else Modifier.border(1.dp, MugiGlass.Edge, shape))
            .clickable(role = Role.Switch, onClickLabel = if (on) "Stop following ${meta.name}" else "Follow ${meta.name}") { MugiFollowing.toggle(meta) }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (on) Icons.Rounded.Check else Icons.Rounded.Add,
            contentDescription = null, tint = if (on) MugiAether.Accent else MugiModern.Text, modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(if (on) "Following" else "Follow", color = if (on) MugiAether.Accent else MugiModern.Text, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

/** Calendar → Following (PDF p.7–8): this category's followed titles, This week / Later, its own empty state. */
@Composable
fun MugiFollowingView(category: Int, onOpen: (MetaPreview) -> Unit) {
    val titles by MugiFollowing.titles.collectAsState()
    LaunchedEffect(Unit) { MugiFollowing.ensureLoaded() }
    val mine = titles.filter { it.category == category }
    val today = remember { AniDramaTime.todayIso() }
    var entries by remember(category) { mutableStateOf<List<FollowingEntry>?>(null) }
    LaunchedEffect(mine.map { it.id }) {
        entries = null
        entries = mine.flatMap { MugiFollowing.upcoming(it, today) }
    }
    val what = when (category) { MugiFollowing.MOVIES -> "movie"; MugiFollowing.TV -> "show"; MugiFollowing.ANIME -> "anime"; else -> "drama" }
    val label = MugiFollowing.labels[category]
    when {
        mine.isEmpty() -> FollowingNote("No $label followed yet. Tap Follow on a $what's title page and its upcoming releases show up here.")
        entries == null -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = MugiAether.Accent) }
        entries!!.isEmpty() -> FollowingNote("Nothing announced yet for the ${mine.size} ${if (mine.size == 1) label.removeSuffix("s") else label} you follow.")
        else -> {
            val (week, later) = MugiFollowing.split(entries!!, today)
            LazyColumn(Modifier.fillMaxSize(), state = rememberToTopList(), contentPadding = PaddingValues(bottom = 24.dp)) {
                if (week.isNotEmpty()) {
                    item(key = "h-week") { FollowingHeading("This week") }
                    items(week, key = { "w-" + it.title.id + it.label + it.dateIso }) { FollowingRow(it, onOpen) }
                }
                if (later.isNotEmpty()) {
                    item(key = "h-later") { FollowingHeading("Later") }
                    items(later, key = { "l-" + it.title.id + it.label + it.sortKey }) { FollowingRow(it, onOpen) }
                }
                if (week.isEmpty() && later.isEmpty()) item(key = "none") {
                    FollowingNote("Nothing announced yet for the ${mine.size} ${label} you follow.")
                }
            }
        }
    }
}

@Composable
private fun FollowingNote(text: String) {
    Text(text, color = MugiModern.Muted, fontSize = 14.sp, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 24.dp))
}

@Composable
private fun FollowingHeading(text: String) {
    Text(text, color = MugiModern.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 8.dp))
}

@Composable
private fun FollowingRow(e: FollowingEntry, onOpen: (MetaPreview) -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).widthIn(max = 560.dp).clip(shape)
            .background(MugiGlass.Smoke).border(1.dp, MugiGlass.Edge, shape)
            .clickable(role = Role.Button, onClickLabel = "Open ${e.title.name}") {
                onOpen(MetaPreview(id = e.title.id, type = e.title.type, name = e.title.name, poster = e.title.poster))
            }
            .padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            e.title.poster, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.size(width = 64.dp, height = 64.dp).clip(RoundedCornerShape(10.dp)).background(MugiModern.Surface),
        )
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(e.dateIso?.let { AniDramaTime.shortDayLabel(it) } ?: e.yearOnly ?: "Announced", color = MugiModern.Muted, fontSize = 12.sp)
            Text(
                "${e.title.name} · ${e.label}", color = MugiModern.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MugiModern.Muted, modifier = Modifier.size(22.dp))
    }
}
