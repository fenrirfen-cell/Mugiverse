package com.nuvio.app.mugi

import androidx.compose.ui.draw.paint
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.anidrama_nautical_background

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.ArrowDropUp
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.FiberNew
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** [mugiOn] outside composition (reads the current values; callers recompose through their own state). */
fun mugiOnNow(): Boolean =
    MugiStyle.enabled.value && com.nuvio.app.readmode.FenrirStyle.enabled.value && com.nuvio.app.readmode.ReadModeBridge.isAvailable

/** True when the MugiVerse look is showing (Android app, Fenrir style on, MugiVerse on). */
@Composable
fun mugiOn(): Boolean {
    val mugi by MugiStyle.enabled.collectAsStateWithLifecycle()
    val fenrir by com.nuvio.app.readmode.FenrirStyle.enabled.collectAsStateWithLifecycle()
    return mugi && fenrir && com.nuvio.app.readmode.ReadModeBridge.isAvailable
}

/** The colours a MugiVerse mode paints the app with (accent + its background). */
fun ColorScheme.mugi(mode: MugiMode): ColorScheme {
    val bg = MugiPalette.background(mode)
    if (MugiAppStyle.modern) return copy(
        primary = mode.accent,
        onPrimary = Color(0xFF1A0A33), // dark ink on the light Modern accent
        background = MugiModern.Background,
        surface = MugiModern.Surface,
        surfaceVariant = MugiModern.SurfaceHigh,
        // menus, sheets and dialogs: the shared glass body's average (same as the Library's theme)
        surfaceContainerLow = Color(0xFF221836),
        surfaceContainer = Color(0xFF221836),
        surfaceContainerHigh = Color(0xFF271C3E),
        surfaceContainerHighest = MugiModern.SurfaceHigh,
        onBackground = MugiModern.Text,
        onSurface = MugiModern.Text,
        onSurfaceVariant = MugiModern.Muted,
        outline = MugiModern.Border,
        outlineVariant = MugiModern.Border,
        secondaryContainer = mode.accent.copy(alpha = 0.22f),
        onSecondaryContainer = MugiModern.Text,
    )
    return copy(
        primary = mode.accent,
        onPrimary = Color.White,
        background = bg,
        surface = bg,
        secondaryContainer = mode.accent.copy(alpha = 0.28f),
        onSecondaryContainer = MugiPalette.Ivory,
    )
}

private val Violet = MugiMode.ANI_DRAMA.accent
private val BoxFill = Color(0xFF1C1430)
private val Edge = Color(0xFF3F3060)

private fun chipIcon(label: String): ImageVector = when (label.lowercase()) {
    "airing", "airing now" -> Icons.Rounded.LiveTv
    "trending" -> Icons.Rounded.Whatshot
    "popular" -> Icons.Rounded.BarChart
    "top 100" -> Icons.Rounded.EmojiEvents
    "top rated" -> Icons.Rounded.Star
    "seasons" -> Icons.Rounded.Layers
    "genres" -> Icons.Rounded.GridView
    "upcoming" -> Icons.Rounded.Event
    "calendar" -> Icons.Rounded.CalendarMonth
    "new" -> Icons.Rounded.FiberNew
    "networks" -> Icons.Rounded.Tv
    "dub" -> Icons.Rounded.RecordVoiceOver
    "sub" -> Icons.Rounded.Subtitles
    "both" -> Icons.Rounded.Check
    else -> Icons.Rounded.GraphicEq
}

/**
 * Every catalog row heading in MugiVerse: ivory serif title with a gold nautical glyph (telescope
 * for trending and streaming-provider rows, compass otherwise), the real source underneath, a
 * bronze line and a gold "See All ›" (only when the row had See all). Accent follows the mode.
 */
@Composable
fun MugiRowHeader(title: String, subtitle: String?, horizontalPadding: androidx.compose.ui.unit.Dp, onSeeAll: (() -> Unit)?) {
    if (MugiGlassCards.on()) { MugiCardTitle(title, Modifier.padding(horizontal = horizontalPadding), onAll = onSeeAll); return }
    // Ani-Drama rows: the name on a parchment scroll, "See all ›" in gold on the right
    Row(
        Modifier.fillMaxWidth().padding(start = (horizontalPadding - 6.dp).coerceAtLeast(0.dp), end = (horizontalPadding - 8.dp).coerceAtLeast(0.dp)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // the ribbon keeps its own width on the left; See all always sits at the right edge
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            MugiParchmentTab(title, curved = true)
        }
        if (onSeeAll != null) {
            Text(
                "See all ›",
                color = if (MugiAppStyle.modern) currentMugiMode().accent else AniDramaColors.Gold,
                fontFamily = if (MugiAppStyle.modern) null else MugiPlayfair,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                maxLines = 1,
                modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "See all $title", onClick = onSeeAll).padding(horizontal = 10.dp, vertical = 8.dp),
            )
        }
    }
}

// ---------------------------------------------------------------- Ani-Drama polish

/** The Ani-Drama colours (purple near the header, near-black below). */
object AniDramaColors {
    val BackgroundTop = Color(0xFF21102F)
    val BackgroundBottom = Color(0xFF090710)
    val Surface = Color(0xFF21142E)
    val CardBackground = Color(0xFF190F24)
    val CardBorder = Color(0xFF59347A)
    val Purple = Color(0xFF992BE8)
    // Modern: amethyst like the rest of Cinema (Dec 27: a leftover ice blue showed on the Calendar's chosen day) instead of Voyage violet and gold (calendar, chips)
    val PurpleDark: Color get() = if (MugiAppStyle.modern) Color(0xFF4B3580) else Color(0xFF59139E)
    val Gold: Color get() = if (MugiAppStyle.modern) Color(0xFFC9A7FF) else Color(0xFFD4AF65)
    val Ivory = Color(0xFFF5E8D0)
    val Secondary = Color(0xFFBDB0C8)
    val NavigationBackground = Color(0xFF110C19)
    val Divider = Color(0xFF382A43)
}

/** Which Ani-Drama category (index into AniDramaRegion) is showing; the header picker sets it. */
object MugiAniState {
    val region = kotlinx.coroutines.flow.MutableStateFlow(0)
    /** The drama category Asian Drama opens on (K-Drama until another is picked). */
    var lastDrama = 1
}

/** "Anime | Asian Drama" under the header: royal purple when chosen, gold rim, like Movies | TV Shows. */
@Composable
fun AniDramaKindSelector(selectedIndex: Int, onSelected: (Int) -> Unit, modifier: Modifier = Modifier) {
    if (MugiAppStyle.modern) {
        // Approved Modern: full-width "Anime | Asian Drama" toggle (K/C/J-Drama chips sit below it)
        val shape = RoundedCornerShape(50)
        val drama = selectedIndex != 0
        Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Row(
                Modifier.padding(horizontal = 16.dp).widthIn(max = 600.dp).fillMaxWidth().height(44.dp)
                    .clip(shape).background(com.nuvio.app.mugi.MugiGlass.Smoke).border(1.dp, com.nuvio.app.mugi.MugiGlass.Edge, shape).padding(3.dp),
            ) {
                listOf("Anime" to false, "Asian Drama" to true).forEach { (label, isDrama) ->
                    val selected = isDrama == drama
                    Box(
                        Modifier.weight(1f).fillMaxHeight().clip(shape)
                            .then(if (selected) Modifier.background(MugiMode.ANI_DRAMA.accent) else Modifier)
                            .clickable(role = Role.Tab, onClickLabel = label) {
                                if (!isDrama) onSelected(0) else if (!drama) onSelected(MugiAniState.lastDrama.coerceAtLeast(1))
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(label, color = if (selected) (if (com.nuvio.app.mugi.MugiAppStyle.modern) Color(0xFF1A0A33) else Color.White) else MugiModern.Text, fontWeight = FontWeight.Bold, fontSize = 19.sp, maxLines = 1)
                    }
                }
            }
        }
        return
    }
    // Voyage: a compact centred dropdown: Anime, or one of the Asian drama kinds
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        AniDramaCategorySelector(
            categories = com.nuvio.app.features.anidrama.AniDramaRegion.entries.map { it.label },
            selectedIndex = selectedIndex,
            onSelected = { i ->
                if (i != 0) MugiAniState.lastDrama = i
                onSelected(i)
            },
        )
    }
}

/** The Ani-Drama nautical chart (purple sea, compass, coastlines) behind the whole screen. */
@Composable
fun Modifier.aniDramaPremiumBackground(): Modifier = if (MugiAppStyle.modern) this.mugiAmethystPage() else this
    .background(AniDramaColors.BackgroundBottom)
    .paint(
        org.jetbrains.compose.resources.painterResource(Res.drawable.anidrama_nautical_background),
        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
    )

/** The Ani-Drama chart drawn once behind the whole screen (header, page and island area). */
@Composable
fun AniDramaBackdrop(modifier: Modifier = Modifier) {
    Box(modifier.aniDramaPremiumBackground())
}

/** "Anime ▾" in the header: opens Anime · K-Drama · C-Drama · J-Drama. */
@Composable
fun AniDramaCategorySelector(categories: List<String>, selectedIndex: Int, onSelected: (Int) -> Unit) {
    var expanded by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val shape = RoundedCornerShape(24.dp)
    val selected = categories.getOrElse(selectedIndex) { categories.first() }
    val modern = MugiAppStyle.modern
    Box {
        Row(
            Modifier
                .height(if (modern) 44.dp else 40.dp)
                .widthIn(min = 176.dp)
                .clip(shape)
                .background(if (modern) androidx.compose.ui.graphics.SolidColor(MugiModern.Surface) else androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFF2A1838), Color(0xFF180E22))))
                .border(1.5.dp, if (modern) androidx.compose.ui.graphics.SolidColor(MugiMode.ANI_DRAMA.accent) else androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFFF1CF7E), Color(0xFF9A7230))), shape)
                .clickable(role = Role.DropdownList, onClickLabel = "Choose category") { expanded = true }
                .padding(start = 18.dp, end = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Text(selected, color = if (modern) MugiModern.Text else AniDramaColors.Ivory, fontFamily = if (modern) null else MugiPlayfair, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1, modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp))
            Icon(
                if (expanded) Icons.Rounded.ArrowDropUp else Icons.Rounded.ArrowDropDown,
                contentDescription = null,
                tint = if (modern) MugiModern.Text else AniDramaColors.Gold,
                modifier = Modifier.size(22.dp),
            )
        }
        androidx.compose.material3.DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.width(180.dp),
            shape = RoundedCornerShape(14.dp),
            containerColor = if (modern) MugiModern.Surface else AniDramaColors.Surface,
            border = androidx.compose.foundation.BorderStroke(1.dp, if (modern) MugiModern.Border else AniDramaColors.Gold),
        ) {
            categories.forEachIndexed { i, category ->
                val active = i == selectedIndex
                androidx.compose.material3.DropdownMenuItem(
                    modifier = Modifier.background(if (active) (if (modern) MugiMode.ANI_DRAMA.accent.copy(alpha = 0.3f) else AniDramaColors.PurpleDark) else Color.Transparent),
                    text = { Text(category, color = if (modern) MugiModern.Text else AniDramaColors.Ivory, fontFamily = if (modern) null else MugiPlayfair, fontSize = 15.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal) },
                    trailingIcon = if (active) {
                        { Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = AniDramaColors.Ivory) }
                    } else null,
                    onClick = {
                        expanded = false
                        onSelected(i)
                    },
                )
            }
        }
    }
}

@Composable
fun AniDramaFilterChip(label: String, selected: Boolean, onClick: () -> Unit, icon: ImageVector? = null, trailing: ImageVector? = null, modifier: Modifier = Modifier) {
    // small pill with a gold edge; the chosen one is violet with a brighter gold edge
    val shape = RoundedCornerShape(50)
    if (MugiAppStyle.modern) {
        // Modern: flat pill; the chosen one fills with the world's colour
        val accent = MugiMode.ANI_DRAMA.accent
        Row(
            modifier
                .height(36.dp)
                .clip(shape)
                .background(if (selected) accent else MugiModern.Surface)
                .border(1.dp, if (selected) accent else MugiModern.Border, shape)
                .clickable(role = Role.Tab, onClickLabel = label, onClick = onClick)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            icon?.let {
                Icon(it, contentDescription = null, tint = if (selected) mugiOnFill(accent) else MugiModern.Muted, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(5.dp))
            }
            Text(label, color = if (selected) mugiOnFill(accent) else MugiModern.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            trailing?.let { Icon(it, contentDescription = null, tint = MugiModern.Muted, modifier = Modifier.size(18.dp)) }
        }
        return
    }
    val gold = androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFFF1CF7E), Color(0xFF9A7230)))
    Row(
        modifier
            .height(30.dp)
            .clip(shape)
            .background(
                if (selected) androidx.compose.ui.graphics.Brush.verticalGradient(listOf(AniDramaColors.Purple, AniDramaColors.PurpleDark))
                else androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xE62A1838), Color(0xE6180E22))),
            )
            .border(if (selected) 1.5.dp else 1.dp, if (selected) gold else androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xCCD4AF65), Color(0x998A6526))), shape)
            .clickable(role = Role.Tab, onClickLabel = label, onClick = onClick)
            .padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        icon?.let {
            Icon(it, contentDescription = null, tint = if (selected) AniDramaColors.Ivory else AniDramaColors.Gold, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(label, color = AniDramaColors.Ivory, fontFamily = MugiPlayfair, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        trailing?.let {
            Icon(it, contentDescription = null, tint = AniDramaColors.Gold, modifier = Modifier.size(18.dp))
        }
    }
}

/**
 * One swipeable row: the Dub / Sub / Both picker first (Anime only, a small dropdown), then every
 * menu (Airing … Calendar). The chosen menu scrolls into view by itself.
 */
@Composable
fun MugiAniFilterRow(
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    audioLabels: List<String>?,
    audioSelected: Int,
    onAudioSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    regionLabels: List<String>? = null,
    regionSelected: Int = 0,
    onRegionSelect: (Int) -> Unit = {},
) {
    val state = androidx.compose.foundation.lazy.rememberLazyListState()
    val offset = (if (audioLabels != null) 1 else 0) + (regionLabels?.size ?: 0)
    androidx.compose.runtime.LaunchedEffect(selected, offset) {
        val target = selected + offset
        val visible = state.layoutInfo.visibleItemsInfo
        val item = visible.firstOrNull { it.index == target }
        val fullyVisible = item != null && item.offset >= 0 &&
            item.offset + item.size <= state.layoutInfo.viewportEndOffset
        if (!fullyVisible) state.animateScrollToItem((target - 1).coerceAtLeast(0))
    }
    // compact: every menu in one swipeable row (no second row taking page space)
    // two rows: the menus first (swipe for Top 100, Seasons…), then Genres · Upcoming · Calendar
    val dedicated = listOf("Genres", "Upcoming", "Calendar")
    val second = labels.withIndex().filter { it.value in dedicated }
    androidx.compose.foundation.layout.Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    androidx.compose.foundation.lazy.LazyRow(
        state = state,
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        regionLabels?.forEachIndexed { i, label ->
            item(key = "region-$label") {
                AniDramaFilterChip(label = label, selected = i == regionSelected, onClick = { onRegionSelect(i) })
            }
        }
        if (audioLabels != null) {
            item(key = "audio") {
                var open by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box {
                        val label = audioLabels.getOrElse(audioSelected) { audioLabels.last() }
                        AniDramaFilterChip(
                            label = label,
                            selected = false,
                            onClick = { open = true },
                            icon = chipIcon(label),
                            trailing = Icons.Rounded.ArrowDropDown,
                        )
                        androidx.compose.material3.DropdownMenu(
                            expanded = open,
                            onDismissRequest = { open = false },
                            shape = RoundedCornerShape(14.dp),
                            containerColor = AniDramaColors.Surface,
                            border = androidx.compose.foundation.BorderStroke(1.dp, AniDramaColors.Gold),
                        ) {
                            audioLabels.forEachIndexed { i, l ->
                                val active = i == audioSelected
                                androidx.compose.material3.DropdownMenuItem(
                                    modifier = Modifier.background(if (active) AniDramaColors.PurpleDark else Color.Transparent),
                                    leadingIcon = { Icon(chipIcon(l), null, tint = AniDramaColors.Ivory, modifier = Modifier.size(18.dp)) },
                                    text = { Text(l, color = AniDramaColors.Ivory, fontSize = 14.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal) },
                                    trailingIcon = if (active) {
                                        { Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = AniDramaColors.Ivory) }
                                    } else null,
                                    onClick = { open = false; onAudioSelect(i) },
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(6.dp))
                    Box(Modifier.width(1.dp).height(28.dp).background(AniDramaColors.Gold.copy(alpha = 0.45f)))
                }
            }
        }
        labels.forEachIndexed { i, label ->
            if (label in dedicated) return@forEachIndexed
            item(key = "chip-$label") {
                AniDramaFilterChip(label = label, selected = i == selected, onClick = { onSelect(i) }, icon = chipIcon(label))
            }
        }
    }
    if (second.isNotEmpty()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            second.forEach { (i, label) ->
                AniDramaFilterChip(label = label, selected = i == selected, onClick = { onSelect(i) }, icon = chipIcon(label), modifier = Modifier.weight(1f))
            }
        }
    }
    }
}

@Composable
fun EpisodeLanguageBadge(isDub: Boolean) {
    if (MugiAppStyle.modern) {
        Box(Modifier.clip(RoundedCornerShape(5.dp)).background(Color(0xD9111318)).padding(horizontal = 6.dp, vertical = 2.dp)) {
            Text(if (isDub) "DUB" else "SUB", color = MugiModern.Text, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
        return
    }
    Box(
        Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(Color(0xE60B0710))
            .border(1.dp, Color(0xFFD4AF65), RoundedCornerShape(5.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(if (isDub) "DUB" else "SUB", color = Color(0xFFF1CF7E), fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}
