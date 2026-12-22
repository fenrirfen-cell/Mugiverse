package com.nuvio.app.features.streams

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Owner design 39386, right side (Dec 18): the MugiVerse Modern stream page — title beside the back button, the
 * All / Nuvio add-ons / Plugins tabs, an "All sources" picker with refresh, and stream cards that spell out quality,
 * video, audio and where the link comes from, with a play button and a "Details" fold for the full text.
 */
internal object MugiStreamsLook {
    val on: Boolean @Composable get() = com.nuvio.app.mugi.mugiOn() && com.nuvio.app.mugi.MugiAppStyle.modern
    val Coral = Color(0xFFF0524F)
    val Ink = Color(0xFFF7F2EE)
    val Muted = Color(0xFFCDBFB6)
    val Glass = Color.White.copy(alpha = 0.06f)
    val Rim = Color.White.copy(alpha = 0.20f)
}

/** Big title next to the back button (the back button itself is drawn by the screen). */
@Composable
internal fun MugiStreamsTitle(title: String, modifier: Modifier = Modifier) {
    Text(
        title.uppercase(),
        color = MugiStreamsLook.Ink, fontSize = 24.sp, fontWeight = FontWeight.Bold, lineHeight = 27.sp,
        maxLines = 2, overflow = TextOverflow.Ellipsis,
        modifier = modifier.fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
            .padding(start = 68.dp, end = 16.dp, top = 10.dp, bottom = 6.dp),
    )
}

/** All · Nuvio add-ons · Plugins (the same choice as the title page; changing it searches again). */
@Composable
internal fun MugiLinksTabs(metaId: String, onChanged: () -> Unit) {
    val modes by com.nuvio.app.readmode.FenrirLinkChoice.modes.collectAsState()
    val mode = modes[metaId] ?: com.nuvio.app.readmode.FenrirLinkChoice.Mode.All
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp).height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        com.nuvio.app.readmode.FenrirLinkChoice.Mode.entries.forEach { m ->
            val sel = m == mode
            Box(
                Modifier.weight(1f).height(48.dp).clickable {
                    if (!sel) { com.nuvio.app.readmode.FenrirLinkChoice.set(metaId, m); onChanged() }
                },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    m.label, color = if (sel) MugiStreamsLook.Coral else MugiStreamsLook.Ink,
                    fontSize = 16.sp, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1,
                )
                if (sel) Box(
                    Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp).size(width = 44.dp, height = 3.dp)
                        .clip(RoundedCornerShape(2.dp)).background(MugiStreamsLook.Coral),
                )
            }
        }
    }
    Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp).height(1.dp).background(Color.White.copy(alpha = 0.10f)))
}

/** "All sources ⌄" picker (one add-on at a time) and a refresh button. */
@Composable
internal fun MugiSourcesBar(
    groups: List<AddonStreamGroup>,
    selectedFilter: String?,
    onFilterSelected: (String?) -> Unit,
    onRefresh: () -> Unit,
) {
    val addonGroups = groups.filter { it.streams.isNotEmpty() || it.isLoading }
    var open by remember { mutableStateOf(false) }
    val refreshing = groups.any { it.isLoading }
    val label = addonGroups.firstOrNull { it.addonId == selectedFilter }?.addonName ?: "All sources"
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box {
            Row(
                Modifier.height(48.dp).clip(RoundedCornerShape(24.dp)).background(MugiStreamsLook.Glass)
                    .border(1.dp, MugiStreamsLook.Rim, RoundedCornerShape(24.dp))
                    .clickable { open = true }.padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(label, color = MugiStreamsLook.Ink, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(end = 10.dp))
                Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null, tint = MugiStreamsLook.Ink)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                DropdownMenuItem(text = { Text("All sources") }, onClick = { open = false; onFilterSelected(null) })
                addonGroups.forEach { g ->
                    DropdownMenuItem(
                        text = { Text(if (g.isLoading) "${g.addonName} · loading" else "${g.addonName} · ${g.streams.size}") },
                        onClick = { open = false; onFilterSelected(g.addonId) },
                    )
                }
            }
        }
        Spacer(Modifier.weight(1f))
        val rotation = rememberRefreshRotation(refreshing)
        Box(
            Modifier.size(48.dp).clip(CircleShape).background(MugiStreamsLook.Glass)
                .border(1.dp, MugiStreamsLook.Rim, CircleShape).clickable(onClick = onRefresh),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Refresh, contentDescription = "Search again", tint = MugiStreamsLook.Ink, modifier = Modifier.rotate(rotation.value))
        }
    }
}

/** What a stream's text says about it (only what's actually written there). */
internal data class MugiStreamFacts(
    val resolution: String?,
    val tags: List<String>,
    val video: String?,
    val audio: String?,
)

internal fun mugiStreamFacts(stream: StreamItem): MugiStreamFacts {
    val text = listOfNotNull(stream.streamLabel, stream.streamSubtitle, stream.name, stream.title).joinToString(" \n ")
    fun has(vararg words: String) = words.firstOrNull { Regex("(?i)(^|[^A-Za-z0-9])" + Regex.escape(it) + "($|[^A-Za-z0-9])").containsMatchIn(text) }
    val res = when {
        has("2160p", "4K", "UHD") != null -> "4K"
        has("1440p") != null -> "1440p"
        has("1080p") != null -> "1080p"
        has("720p") != null -> "720p"
        has("480p") != null -> "480p"
        else -> null
    }
    val tags = buildList {
        if (has("DV", "Dolby Vision", "DoVi") != null) add("DV")
        if (has("HDR10+") != null) add("HDR10+") else if (has("HDR10", "HDR") != null) add("HDR")
        if (has("10bit", "10-bit") != null) add("10-bit")
        if (has("REMUX") != null) add("REMUX")
    }
    val source = has("WEB-DL", "WEBDL", "WEBRip", "BluRay", "Blu-Ray", "BDRip", "HDTV", "CAM", "TS")?.let { if (it.equals("WEBDL", true)) "WEB-DL" else it }
    val codec = has("HEVC", "x265", "H.265", "H265", "AVC", "x264", "H.264", "H264", "AV1")?.let {
        when (it.uppercase()) { "X265", "H.265", "H265" -> "HEVC"; "X264", "H.264", "H264" -> "AVC"; else -> it.uppercase() }
    }
    val audioCodec = has("Atmos")?.let { a -> (has("DD+", "DDP", "EAC3", "TrueHD")?.let { "$it $a" } ?: a) }
        ?: has("DD+", "DDP", "EAC3", "TrueHD", "DTS-HD", "DTS", "AC3", "DD", "AAC", "Opus", "FLAC")
    val channels = has("7.1", "5.1", "2.0")
    val lang = has("English", "Multi", "Dual Audio", "Spanish", "French", "German", "Italian", "Japanese", "Korean", "Hindi")
    val audio = listOfNotNull(lang, listOfNotNull(audioCodec?.replace("DDP", "DD+"), channels).joinToString(" ").ifBlank { null })
        .joinToString(" · ").ifBlank { null }
    return MugiStreamFacts(res, tags, listOfNotNull(source, codec).joinToString(" · ").ifBlank { null }, audio)
}

private fun Long.mugiSize(): String {
    val gb = this / 1_073_741_824.0
    return if (gb >= 1) "${(gb * 10).toLong() / 10.0} GB" else "${this / 1_048_576} MB"
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MugiStreamCard(
    stream: StreamItem,
    enabled: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    isCurrent: Boolean,
    currentLabel: String?,
    partyLabel: String?,
    modifier: Modifier = Modifier,
    /** Its debrid service is playing on this other device. */
    takenBy: String? = null,
) {
    val facts = remember(stream) { mugiStreamFacts(stream) }
    var details by remember(stream) { mutableStateOf(false) }
    val shape = RoundedCornerShape(18.dp)
    val headline = stream.streamLabel.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
    Column(
        modifier.fillMaxWidth().clip(shape)
            .background(if (isCurrent) MugiStreamsLook.Coral.copy(alpha = 0.12f) else if (takenBy != null) Color.White.copy(alpha = 0.03f) else MugiStreamsLook.Glass)
            .border(1.dp, if (isCurrent) MugiStreamsLook.Coral.copy(alpha = 0.6f) else if (takenBy != null) Color.White.copy(alpha = 0.10f) else MugiStreamsLook.Rim, shape)
            .combinedClickable(enabled = enabled, onClick = onClick, onLongClick = onLongClick)
            .padding(start = 16.dp, end = 14.dp, top = 14.dp, bottom = 4.dp),
    ) {
        val dim = Modifier.alpha(if (takenBy == null) 1f else 0.42f)
        Row(dim, verticalAlignment = Alignment.CenterVertically) {
            Text(headline, color = MugiStreamsLook.Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            facts.resolution?.takeIf { !headline.contains(it, ignoreCase = true) || it == "4K" }?.let { Spacer(Modifier.width(8.dp)); MugiTag(it, accent = it == "4K") }
            facts.tags.take(2).forEach { Spacer(Modifier.width(6.dp)); MugiTag(it) }
            Spacer(Modifier.weight(1f))
            stream.behaviorHints.videoSize?.let { size ->
                Row(
                    Modifier.padding(start = 8.dp).clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.08f))
                        .border(1.dp, MugiStreamsLook.Rim, RoundedCornerShape(10.dp)).padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.Storage, contentDescription = null, tint = MugiStreamsLook.Ink, modifier = Modifier.size(13.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(size.mugiSize(), color = MugiStreamsLook.Ink, fontSize = 12.sp, maxLines = 1)
                }
            }
        }
        if (isCurrent && !currentLabel.isNullOrBlank()) Text(currentLabel, color = MugiStreamsLook.Coral, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        if (partyLabel != null) Text(partyLabel, color = MugiStreamsLook.Coral, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Row(dim.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                facts.video?.let { FactLine(Icons.Outlined.Movie, it) }
                facts.audio?.let { FactLine(Icons.Outlined.VolumeUp, it) }
                FactLine(Icons.Outlined.Layers, listOfNotNull(stream.addonName, stream.sourceName?.takeIf { it.isNotBlank() && it != stream.addonName }).joinToString(" · "))
            }
            Box(
                Modifier.size(52.dp).clip(CircleShape).border(2.dp, if (takenBy == null) MugiStreamsLook.Coral else MugiStreamsLook.Muted, CircleShape)
                    .clickable(enabled = enabled, onClick = onClick),
                contentAlignment = Alignment.Center,
            ) {
                if (takenBy == null) Icon(Icons.Filled.PlayArrow, contentDescription = "Play", tint = MugiStreamsLook.Ink, modifier = Modifier.size(28.dp))
                else Icon(Icons.Filled.Lock, contentDescription = "In use on $takenBy", tint = MugiStreamsLook.Ink, modifier = Modifier.size(23.dp))
            }
        }
        Box(Modifier.padding(top = 10.dp).fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.10f)))
        if (takenBy != null) Row(Modifier.fillMaxWidth().heightIn(min = 42.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(InUse))
            Spacer(Modifier.width(8.dp))
            Text("In use on $takenBy", color = InUse, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        } else Row(
            Modifier.fillMaxWidth().heightIn(min = 40.dp).clickable { details = !details },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Details", color = MugiStreamsLook.Muted, fontSize = 13.sp)
            Icon(if (details) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, contentDescription = null, tint = MugiStreamsLook.Muted, modifier = Modifier.size(18.dp))
        }
        if (details && takenBy == null) {
            Text(
                listOfNotNull(stream.streamLabel, stream.streamSubtitle).joinToString("\n"),
                color = MugiStreamsLook.Muted, fontSize = 12.sp, lineHeight = 17.sp,
                modifier = Modifier.padding(bottom = 10.dp),
            )
        }
    }
}

private val InUse = Color(0xFFFFC774)

@Composable
private fun MugiTag(text: String, accent: Boolean = false) {
    val c = if (accent) MugiStreamsLook.Coral else MugiStreamsLook.Ink
    Text(
        text, color = c, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).border(1.dp, c.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
            .background(if (accent) c.copy(alpha = 0.10f) else Color.Transparent)
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

@Composable
private fun FactLine(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = MugiStreamsLook.Muted, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, color = MugiStreamsLook.Ink, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
