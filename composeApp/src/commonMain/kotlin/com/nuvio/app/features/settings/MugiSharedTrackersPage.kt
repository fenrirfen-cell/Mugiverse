package com.nuvio.app.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.core.ui.nuvio
import com.nuvio.app.features.simkl.SimklAuthUiState
import com.nuvio.app.features.simkl.SimklConnectionMode
import com.nuvio.app.features.trakt.TraktAuthUiState
import com.nuvio.app.features.trakt.TraktConnectionMode
import com.nuvio.app.mugi.MugiTrackersRow

/**
 * Design handoff p.17 "Shared Trackers": one list for Cinema and Library.
 * Watching: Trakt, AniList (Anime & manga), MyAnimeList (Anime & manga), Simkl, MDBList.
 * Manga & comics: Kitsu, MangaUpdates. Novels: NovelUpdates. "More trackers" (collapsed): MangaBaka · NovelList,
 * RanobeDB · Shikimori, Hikka, Bangumi · Komga, Kavita, Suwayomi (Two-way). A connected tracker from More stays in the
 * visible part. Status on the right: "Connected · account", "Sign in" or "Unavailable" (real state only).
 * Trakt / Simkl / MDBList open their existing provider card inline (same sign-in, keys, sync and disconnect).
 * The Library Source / Watch Progress controls and the rest of the tracking page follow unchanged.
 */
internal object SharedTrackers {
    enum class Group(val label: String) { Watching("Watching"), Manga("Manga & comics"), Novels("Novels"), Regional("Regional"), SelfHosted("Self-hosted") }

    /** Reader tracker ids (eu.kanade.tachiyomi.data.track.TrackerManager). */
    data class Spec(val key: String, val name: String, val group: Group, val more: Boolean, val readerId: Long? = null, val note: String? = null, val twoWay: Boolean = false, val badge: String, val color: Long)

    val specs = listOf(
        Spec("trakt", "Trakt", Group.Watching, false, badge = "T", color = 0xFFB31332),
        Spec("anilist", "AniList", Group.Watching, false, readerId = 2L, note = "Anime & manga", badge = "AL", color = 0xFF1268A8),
        Spec("mal", "MyAnimeList", Group.Watching, false, readerId = 1L, note = "Anime & manga", badge = "MAL", color = 0xFF2E51A2),
        Spec("simkl", "Simkl", Group.Watching, false, badge = "S", color = 0xFF2B2B2B),
        Spec("mdblist", "MDBList", Group.Watching, false, badge = "MDB", color = 0xFF4C3A8F),
        Spec("kitsu", "Kitsu", Group.Manga, false, readerId = 3L, badge = "K", color = 0xFFE8453C),
        Spec("mangaupdates", "MangaUpdates", Group.Manga, false, readerId = 7L, badge = "MU", color = 0xFFF0912E),
        Spec("novelupdates", "NovelUpdates", Group.Novels, false, readerId = 100L, badge = "NU", color = 0xFF2A5DB0),
        Spec("mangabaka", "MangaBaka", Group.Manga, true, readerId = 11L, badge = "MB", color = 0xFF222222),
        Spec("novellist", "NovelList", Group.Novels, true, readerId = 101L, badge = "NL", color = 0xFF2F6FD6),
        Spec("ranobedb", "RanobeDB", Group.Novels, true, readerId = 102L, badge = "RDB", color = 0xFF8A3FC1),
        Spec("shikimori", "Shikimori", Group.Regional, true, readerId = 4L, badge = "S", color = 0xFF7D3BD6),
        Spec("hikka", "Hikka", Group.Regional, true, readerId = 10L, badge = "H", color = 0xFF19A6E0),
        Spec("bangumi", "Bangumi", Group.Regional, true, readerId = 5L, badge = "B", color = 0xFFE86C8D),
        Spec("komga", "Komga", Group.SelfHosted, true, readerId = 6L, twoWay = true, badge = "K", color = 0xFF2F6FD6),
        Spec("kavita", "Kavita", Group.SelfHosted, true, readerId = 8L, twoWay = true, badge = "K", color = 0xFF1C9E6A),
        Spec("suwayomi", "Suwayomi", Group.SelfHosted, true, readerId = 9L, twoWay = true, badge = "S", color = 0xFF4A3CC9),
    )

    sealed interface Status {
        data class Connected(val account: String?) : Status
        data object SignIn : Status
        data object Unavailable : Status
    }

    fun label(s: Status): String = when (s) {
        is Status.Connected -> if (s.account.isNullOrBlank()) "Connected" else "Connected · ${s.account}"
        Status.SignIn -> "Sign in"
        Status.Unavailable -> "Unavailable"
    }

    /** Pure: which rows are visible now (main groups + connected "More" ones), and which stay in "More trackers". */
    fun split(status: (Spec) -> Status): Pair<List<Spec>, List<Spec>> {
        val visible = specs.filter { !it.more || status(it) is Status.Connected }
        val more = specs.filter { it.more && status(it) !is Status.Connected }
        return visible to more
    }
}

internal fun LazyListScope.mugiSharedTrackersContent(
    isTablet: Boolean,
    traktUiState: TraktAuthUiState,
    simklUiState: SimklAuthUiState,
    mdbListConnected: Boolean,
) {
    item(key = "mugi-shared-trackers") {
        MugiSharedTrackersList(isTablet, traktUiState, simklUiState, mdbListConnected)
    }
}

@Composable
private fun MugiSharedTrackersList(
    isTablet: Boolean,
    traktUiState: TraktAuthUiState,
    simklUiState: SimklAuthUiState,
    mdbListConnected: Boolean,
) {
    val reader by MugiTrackersRow.readerTrackers.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { MugiTrackersRow.refreshReader?.invoke() }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var moreOpen by rememberSaveable { mutableStateOf(false) }
    val status: (SharedTrackers.Spec) -> SharedTrackers.Status = { s ->
        when (s.key) {
            "trakt" -> when {
                traktUiState.mode == TraktConnectionMode.CONNECTED -> SharedTrackers.Status.Connected(traktUiState.username)
                !traktUiState.credentialsConfigured -> SharedTrackers.Status.Unavailable
                else -> SharedTrackers.Status.SignIn
            }
            "simkl" -> when {
                simklUiState.mode == SimklConnectionMode.CONNECTED -> SharedTrackers.Status.Connected(simklUiState.username)
                !simklUiState.credentialsConfigured -> SharedTrackers.Status.Unavailable
                else -> SharedTrackers.Status.SignIn
            }
            "mdblist" -> if (mdbListConnected) SharedTrackers.Status.Connected(null) else SharedTrackers.Status.SignIn
            else -> {
                val r = s.readerId?.let { id -> reader?.get(id) }
                when {
                    r == null -> SharedTrackers.Status.Unavailable
                    r.loggedIn -> SharedTrackers.Status.Connected(r.account)
                    else -> SharedTrackers.Status.SignIn
                }
            }
        }
    }
    val (visible, more) = SharedTrackers.split(status)
    val onRow: (SharedTrackers.Spec) -> Unit = { s ->
        when (s.key) {
            "trakt", "simkl", "mdblist" -> open = if (open == s.key) null else s.key
            else -> s.readerId?.let { id -> MugiTrackersRow.readerSignIn?.invoke(id) }
        }
    }
    Column(Modifier.fillMaxWidth()) {
        SharedTrackers.Group.entries.forEach { g ->
            val rows = visible.filter { it.group == g }
            if (rows.isEmpty()) return@forEach
            TrackerGroupLabel(g.label)
            SettingsGroup(isTablet = isTablet) {
                rows.forEachIndexed { i, s ->
                    if (i > 0) SettingsGroupDivider(isTablet = isTablet)
                    TrackerRow(s, status(s), expanded = open == s.key, onClick = { onRow(s) })
                    if (open == s.key) {
                        Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
                            TrackingProviderCards(
                                isTablet = isTablet,
                                traktUiState = traktUiState,
                                simklUiState = simklUiState,
                                only = when (s.key) { "trakt" -> TrackingBrand.TRAKT; "simkl" -> TrackingBrand.SIMKL; else -> TrackingBrand.MDBLIST },
                            )
                        }
                    }
                }
            }
        }
        if (more.isNotEmpty()) {
            Spacer(Modifier.padding(top = 6.dp))
            SettingsGroup(isTablet = isTablet) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp)
                        .clickable(role = Role.Button, onClickLabel = if (moreOpen) "Hide more trackers" else "Show more trackers") { moreOpen = !moreOpen }
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("More trackers", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.nuvio.colors.textPrimary, modifier = Modifier.weight(1f))
                    Icon(if (moreOpen) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = MaterialTheme.nuvio.colors.textPrimary)
                }
                if (moreOpen) {
                    SharedTrackers.Group.entries.forEach { g ->
                        val rows = more.filter { it.group == g }
                        if (rows.isEmpty()) return@forEach
                        TrackerGroupLabel(g.label, inner = true)
                        rows.forEachIndexed { i, s ->
                            if (i > 0) SettingsGroupDivider(isTablet = isTablet)
                            TrackerRow(s, status(s), expanded = false, onClick = { onRow(s) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackerGroupLabel(text: String, inner: Boolean = false) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.nuvio.colors.textMuted,
        modifier = Modifier.padding(start = if (inner) 16.dp else 4.dp, top = if (inner) 8.dp else 14.dp, bottom = 6.dp),
    )
}

@Composable
private fun TrackerRow(s: SharedTrackers.Spec, status: SharedTrackers.Status, expanded: Boolean, onClick: () -> Unit) {
    val tokens = MaterialTheme.nuvio
    val statusText = SharedTrackers.label(status)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = "${s.name}${s.note?.let { ", $it" } ?: ""}, $statusText" }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TrackerBadge(s)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(s.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = tokens.colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (s.twoWay) {
                    Spacer(Modifier.width(8.dp))
                    Text("Two-way", fontSize = 11.sp, color = Color(0xFF3DDC97), maxLines = 1)
                }
            }
            if (s.note != null) Text(s.note, style = MaterialTheme.typography.bodySmall, color = tokens.colors.textMuted, maxLines = 1)
        }
        Spacer(Modifier.width(8.dp))
        Text(
            statusText,
            style = MaterialTheme.typography.bodyMedium,
            color = when (status) {
                is SharedTrackers.Status.Connected -> tokens.colors.textPrimary
                SharedTrackers.Status.SignIn -> tokens.colors.textMuted
                SharedTrackers.Status.Unavailable -> tokens.colors.textMuted.copy(alpha = 0.7f)
            },
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TrackerBadge(s: SharedTrackers.Spec) {
    val painter = when (s.key) {
        "trakt" -> integrationLogoPainter(IntegrationLogo.Trakt)
        "simkl" -> integrationLogoPainter(IntegrationLogo.Simkl)
        "mdblist" -> integrationLogoPainter(IntegrationLogo.MdbList)
        else -> null
    }
    Box(
        Modifier.size(30.dp).clip(RoundedCornerShape(7.dp)).background(Color(s.color)),
        contentAlignment = Alignment.Center,
    ) {
        if (painter != null) {
            androidx.compose.foundation.Image(painter, contentDescription = null, modifier = Modifier.size(22.dp))
        } else {
            Text(s.badge, color = Color.White, fontSize = if (s.badge.length > 2) 9.sp else 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}
