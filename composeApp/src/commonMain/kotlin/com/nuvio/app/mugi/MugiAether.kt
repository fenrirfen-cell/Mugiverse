package com.nuvio.app.mugi

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.app.features.anidrama.AnimeChip
import com.nuvio.app.features.anidrama.DramaChip
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Aether: Watch and Ani-Drama shown as one Cinema environment (Movies, TV Shows, Anime, Asian
 * Drama) next to Library (Read). Only the presentation changes: Movies / TV Shows are still
 * Watch's Home (its Movies | TV Shows kind), Anime / Asian Drama are still the Ani-Drama tab with
 * its own sources, history, trackers and discovery. Library opens Read through its own entry,
 * so Read's lock and the Secret Library's separate reveal apply exactly as before.
 */
object MugiAether {
    /**
     * The final Modern Assistant icon (supplied asset ic_mugi_assistant.xml): an outlined chat
     * bubble with a short tail and a small solid sparkle. Drawn white; tinted like the other icons.
     */
    val AssistantIcon: androidx.compose.ui.graphics.vector.ImageVector by lazy {
        androidx.compose.ui.graphics.vector.ImageVector.Builder(
            name = "MugiAssistant", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
        ).addPath(
            pathData = androidx.compose.ui.graphics.vector.addPathNodes(
                "M7,3.5 H17 A4.5,4.5 0,0 1,21.5 8 V14 A4.5,4.5 0,0 1,17 18.5 H11 L6.5,21 V18.4 A4.5,4.5 0,0 1,2.5 14 V8 A4.5,4.5 0,0 1,7 3.5 Z",
            ),
            fill = null,
            stroke = androidx.compose.ui.graphics.SolidColor(Color(0xFFF5F5F7)),
            strokeLineWidth = 1.9f,
            strokeLineJoin = androidx.compose.ui.graphics.StrokeJoin.Round,
        ).addPath(
            pathData = androidx.compose.ui.graphics.vector.addPathNodes(
                "M12,6.8 Q12.8,10.2 16.2,11 Q12.8,11.8 12,15.2 Q11.2,11.8 7.8,11 Q11.2,10.2 12,6.8 Z",
            ),
            fill = androidx.compose.ui.graphics.SolidColor(Color(0xFFF5F5F7)),
        ).build()
    }

    /** Ice blue, the approved Aether accent (Modern). */
    val Accent = Color(0xFFC9A7FF)
    private val OnAccent = Color(0xFF1A0A33)

    /**
     * The Cinema side last shown (Watch's Home = Movies/TV, or Ani-Drama), where Library returns to.
     * Until Atlas ships, the compass tap and the island swipe move between Cinema and Library only.
     */
    var lastCinema: MugiMode = MugiMode.WATCH

    /** Ani-Drama opens its calendar when this changes (Calendar button). */
    val calendarRequest = MutableStateFlow(0)

    /** The Cinema bar is the Modern header; Voyage keeps its own until its phase. */
    val on: Boolean get() = MugiAppStyle.modern

    /** Where Cinema | Library starts under the logo row (was 84, then 80). */
    val environmentTop = 58.dp
    /** The glass card with the tabs and the source pills, and the space under it. */
    val tabsCard = 92.dp
    val tabsGap = 8.dp
    /** Gap between Cinema | Library and the categories (was 8). */
    val categoryGap = 4.dp
    /** Calendar / Catalogs / Sources row: 50 high with 5 above and below (buttons 40, were 44). */
    val toolsRowHeight = 50.dp
    val toolsRowPad = 5.dp

    /**
     * Height the Cinema bar adds besides the category row: Cinema | Library (44) + gap + the tools
     * row, less its bottom padding (the page starts right under the buttons). Kept equal to what's
     * drawn, so the page never overlaps or leaves a gap.
     */
    // design handoff p.4: no Cinema | Library row any more (the island's Library button switches), so only the
    // tools row adds height under the category tabs
    // (0 while the page draws them under its hero)
    val extraHeight get() = if (MugiPageTools.onPage) 0.dp else toolsRowHeight - toolsRowPad
    /** modeBarHeight's share above Cinema | Library beyond the standard 70: environmentTop - 70 + toolsRowPad. */
    // (the tabs' own 50 dp are counted there already)
    val logoExtra get() = environmentTop - 70.dp + (tabsCard - 50.dp) + tabsGap

    enum class Category(val label: String) { MOVIES("Movies"), TV("TV Shows"), ANIME("Anime"), DRAMA("Asian Drama") }

    /** Cinema | Library: Library goes into Read (which asks for its lock when it's on). */
    @Composable
    fun EnvironmentRow(onLibrary: () -> Unit, modifier: Modifier = Modifier) {
        Row(modifier.fillMaxWidth().height(44.dp).padding(horizontal = 16.dp)) {
            listOf("Cinema" to true, "Library" to false).forEach { (label, selected) ->
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(enabled = !selected, role = Role.Tab, onClickLabel = "Open $label") { onLibrary() }
                        .semantics { this.selected = selected },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom,
                ) {
                    Text(
                        label,
                        color = if (selected) MugiModern.Text else MugiModern.Muted,
                        fontSize = 16.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(8.dp))
                    Box(
                        Modifier
                            .fillMaxWidth(0.86f)
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (selected) Accent else Color.Transparent),
                    )
                }
            }
        }
    }

    /**
     * Calendar (left) and Sources (right): compact matching buttons, no arrows (they open, not drop
     * down). Movies / TV Shows add the Catalogs shortcut between them (icon only on narrow screens).
     */
    @Composable
    fun ToolsRow(
        onCalendar: () -> Unit,
        onSources: (() -> Unit)?,
        modifier: Modifier = Modifier,
        onCatalogs: (() -> Unit)? = null,
        sliders: (@Composable (Modifier) -> Unit)? = null,
        genres: (@Composable (Modifier) -> Unit)? = null,
        /** Anime / Asian Drama (handoff p.5): Airing and region / audio parts after Calendar. */
        parts: List<@Composable (Modifier) -> Unit> = emptyList(),
        /** Under the hero, as separate soft buttons (see [MugiPageTools]). */
        onPage: Boolean = false,
    ) {
        if (onPage) {
            MugiPageTools.Pills(
                parts = buildList {
                    add { m -> RailPart("Calendar", Icons.Outlined.CalendarMonth, onCalendar, m) }
                    addAll(parts)
                    if (onCatalogs != null) add { m -> RailPart("Catalogs", Icons.Outlined.Layers, onCatalogs, m) }
                    if (onSources != null) add { m -> RailPart("Sources", Icons.Outlined.Layers, onSources, m) }
                    if (genres != null) add(genres)
                },
                small = sliders,
            )
            return
        }
        // design handoff p.4 / prototype: ONE clear-glass rail — Calendar | Catalogs | sliders — thin dividers
        val shape = RoundedCornerShape(50)
        Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Row(
                // Dec 17 (owner approved, landscape mockup): as wide as the Library's rails (no 600 dp cap, same side margin)
                Modifier.fillMaxWidth().height(toolsRowHeight).padding(horizontal = 12.dp, vertical = toolsRowPad)
                    .clip(shape)
                    .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0x66443070), Color(0x77170F2A))))
                    .border(1.dp, Color(0x40E0CCFF), shape),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RailPart("Calendar", Icons.Outlined.CalendarMonth, onCalendar, Modifier.weight(1f))
                parts.forEach { part -> RailDivider(); part(Modifier.weight(1f)) }
                if (onCatalogs != null) { RailDivider(); RailPart("Catalogs", Icons.Outlined.Layers, onCatalogs, Modifier.weight(1f)) }
                if (onSources != null) { RailDivider(); RailPart("Sources", Icons.Outlined.Layers, onSources, Modifier.weight(1f)) }
                if (genres != null) { RailDivider(); genres(Modifier.weight(1f)) }
                if (sliders != null) { RailDivider(); sliders(Modifier.width(56.dp)) }
            }
        }
    }

    /** The Anime / Asian Drama rail's state (handoff p.5), shared by the header rail and the Ani-Drama page. */
    object AniRail {
        val animeChip = MutableStateFlow(0)
        val dramaChip = MutableStateFlow(0)
        val audio = MutableStateFlow(com.nuvio.app.features.anidrama.AnimeAudioFilter.Both.ordinal)
    }

    /** Airing and the other discovery lists share one menu for each category. */
    @Composable
    fun AiringListsPart(drama: Boolean, modifier: Modifier) {
        val flow = if (drama) AniRail.dramaChip else AniRail.animeChip
        val chip by flow.collectAsState()
        val lists = if (drama) {
            DramaChip.entries.filterNot { it == DramaChip.Calendar }.map { it.label to it.ordinal }
        } else {
            listOf(
                AnimeChip.Airing,
                AnimeChip.Trending,
                AnimeChip.Popular,
                AnimeChip.Top100,
                AnimeChip.Upcoming,
                AnimeChip.Seasons,
                AnimeChip.Genres,
            ).map { it.label to it.ordinal }
        }
        val currentList = lists.firstOrNull { it.second == chip }
        var menu by androidx.compose.runtime.remember(drama) { androidx.compose.runtime.mutableStateOf(false) }
        var repeats by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
        val hideRepeats by com.nuvio.app.features.home.RepeatRows.on.collectAsState()
        val hiddenByPage by com.nuvio.app.features.home.RepeatRows.hidden.collectAsState()
        val hiddenHere = hiddenByPage["anidrama"].orEmpty().size
        Box(modifier.fillMaxHeight()) {
            RailPart(
                label = (currentList ?: lists.first()).first,
                icon = Icons.Outlined.Explore,
                onClick = { menu = true },
                modifier = Modifier.fillMaxSize(),
                active = currentList != null,
                arrow = true,
            )
            androidx.compose.material3.DropdownMenu(
                expanded = menu,
                onDismissRequest = { menu = false },
                modifier = Modifier.widthIn(min = 152.dp),
                shape = RoundedCornerShape(14.dp),
                containerColor = MugiGlass.Panel,
                border = androidx.compose.foundation.BorderStroke(1.dp, MugiGlass.Edge),
            ) {
                lists.forEach { (label, index) ->
                    val isSelected = chip == index
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text(label, color = if (isSelected) MugiFold.Cyan else MugiModern.Text) },
                        modifier = Modifier.semantics { selected = isSelected },
                        trailingIcon = {
                            if (isSelected) {
                                Icon(Icons.Rounded.Check, contentDescription = null, tint = MugiFold.Cyan)
                            }
                        },
                        onClick = {
                            menu = false
                            flow.value = index
                        },
                    )
                }
                // the Catalogs menu (and its Repeats tab) is only on Movies / TV Shows: this is the way in here (owner, Dec 27)
                Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).height(1.dp).background(Color(0x33E0CCFF)))
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text("Repeat rows", color = MugiModern.Text) },
                    trailingIcon = { Text(if (!hideRepeats) "Off" else if (hiddenHere == 0) "None" else "$hiddenHere hidden", color = MugiFold.Cyan, fontSize = 13.sp) },
                    onClick = { menu = false; repeats = true },
                )
            }
            if (repeats) RepeatRowsSheet("anidrama") { repeats = false }
        }
    }

    /** Anime: Both / Sub / Dub. Asian Drama: K-Drama / C-Drama / J-Drama. */
    @Composable
    fun RegionPart(drama: Boolean, modifier: Modifier) {
        val audio by AniRail.audio.collectAsState()
        val region by MugiAniState.region.collectAsState()
        val dramas = com.nuvio.app.features.anidrama.AniDramaRegion.entries.filter { it.isDrama }
        val audios = com.nuvio.app.features.anidrama.AnimeAudioFilter.entries
        val label = if (drama) com.nuvio.app.features.anidrama.AniDramaRegion.entries.getOrNull(region)?.takeIf { it.isDrama }?.label ?: dramas.first().label
            else audios[audio.coerceIn(0, audios.lastIndex)].label
        var menu by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
        Box(modifier.fillMaxHeight()) {
            RailPart(label, if (drama) Icons.Outlined.Public else Icons.Outlined.Translate, { menu = true }, Modifier.fillMaxSize())
            androidx.compose.material3.DropdownMenu(
                expanded = menu, onDismissRequest = { menu = false },
                shape = RoundedCornerShape(14.dp), containerColor = MugiGlass.Panel,
                border = androidx.compose.foundation.BorderStroke(1.dp, MugiGlass.Edge),
            ) {
                val options = if (drama) dramas.map { it.label } else audios.map { it.label }
                options.forEachIndexed { i, o ->
                    val picked = o == label
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text(o, color = if (picked) MugiFold.Cyan else MugiModern.Text) },
                        onClick = {
                            menu = false
                            if (drama) {
                                val r = dramas[i].ordinal
                                MugiAniState.lastDrama = r
                                MugiAniState.region.value = r
                            } else {
                                AniRail.audio.value = i
                            }
                        },
                    )
                }
            }
        }
    }

    /** Sliders = Browse feed: every discovery list of the category (Trending, Popular, Seasons, Genres…). */
    @Composable
    fun AniSlidersButton(drama: Boolean, modifier: Modifier) {
        val flow = if (drama) AniRail.dramaChip else AniRail.animeChip
        val chip by flow.collectAsState()
        val labels = if (drama) com.nuvio.app.features.anidrama.DramaChip.entries.map { it.label }
            else com.nuvio.app.features.anidrama.AnimeChip.entries.map { it.label }
        var menu by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
        Box(
            modifier.fillMaxHeight().clickable(role = Role.Button, onClickLabel = "Browse feed: ${labels.getOrNull(chip)}") { menu = true },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.Tune, contentDescription = "Browse feed: ${labels.getOrNull(chip)}", tint = if (chip != 0) MugiFold.Cyan else MugiModern.Text, modifier = Modifier.size(20.dp))
            androidx.compose.material3.DropdownMenu(
                expanded = menu, onDismissRequest = { menu = false },
                shape = RoundedCornerShape(14.dp), containerColor = MugiGlass.Panel,
                border = androidx.compose.foundation.BorderStroke(1.dp, MugiGlass.Edge),
            ) {
                labels.forEachIndexed { i, l ->
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text(l, color = if (i == chip) MugiFold.Cyan else MugiModern.Text) },
                        onClick = { menu = false; flow.value = i },
                    )
                }
            }
        }
    }

    @Composable
    private fun RailDivider() { Box(Modifier.width(1.dp).fillMaxHeight(0.6f).background(Color(0x33E0CCFF))) }

    @Composable
    private fun RailPart(
        label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit, modifier: Modifier,
        active: Boolean = false, arrow: Boolean = false,
    ) {
        androidx.compose.foundation.layout.BoxWithConstraints(
            modifier.fillMaxHeight().clickable(role = Role.Button, onClickLabel = "Open $label", onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
          // four parts on the Fold cover: the icon gives way so the label stays whole
          val roomy = maxWidth >= 100.dp
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
          ) {
            val tint = if (active) MugiFold.Cyan else MugiModern.Text
            if (roomy) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(label, color = tint, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (arrow) Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = MugiModern.Muted, modifier = Modifier.size(16.dp))
          }
        }
    }

    @Composable
    private fun ToolButton(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit, modifier: Modifier) {
        val shape = RoundedCornerShape(12.dp)
        Row(
            modifier
                .fillMaxHeight()
                .clip(shape)
                .background(MugiGlass.Smoke)
                .border(1.dp, MugiGlass.Edge, shape)
                .clickable(role = Role.Button, onClickLabel = "Open $label", onClick = onClick)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(icon, contentDescription = null, tint = MugiModern.Text, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text(label, color = MugiModern.Text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }

    /** Movies · TV Shows · Anime · Asian Drama: text tabs with an accent underline (design handoff p.2/p.4). */
    @Composable
    fun CategorySelector(selected: Category, onSelect: (Category) -> Unit, modifier: Modifier = Modifier) {
        Box(modifier.fillMaxWidth().padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
            // Dec 17 (owner approved): spread over the full width like the rail under it (no 600 dp cap)
            Row(Modifier.fillMaxWidth().height(44.dp)) {
                Category.entries.forEach { c ->
                    val on = c == selected
                    Column(
                        Modifier
                            .weight(if (c == Category.DRAMA) 1.25f else 1f)
                            .fillMaxHeight()
                            .clickable(role = Role.Tab, onClickLabel = c.label) { onSelect(c) }
                            .semantics { this.selected = on },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Bottom,
                    ) {
                        Text(
                            c.label,
                            color = if (on) MugiModern.Text else MugiModern.Muted,
                            fontSize = 14.sp,
                            fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                        Spacer(Modifier.height(7.dp))
                        Box(
                            Modifier.fillMaxWidth(0.7f).height(3.dp).clip(RoundedCornerShape(2.dp))
                                .background(if (on) Accent else Color.Transparent),
                        )
                    }
                }
            }
        }
    }

    /**
     * Compact discovery controls: a pill per choice. A pill either opens the compact Browse menu
     * (icon + label + check, anchored under the pill, same width) or, with [Choice.onOpen], hands
     * off to its own surface (e.g. the Genres sheet). The arrow turns 180° while open.
     */
    class Choice(
        val icon: androidx.compose.ui.graphics.vector.ImageVector?,
        val options: List<String>,
        val selected: Int,
        val optionIcons: List<androidx.compose.ui.graphics.vector.ImageVector?>? = null,
        val label: String? = null,
        val isOpen: Boolean = false,
        val onOpen: (() -> Unit)? = null,
        val onPick: (Int) -> Unit,
    )

    @Composable
    fun DiscoveryRow(choices: List<Choice>, modifier: Modifier = Modifier, horizontalPadding: androidx.compose.ui.unit.Dp = 16.dp) {
        Row(
            modifier.fillMaxWidth().padding(horizontal = horizontalPadding, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            choices.forEach { c -> Dropdown(c, Modifier.weight(1f)) }
        }
    }

    @Composable
    fun Arrow(open: Boolean) {
        val turn by androidx.compose.animation.core.animateFloatAsState(
            if (open) 180f else 0f,
            androidx.compose.animation.core.tween(220, easing = androidx.compose.animation.core.FastOutSlowInEasing),
            label = "arrow",
        )
        Icon(
            androidx.compose.material.icons.Icons.Rounded.KeyboardArrowDown, contentDescription = null,
            tint = if (open) Accent else MugiModern.Muted,
            modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = turn },
        )
    }

    @Composable
    private fun Dropdown(c: Choice, modifier: Modifier) {
        var menu by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
        val open = menu || c.isOpen
        var width by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(0) }
        val density = androidx.compose.ui.platform.LocalDensity.current
        val shape = RoundedCornerShape(12.dp)
        val label = c.label ?: c.options.getOrNull(c.selected) ?: ""
        Box(modifier) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .onSizeChanged { width = it.width }
                    .clip(shape)
                    .background(MugiGlass.Smoke)
                    .border(1.dp, if (open) Accent else MugiModern.Border, shape)
                    .clickable(role = Role.DropdownList, onClickLabel = "Change $label") {
                        if (c.onOpen != null) c.onOpen.invoke() else menu = true
                    }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (c.icon != null) {
                    Icon(c.icon, contentDescription = null, tint = MugiModern.Text, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                }
                Text(label, color = MugiModern.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Arrow(open)
            }
            if (c.onOpen == null) CompactMenu(menu, { menu = false }, c.options, c.optionIcons, c.selected, with(density) { width.toDp() }) { i -> menu = false; c.onPick(i) }
        }
    }

    /** The compact Browse menu: anchored under its trigger, same width, icon + label + check. */
    @Composable
    fun CompactMenu(
        expanded: Boolean,
        onDismiss: () -> Unit,
        options: List<String>,
        icons: List<androidx.compose.ui.graphics.vector.ImageVector?>?,
        selected: Int,
        width: androidx.compose.ui.unit.Dp,
        onPick: (Int) -> Unit,
    ) {
        androidx.compose.material3.DropdownMenu(
            expanded = expanded,
            onDismissRequest = onDismiss,
            containerColor = MugiGlass.Panel,
            shape = RoundedCornerShape(14.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, MugiGlass.Edge),
            offset = androidx.compose.ui.unit.DpOffset(0.dp, 6.dp),
            modifier = Modifier.width(width.coerceAtLeast(180.dp)).heightIn(max = 340.dp),
        ) {
            options.forEachIndexed { i, o ->
                val sel = i == selected
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 1.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (sel) Accent.copy(alpha = 0.14f) else Color.Transparent)
                        .clickable(role = Role.Button) { onPick(i) }
                        .height(38.dp)
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    icons?.getOrNull(i)?.let {
                        Icon(it, contentDescription = null, tint = if (sel) Accent else MugiModern.Text, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(12.dp))
                    }
                    Text(
                        o, color = if (sel) Accent else MugiModern.Text, fontSize = 14.sp,
                        fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                    )
                    if (sel) Icon(androidx.compose.material.icons.Icons.Rounded.Check, contentDescription = "Selected", tint = Accent, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}
