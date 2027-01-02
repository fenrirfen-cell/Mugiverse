package com.nuvio.app.mugi

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import com.nuvio.app.features.home.HomeCatalogSection
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.watchprogress.ContinueWatchingItem
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Watch's Movies / TV Shows switch. It filters what Home shows (banner, Continue watching, Top 10
 * and every row) and what Search lists; nothing is deleted, the other half is one tap away.
 */
object MugiWatch {
    val kind = MutableStateFlow(WatchKind.MOVIES)

    /** True while the switch is drawn under the header (Home on Watch), so the page leaves room. */
    val selectorShown = mutableStateOf(false)

    fun isMovie(type: String?): Boolean = type.equals("movie", ignoreCase = true)

    fun matches(type: String?, kind: WatchKind): Boolean =
        if (kind == WatchKind.MOVIES) isMovie(type) else !isMovie(type)

    fun filterHero(items: List<MetaPreview>, kind: WatchKind): List<MetaPreview> =
        items.filter { matches(it.type, kind) }

    /** How many titles the big card goes through. */
    const val FEATURED = 10

    /** Up to [each] movies and up to [each] shows, in the order they came (unit-tested). */
    fun enoughOfEach(items: List<MetaPreview>, each: Int): List<MetaPreview> {
        var movies = 0; var shows = 0
        return items.filter { if (isMovie(it.type)) ++movies <= each else ++shows <= each }
    }

    /**
     * The big card's titles on this tab: this week's Top 10 in its own order (owner, Jan 2: "like top 10"). Without that
     * ranking, the lists picked for the card, as in Nuvio (which mixes movies and shows). When the lists picked for it have too few of this kind, the first titles of the
     * page's own rows fill it up, one row after the other (unit-tested). Empty when the big card is switched off.
     */
    fun featured(items: List<MetaPreview>, sections: List<HomeCatalogSection>, kind: WatchKind, ranking: List<MetaPreview> = emptyList()): List<MetaPreview> {
        if (items.isEmpty()) return emptyList()
        // the other tab's ranking can still be there for a moment
        if (ranking.size >= 5 && ranking.all { matches(it.type, kind) }) return ranking.take(FEATURED)
        val own = filterHero(items, kind)
        if (own.size >= FEATURED) return own.take(FEATURED)
        val rows = sections.map { s -> s.items.filter { matches(it.type, kind) && !(it.banner ?: it.poster).isNullOrBlank() } }.filter { it.isNotEmpty() }
        val more = (0 until (rows.maxOfOrNull { it.size } ?: 0)).asSequence().flatMap { n -> rows.asSequence().mapNotNull { it.getOrNull(n) } }
        return (own.asSequence() + more).distinctBy { "${it.type}:${it.id}" }.take(FEATURED).toList()
    }

    /** The row with only this kind's titles, or null when none are left. */
    fun filterSection(section: HomeCatalogSection, kind: WatchKind): HomeCatalogSection? {
        val kept = section.items.filter { matches(it.type, kind) }
        if (kept.isEmpty()) return null
        return if (kept.size == section.items.size) section else section.copy(items = kept, availableItemCount = kept.size)
    }

    /** Watch's own titles only: no anime or Asian dramas (Ani-Drama shows those). */
    fun filterResume(items: List<ContinueWatchingItem>, kind: WatchKind): List<ContinueWatchingItem> =
        items.filter {
            matches(it.parentMetaType, kind) &&
                com.nuvio.app.voyage.watchModeOf(it.parentMetaId, it.parentMetaType) == com.nuvio.app.voyage.VoyageMode.WATCH
        }

    /**
     * Continue watching on Movies and TV Shows: everything you're in the middle of there, this tab's own first (owner,
     * Jan 2: with only this tab's kind it looked as if Trakt's list was gone). Unit-tested.
     */
    fun resumeHere(items: List<ContinueWatchingItem>, kind: WatchKind): List<ContinueWatchingItem> {
        val other = if (kind == WatchKind.MOVIES) WatchKind.TV_SHOWS else WatchKind.MOVIES
        return filterResume(items, kind) + filterResume(items, other)
    }

    /** What's left in words. Trakt only knows how much of it you've seen, not how long it is (unit-tested). */
    internal fun left(durationMs: Long, positionMs: Long, fraction: Float, upNext: Boolean): String {
        val leftMs = (durationMs - positionMs).coerceAtLeast(0)
        return when {
            durationMs <= 0 && upNext -> "Up next"
            durationMs <= 0 -> (fraction * 100).toInt().let { if (it in 1..99) "$it% watched" else "" }
            leftMs >= 3_600_000 -> "${leftMs / 3_600_000}h ${(leftMs % 3_600_000) / 60_000}m left"
            else -> "${(leftMs / 60_000).coerceAtLeast(1)} min left"
        }
    }
}

/** Continue Watching as separate rope-framed cards with the sailing progress line. */
@Composable
fun MugiContinueWatching(
    items: List<ContinueWatchingItem>,
    mode: MugiMode,
    title: String = "Continue Watching",
    onItemClick: ((ContinueWatchingItem) -> Unit)?,
    onItemLongPress: ((ContinueWatchingItem) -> Unit)?,
) {
    if (items.isEmpty()) return
    val art = rememberMugiArt()
    val byId = items.associateBy { "${it.parentMetaId}:${it.videoId}" }
    val entries = items.map { item ->
        val fraction = (item.resumeProgressFraction ?: item.progressFraction).takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
        val left = MugiWatch.left(item.durationMs, item.resumePositionMs, fraction, item.isNextUp)
        val ep = if (item.seasonNumber != null && item.episodeNumber != null) "S${item.seasonNumber} E${item.episodeNumber}" else null
        ResumeUi(
            id = "${item.parentMetaId}:${item.videoId}",
            title = item.title,
            subtitle = listOfNotNull(ep, item.episodeTitle?.takeIf { it.isNotBlank() }).joinToString(" • ").ifBlank { item.subtitle },
            remaining = left,
            progress = fraction,
        )
    }
    MugiResumeRail(
        onSeeAll = if (title == "Continue Watching") {
            { com.nuvio.app.voyage.VoyageNav.open(com.nuvio.app.voyage.VoyageScreen.CONTINUE) }
        } else {
            null
        },
        art = art,
        mode = mode,
        entries = entries,
        title = title,
        thumbnail = { entry ->
            val item = byId[entry.id]
            AsyncImage(
                model = item?.episodeThumbnail ?: item?.background ?: item?.imageUrl ?: item?.poster,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        },
        onResume = { id -> byId[id]?.let { onItemClick?.invoke(it) } },
        onMenu = { id -> byId[id]?.let { onItemLongPress?.invoke(it) } },
    )
}

internal val MugiNavy = Color(0xFF071720)
