package com.nuvio.app.features.atlas.expansion

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.nuvio.app.features.anidrama.AniDramaTime
import com.nuvio.app.features.atlas.AtlasFranchise
import com.nuvio.app.features.atlas.AtlasRelation
import com.nuvio.app.features.atlas.AtlasRepository
import com.nuvio.app.features.atlas.AtlasStatus
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.library.LibraryItem
import com.nuvio.app.features.library.LibraryRepository
import com.nuvio.app.features.watched.WatchedItem
import com.nuvio.app.features.watched.WatchedRepository
import com.nuvio.app.features.watchprogress.WatchProgressEntry
import com.nuvio.app.features.watchprogress.WatchProgressRepository

/* ───────────── deterministic local ranking (pure, unit-tested) ───────────── */

enum class RediscoverReason(val label: String) {
    NEW_SEASON("New season out"),
    FAVOURITE("Forgotten favourite"),
    PAUSED("Unfinished"),
    SAVED("Saved, not started"),
}

data class RediscoverItem(
    val key: String,
    val title: String,
    val poster: String?,
    val reason: RediscoverReason,
    val detail: String,
    val openId: String,
    val openType: String,
    val saved: Boolean,
)

private const val DAY_MS = 86_400_000L

private fun ago(now: Long, then: Long): String {
    val days = ((now - then) / DAY_MS).coerceAtLeast(0)
    return when {
        days < 14 -> "$days days ago"
        days < 60 -> "${days / 7} weeks ago"
        days < 730 -> "${days / 30} months ago"
        else -> "${days / 365} years ago"
    }
}

/**
 * The Rediscovery shelf: things you set aside, from local history, My List and (when Atlas has been
 * opened) its cached TV seasons; no network and no AI. Items already in Continue Watching are left
 * out; anime / dramas stay on Ani-Drama; dismissed or snoozed items stay hidden.
 *
 * @param kind "movie" or "series": the Cinema category on screen.
 */
fun rediscover(
    progress: List<WatchProgressEntry>,
    watched: List<WatchedItem>,
    saved: List<LibraryItem>,
    franchises: List<AtlasFranchise>,
    inContinue: Set<String>,
    excluded: (String) -> Boolean,
    hidden: Map<String, Long>,
    now: Long,
    today: String,
    kind: String,
    limit: Int = 10,
    /** Your score (0–10) from a connected tracker, already on the phone; null when not rated. */
    rating: (WatchedItem) -> Double? = { null },
): List<RediscoverItem> {
    val savedIds = saved.map { it.id }.toSet()
    val touched = (watched.map { it.id } + progress.map { it.parentMetaId }).toSet()
    fun ok(id: String) = id !in inContinue && !excluded(id) && (hidden[id] ?: 0L) <= now
    val out = ArrayList<RediscoverItem>()

    // 1. a new regular season came out in the last 60 days of a show you watched (Atlas's cached TV data)
    if (kind == "series") franchises.filter { it.key.startsWith("tmdb:tv:") }.forEach { f ->
        val seen = f.entries.any { it.relation == AtlasRelation.SEASON && (it.status == AtlasStatus.WATCHED || it.status == AtlasStatus.STARTED) }
        val fresh = f.entries.filter {
            it.relation == AtlasRelation.SEASON && it.status == AtlasStatus.NOT_STARTED && it.date != null && it.date <= today &&
                it.date >= AniDramaTime.addDays(today, -60)
        }.maxByOrNull { it.date!! }
        if (seen && fresh != null && ok(fresh.openId)) out += RediscoverItem(
            key = fresh.openId, title = f.title, poster = fresh.poster ?: f.poster, reason = RediscoverReason.NEW_SEASON,
            detail = "${fresh.title} · out ${prettyDate(fresh.date)}", openId = fresh.openId, openType = "series",
            saved = fresh.openId in savedIds,
        )
    }

    // 2. forgotten favourites: high score / watched again / long runs, untouched for 180+ days (finishing alone isn't enough)
    forgottenFavourites(watched, progress, rating, now, kind, ok = { ok(it) && out.none { o -> o.key == it } }).forEach { f ->
        out += f.copy(saved = f.openId in savedIds)
    }

    // 3. started, stopped part-way, not touched for 3+ weeks (and not in Continue Watching any more)
    progress.filter { !it.isCompleted && it.lastUpdatedEpochMs > 0 && now - it.lastUpdatedEpochMs >= 21 * DAY_MS }
        .filter { if (kind == "movie") it.parentMetaType == "movie" else it.parentMetaType != "movie" }
        .groupBy { it.parentMetaId }.mapNotNull { (_, list) -> list.maxByOrNull { it.lastUpdatedEpochMs } }
        .filter { p ->
            val pct = p.progressPercent ?: if (p.durationMs > 0) p.lastPositionMs * 100f / p.durationMs else null
            pct != null && pct in 5f..92f
        }
        .sortedByDescending { it.lastUpdatedEpochMs }
        .forEach { p ->
            if (!ok(p.parentMetaId) || out.any { it.key == p.parentMetaId }) return@forEach
            val where = if (p.seasonNumber != null && p.episodeNumber != null) "Stopped at S${p.seasonNumber} · E${p.episodeNumber}"
            else "Stopped ${(p.progressPercent ?: (p.lastPositionMs * 100f / p.durationMs)).toInt()}% in"
            out += RediscoverItem(
                key = p.parentMetaId, title = p.title, poster = p.poster ?: p.background, reason = RediscoverReason.PAUSED,
                detail = "$where · ${ago(now, p.lastUpdatedEpochMs)}", openId = p.parentMetaId, openType = p.parentMetaType,
                saved = p.parentMetaId in savedIds,
            )
        }

    // 4. saved to My List 30+ days ago and never started
    saved.filter { (if (kind == "movie") it.type == "movie" else it.type != "movie") && it.id !in touched && now - it.savedAtEpochMs >= 30 * DAY_MS }
        .sortedBy { it.savedAtEpochMs }
        .forEach { s ->
            if (!ok(s.id) || out.any { it.key == s.id }) return@forEach
            out += RediscoverItem(
                key = s.id, title = s.name, poster = s.poster, reason = RediscoverReason.SAVED,
                detail = "Saved ${ago(now, s.savedAtEpochMs)}", openId = s.id, openType = s.type, saved = true,
            )
        }
    return out.take(limit)
}

/* ───────────── shelf (Cinema Movies / TV Home, Modern) ───────────── */

/** Optional shelf; hidden when empty or switched off. Never says "Play": it opens the details page. */
@Composable
fun RediscoveryShelf(movies: Boolean, onOpen: ((MetaPreview) -> Unit)?) {
    val x by AtlasXStore.data.collectAsState()
    if (x.rediscoverShelfOff) return
    val progress by WatchProgressRepository.uiState.collectAsState()
    val watched by WatchedRepository.uiState.collectAsState()
    val library by LibraryRepository.uiState.collectAsState()
    val cont by com.nuvio.app.voyage.VoyageData.watchContinue.collectAsState()
    val atlas by AtlasRepository.state.collectAsState()
    val dramaIds by com.nuvio.app.voyage.VoyageDramas.ids.collectAsState()
    val animeIds by com.nuvio.app.voyage.VoyageDramas.animeIds.collectAsState()
    val items = remember(progress, watched, library, cont, atlas.franchises, x.rediscoverHidden, movies, dramaIds, animeIds) {
        val now = AniDramaTime.nowEpochMs()
        rediscover(
            progress = progress.entries, watched = watched.items,
            saved = library.sections.flatMap { it.items }.distinctBy { it.id },
            franchises = atlas.franchises, inContinue = cont.map { it.parentMetaId }.toSet(),
            excluded = { id ->
                id.startsWith("anilist:") || id.startsWith("kitsu:") || id.startsWith("mal:") || id in dramaIds || id in animeIds
            },
            hidden = x.rediscoverHidden, now = now, today = AniDramaTime.todayIso(), kind = if (movies) "movie" else "series",
            rating = { w ->
                runCatching {
                    com.nuvio.app.features.tracking.TrackingRatings.current(
                        com.nuvio.app.features.tracking.buildTrackingMediaReference(contentType = w.type, parentMetaId = w.id, title = w.name, releaseInfo = w.releaseInfo),
                    ).rating
                }.getOrNull()
            },
        )
    }
    if (items.isEmpty()) return
    var menu by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Rediscover", color = X.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text("Stories you set aside", color = X.Muted, fontSize = 12.sp)
            }
            Box {
                Text(
                    "⋯", color = X.Muted, fontSize = 20.sp,
                    modifier = Modifier.size(48.dp).clip(RoundedCornerShape(50)).clickable(role = Role.Button, onClickLabel = "Shelf options") { menu = true }
                        .semantics { contentDescription = "Rediscover shelf options" }.padding(12.dp),
                )
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Hide this shelf") }, onClick = {
                        menu = false
                        AtlasXStore.update { it.copy(rediscoverShelfOff = true) }
                    })
                }
            }
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(items, key = { "rd-" + it.key }) { item -> RediscoverCard(item, onOpen) }
        }
    }
}

@Composable
private fun RediscoverCard(item: RediscoverItem, onOpen: ((MetaPreview) -> Unit)?) {
    var menu by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    Column(Modifier.width(150.dp)) {
        // clear protective edge on opaque artwork (no per-card blur)
        Box(
            Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(shape).background(X.Glass)
                .border(1.dp, Brush.verticalGradient(listOf(Color(0x55FFFFFF), Color(0x10FFFFFF))), shape)
                .clickable(onClickLabel = "Open ${item.title}") { onOpen?.invoke(MetaPreview(id = item.openId, type = item.openType, name = item.title, poster = item.poster)) },
        ) {
            if (item.poster != null) AsyncImage(model = item.poster, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Text(
                item.reason.label, color = X.OnAccent, fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.TopStart).padding(6.dp).clip(RoundedCornerShape(50)).background(X.Accent).padding(horizontal = 7.dp, vertical = 2.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(item.title, color = X.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(item.detail, color = X.Muted, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 14.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Open", color = X.OnAccent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(50)).background(X.Accent)
                    .clickable(role = Role.Button) { onOpen?.invoke(MetaPreview(id = item.openId, type = item.openType, name = item.title, poster = item.poster)) }
                    .padding(top = 10.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            Box {
                Text(
                    "⋯", color = X.Text, fontSize = 18.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.size(48.dp).clip(RoundedCornerShape(50)).clickable(role = Role.Button, onClickLabel = "More for ${item.title}") { menu = true }
                        .semantics { contentDescription = "More options for ${item.title}" }.padding(top = 10.dp),
                )
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    if (!item.saved) DropdownMenuItem(text = { Text("Save to My List") }, onClick = {
                        menu = false
                        LibraryRepository.save(LibraryItem(id = item.openId, type = item.openType, name = item.title, poster = item.poster, savedAtEpochMs = AniDramaTime.nowEpochMs()))
                    })
                    DropdownMenuItem(text = { Text("Not now (2 weeks)") }, onClick = {
                        menu = false
                        AtlasXStore.update { it.copy(rediscoverHidden = it.rediscoverHidden + (item.key to AniDramaTime.nowEpochMs() + 14 * DAY_MS)) }
                    })
                    DropdownMenuItem(text = { Text("Don't suggest again") }, onClick = {
                        menu = false
                        AtlasXStore.update { it.copy(rediscoverHidden = it.rediscoverHidden + (item.key to Long.MAX_VALUE)) }
                    })
                }
            }
        }
    }
}
