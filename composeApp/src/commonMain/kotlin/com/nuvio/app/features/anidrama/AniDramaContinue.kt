package com.nuvio.app.features.anidrama

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.nuvio.app.features.watchprogress.ContinueWatchingItem

/** What tapping a Continue Watching card does (the same as on Watch's Home: resume). */
internal val LocalAniContinueClick = compositionLocalOf<((ContinueWatchingItem) -> Unit)?> { null }

private val AniPurple = Color(0xFF9B6BFF)

/**
 * Continue Watching on Ani-Drama, above Airing now: only shows of the chosen category (anime, or
 * the K/C/J-drama picked), never movies, other TV or reading. Hidden when there's nothing.
 */
@Composable
internal fun AniDramaContinueRow(region: AniDramaRegion) {
    val all by com.nuvio.app.voyage.VoyageData.watchContinue.collectAsState()
    val open = LocalAniContinueClick.current
    val items by produceState(emptyList<ContinueWatchingItem>(), all, region) {
        val candidates = all.filter { !it.isReleaseAlert }
        value = candidates.filter { item ->
            val animeId = com.nuvio.app.voyage.voyageModeForWatch(item.parentMetaId, item.parentMetaType) == com.nuvio.app.voyage.VoyageMode.ANI_DRAMA ||
                item.parentMetaType.equals("anime", ignoreCase = true)
            val found = if (animeId) {
                AniDramaRegion.Anime
            } else if (item.parentMetaType.equals("movie", ignoreCase = true)) {
                null
            } else {
                val id = item.parentMetaId
                val tmdb = id.removePrefix("tmdb:").takeIf { id.startsWith("tmdb:") }?.substringBefore(':')?.toIntOrNull()
                val imdb = id.substringBefore(':').takeIf { it.startsWith("tt") }
                runCatching { DramaRepository.regionOf(tmdb, imdb) }.getOrNull()
            }
            found == region
        }
    }
    if (items.isEmpty()) return
    if (com.nuvio.app.mugi.mugiOn()) {
        // the approved rope cards with purple progress and the little ship
        com.nuvio.app.mugi.MugiContinueWatching(
            items = items,
            mode = com.nuvio.app.mugi.MugiMode.ANI_DRAMA,
            onItemClick = { open?.invoke(it) },
            onItemLongPress = null,
        )
        return
    }
    Column(Modifier.fillMaxWidth()) {
        if (com.nuvio.app.mugi.mugiOn()) {
            com.nuvio.app.mugi.MugiRowHeader("Continue Watching", null, 16.dp, null)
        } else {
            Text("Continue Watching", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
        ) {
            items(items, key = { it.parentMetaId + "|" + it.videoId }) { item -> AniContinueCard(item) { open?.invoke(item) } }
        }
    }
}

@Composable
private fun AniContinueCard(item: ContinueWatchingItem, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    val fraction = (item.resumeProgressFraction ?: item.progressFraction).takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
    val ep = if (item.seasonNumber != null && item.episodeNumber != null) "S${item.seasonNumber} · E${item.episodeNumber}" else null
    val leftMs = if (item.durationMs > 0) (item.durationMs - item.resumePositionMs).coerceAtLeast(0) else 0L
    val left = when {
        item.isNextUp -> "Up next"
        item.durationMs <= 0 -> null
        leftMs >= 3_600_000 -> "${leftMs / 3_600_000}h ${(leftMs % 3_600_000) / 60_000}m left"
        else -> "${(leftMs / 60_000).coerceAtLeast(1)} min left"
    }
    Column(
        Modifier
            .width(220.dp)
            .clip(shape)
            .background(Color(0xFF1A1230))
            .border(1.dp, Brush.verticalGradient(listOf(Color(0xFFE2C27A), AniPurple.copy(alpha = 0.7f))), shape)
            .clickable(onClickLabel = "Resume ${item.title}", onClick = onClick),
    ) {
        Box(Modifier.fillMaxWidth().height(118.dp)) {
            AsyncImage(
                model = item.episodeThumbnail ?: item.background ?: item.rawBackgroundUrl ?: item.imageUrl ?: item.poster,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC120A24)))))
            if (ep != null) {
                Text(
                    ep, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.BottomStart).padding(8.dp).clip(RoundedCornerShape(6.dp)).background(AniPurple.copy(alpha = 0.85f)).padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
        // purple progress
        Box(Modifier.fillMaxWidth().height(3.dp).background(Color(0x33FFFFFF))) {
            Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(AniPurple))
        }
        Column(Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
            Text(item.title, color = Color(0xFFF4ECFF), fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = listOfNotNull(item.episodeTitle?.takeIf { it.isNotBlank() }, left).joinToString(" · ")
            if (sub.isNotBlank()) {
                Spacer(Modifier.height(1.dp))
                Text(sub, color = Color(0xFFBFB3D9), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
