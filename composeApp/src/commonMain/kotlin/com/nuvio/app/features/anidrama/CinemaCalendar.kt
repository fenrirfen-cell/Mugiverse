package com.nuvio.app.features.anidrama

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.mugi.MugiAether
import com.nuvio.app.mugi.MugiModern
import com.nuvio.app.mugi.mugiAmethystPage
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.layout.size
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.material.icons.outlined.Tune

/**
 * Aether Cinema Calendar: the existing Anime / Asian Drama calendars (same loaders, caches,
 * reminders, week/month view and "my shows"), opened over any Cinema category without changing it.
 * Movies and TV Shows use TMDB release / episode dates (CinemaReleases). The Reading calendar is
 * separate (Library) and is not reachable from here.
 */
@Composable
fun CinemaCalendar(
    startWithDrama: Boolean,
    startRegion: Int,
    /** 0 Movies, 1 TV Shows, 2 Anime, 3 Asian Drama (null = Anime or Drama from startWithDrama). */
    startKind: Int? = null,
    onDismiss: () -> Unit,
    onPosterClick: ((MetaPreview) -> Unit)?,
    onPosterLongClick: ((MetaPreview) -> Unit)?,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        // 0 = Anime, 1..3 = K / C / J drama (AniDramaRegion order)
        var region by rememberSaveable {
            mutableIntStateOf(if (startWithDrama) startRegion.coerceIn(1, AniDramaRegion.entries.lastIndex) else 0)
        }
        var lastDrama by rememberSaveable { mutableIntStateOf(if (startRegion in 1..AniDramaRegion.entries.lastIndex) startRegion else 1) }
        // Movies / TV Shows (TMDB release dates) sit beside Anime / Asian Drama
        var western by rememberSaveable { mutableIntStateOf(when (startKind) { 0 -> 0; 1 -> 1; else -> -1 }) }
        val open: (AniDramaItem) -> Unit = { item ->
            onDismiss()
            val preview = if (item.key.startsWith(CinemaReleases.MOVIE_KEY_PREFIX)) {
                com.nuvio.app.features.home.MetaPreview(id = "tmdb:" + item.key.removePrefix(CinemaReleases.MOVIE_KEY_PREFIX), type = "movie", name = item.title, poster = item.poster)
            } else item.toMetaPreview()
            onPosterClick?.invoke(preview)
        }
        val long: (AniDramaItem) -> Unit = { item -> onPosterLongClick?.invoke(item.toMetaPreview()) }
        com.nuvio.app.mugi.ToTopHost(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .mugiAmethystPage()
                .padding(
                    top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding(),
                    bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
                ),
        ) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = MugiModern.Text)
                }
                Text("Calendar", color = MugiModern.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                // Atlas expansion: what's coming for franchises you follow
                com.nuvio.app.features.atlas.expansion.ReleaseRadarButton()
            }
            var releaseKind by rememberSaveable { mutableIntStateOf(0) }
            Segmented(
                labels = listOf("Movies", "TV Shows", "Anime", "Asian Drama"),
                selected = if (western >= 0) western else if (region == 0) 2 else 3,
                onSelect = { i ->
                    when (i) {
                        0, 1 -> { if (western != i) releaseKind = 0; western = i }
                        2 -> { western = -1; region = 0 }
                        else -> { western = -1; region = lastDrama }
                    }
                },
            )
            // PDF p.7–8: Following lives inside Calendar (Calendar | Following), same four categories, no Atlas
            var following by rememberSaveable { mutableStateOf(false) }
            val category = if (western >= 0) western else if (region == 0) 2 else 3
            Segmented(
                labels = listOf("Calendar", "Following"),
                selected = if (following) 1 else 0,
                onSelect = { following = it == 1 },
                small = true,
            )
            if (following) {
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    com.nuvio.app.mugi.MugiFollowingView(category) { meta -> onDismiss(); onPosterClick?.invoke(meta) }
                }
            } else {
            if (western < 0 && region != 0) {
                Segmented(
                    labels = AniDramaRegion.entries.drop(1).map { it.label },
                    selected = region - 1,
                    onSelect = { i -> region = i + 1; lastDrama = region },
                    small = true,
                )
            }
            // Movies / TV: release type + streaming services (same picker as Cinema's filter bar)
            val services by com.nuvio.app.mugi.MugiServices.selected.collectAsState()
            val kinds = if (western == 0) listOf(CinemaReleases.Kind.ALL, CinemaReleases.Kind.THEATRICAL, CinemaReleases.Kind.DIGITAL)
                else listOf(CinemaReleases.Kind.ALL, CinemaReleases.Kind.TV, CinemaReleases.Kind.STREAMING)
            val kindNow = kinds.getOrElse(releaseKind) { CinemaReleases.Kind.ALL }
            if (western >= 0) {
                var menu by remember { mutableStateOf(false) }
                var servicesOpen by remember { mutableStateOf(false) }
                var width by remember { mutableStateOf(0) }
                val density = androidx.compose.ui.platform.LocalDensity.current
                Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), contentAlignment = Alignment.Center) {
                    Row(Modifier.widthIn(max = 520.dp).fillMaxWidth().height(42.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val shape = RoundedCornerShape(12.dp)
                        Box(Modifier.weight(1f).fillMaxHeight().onSizeChanged { width = it.width }) {
                            Row(
                                Modifier.fillMaxSize().clip(shape).background(com.nuvio.app.mugi.MugiGlass.Smoke)
                                    .border(1.dp, if (menu || releaseKind != 0) MugiAether.Accent else MugiModern.Border, shape)
                                    .clickable(role = Role.DropdownList, onClickLabel = "Release type") { menu = true }
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(kindNow.label, color = MugiModern.Text, fontSize = 14.sp, modifier = Modifier.weight(1f), maxLines = 1)
                                MugiAether.Arrow(menu)
                            }
                            MugiAether.CompactMenu(menu, { menu = false }, kinds.map { it.label }, null, releaseKind, with(density) { width.toDp() }) { i ->
                                menu = false; releaseKind = i
                            }
                        }
                        Box(
                            Modifier.size(42.dp).clip(shape)
                                .background(if (services.isNotEmpty()) MugiAether.Accent.copy(alpha = 0.12f) else MugiModern.Surface)
                                .border(1.dp, if (services.isNotEmpty()) MugiAether.Accent else MugiModern.Border, shape)
                                .clickable(role = Role.Button, onClickLabel = "Streaming services") { servicesOpen = true },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                androidx.compose.material.icons.Icons.Outlined.Tune, contentDescription = "Streaming services",
                                tint = if (services.isNotEmpty()) MugiAether.Accent else MugiModern.Text, modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
                com.nuvio.app.mugi.MugiServices.Chips(16.dp)
                if (services.isNotEmpty()) Text(
                    "Showing titles on your services right now. Future streaming dates aren't announced here, so they're never guessed.",
                    color = MugiModern.Muted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                )
                if (servicesOpen) com.nuvio.app.mugi.MugiServices.Sheet(onDismiss = { servicesOpen = false })
            }
            val filterKey = "${kindNow.name}-${services.sorted().joinToString(",")}"
            Box(Modifier.fillMaxWidth().weight(1f)) {
                if (western == 0) {
                    AniDramaCalendarView(
                        key = "movies-calendar-$filterKey",
                        loader = { start, days -> CinemaReleases.movies(start, days, kindNow) },
                        filter = { true }, showDubBadge = false, onItemClick = open, onItemLongClick = long,
                    )
                } else if (western == 1) {
                    AniDramaCalendarView(
                        key = "tv-calendar-$filterKey",
                        loader = { start, days -> CinemaReleases.shows(start, days, kindNow) },
                        filter = { true }, showDubBadge = false, onItemClick = open, onItemLongClick = long,
                    )
                } else if (region == 0) {
                    AniDramaCalendarView(
                        key = "anime-calendar",
                        loader = { start, days -> AnimeRepository.schedule(start, days) },
                        filter = { true },
                        showDubBadge = true,
                        onItemClick = open,
                        onItemLongClick = long,
                    )
                } else {
                    val r = AniDramaRegion.entries[region]
                    AniDramaCalendarView(
                        key = "drama-calendar-$r",
                        loader = { start, days -> DramaRepository.schedule(r, start, days) },
                        filter = { true },
                        showDubBadge = false,
                        onItemClick = open,
                        onItemLongClick = long,
                    )
                }
            }
            }
        }
        }
    }
}

@Composable
private fun Segmented(labels: List<String>, selected: Int, onSelect: (Int) -> Unit, small: Boolean = false) {
    val shape = RoundedCornerShape(50)
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), contentAlignment = Alignment.Center) {
        Row(
            Modifier.widthIn(max = 520.dp).fillMaxWidth().height(if (small) 36.dp else 42.dp).clip(shape)
                .background(com.nuvio.app.mugi.MugiGlass.Smoke).border(1.dp, com.nuvio.app.mugi.MugiGlass.Edge, shape).padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            labels.forEachIndexed { i, l ->
                val on = i == selected
                Box(
                    Modifier.weight(1f).fillMaxHeight().clip(shape)
                        .background(if (on) MugiAether.Accent else Color.Transparent)
                        .clickable(role = Role.Tab, onClickLabel = l) { onSelect(i) }
                        .semantics { this.selected = on },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        l, color = if (on) Color(0xFF1A0A33) else MugiModern.Text,
                        fontSize = if (small) 13.sp else 14.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
