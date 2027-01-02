package com.nuvio.app.mugi

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.app.features.home.HomeCatalogSettingsItem
import com.nuvio.app.features.home.HomeCatalogSettingsRepository
import com.nuvio.app.features.home.RepeatRows
import nuvio.composeapp.generated.resources.mugi_launcher_icon
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Aether catalog organizer (Modern, Movies / TV Shows). Everything here reads and writes the
 * existing Home catalog settings (per profile, synced): hide = the row's existing on/off,
 * reorder = the existing order, pin = a local mark plus an ordinary reorder. No network calls.
 */
object MugiCatalogs {
    /** Home scrolls to this catalog key (the nonce lets the same row be picked twice). */
    data class Jump(val key: String, val nonce: Long)

    val jump = MutableStateFlow<Jump?>(null)

    /** Set by Home: the catalog keys that have a row on screen right now (loaded, with titles). */
    val renderedKeys = MutableStateFlow<Set<String>>(emptySet())

    /** Opened from the control row or the slim bar. */
    val sheetOpen = MutableStateFlow(false)

    /** Opens the menu on Repeats (from the "rows hidden" message). */
    fun openRepeats() { startOnRepeats = true; sheetOpen.value = true }
    private var startOnRepeats = false

    /** Catalog keys that belong on Home for this category (no collections; they keep their own place). */
    fun forKind(items: List<HomeCatalogSettingsItem>, kind: WatchKind): List<HomeCatalogSettingsItem> =
        items.filter { !it.isCollection && MugiWatch.matches(it.type, kind) }

    private var nonce = 0L
    private var handled = 0L
    fun requestJump(key: String) { jump.value = Jump(key, ++nonce) }

    /** True once per request (Home coming back later must not repeat an old jump). */
    fun claim(j: Jump): Boolean {
        if (j.nonce <= handled) return false
        handled = j.nonce
        return true
    }

    /** Slim toolbar shown once the Cinema header has scrolled away: category + Catalogs. */
    @Composable
    fun SlimBar(
        label: String, onCatalogs: (() -> Unit)?, modifier: Modifier = Modifier,
        /** Anime / Asian Drama: the list menu and K / C / J or Sub / Dub, as in the full header (they were out of reach once you scrolled). */
        parts: List<@Composable (Modifier) -> Unit> = emptyList(),
        onSourcePicked: () -> Unit = {},
    ) {
        val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        Box(
            modifier
                .fillMaxWidth()
                // taps stay here: the header's buttons behind it opened the Calendar and menus (owner's video, Dec 27)
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(top = top),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .height(44.dp)
                    .mugiGlassBody(22.dp)
                    .padding(start = 3.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // the icon opens its menu from here too
                com.nuvio.app.readmode.FenrirWordmarkSourceButton(onPicked = onSourcePicked, label = { _ ->
                    androidx.compose.foundation.Image(
                        org.jetbrains.compose.resources.painterResource(nuvio.composeapp.generated.resources.Res.drawable.mugi_launcher_icon), contentDescription = "Menu",
                        modifier = Modifier.size(36.dp).clip(androidx.compose.foundation.shape.CircleShape),
                    )
                })
                Spacer(Modifier.width(10.dp))
                Text(
                    label, color = MugiModern.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                if (onCatalogs != null) CatalogsButton(onCatalogs, bordered = false)
                parts.forEach { part ->
                    Box(Modifier.width(1.dp).height(22.dp).background(MugiModern.Border))
                    part(Modifier.width(118.dp))
                }
            }
        }
    }

    /** "☰ Catalogs": compact; icon only when there's no room (it keeps its spoken label). */
    @Composable
    fun CatalogsButton(onClick: () -> Unit, bordered: Boolean = true, iconOnly: Boolean = false, modifier: Modifier = Modifier) {
        val shape = RoundedCornerShape(12.dp)
        Row(
            modifier
                .fillMaxHeight()
                .clip(shape)
                .then(if (bordered) Modifier.background(MugiGlass.Smoke).border(1.dp, MugiGlass.Edge, shape) else Modifier)
                .clickable(role = Role.Button, onClickLabel = "Open catalogs", onClick = onClick)
                .semantics { if (iconOnly) this.contentDescription = "Catalogs" }
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(Icons.AutoMirrored.Outlined.List, contentDescription = null, tint = MugiModern.Text, modifier = Modifier.size(20.dp))
            if (!iconOnly) {
                Spacer(Modifier.width(8.dp))
                Text("Catalogs", color = MugiModern.Text, fontSize = 14.sp, maxLines = 1)
            }
        }
    }

    private enum class Tab(val label: String) { ALL("All"), PINNED("Pinned"), HIDDEN("Hidden"), REPEATS("Repeats") }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    fun Sheet(kind: WatchKind, onDismiss: () -> Unit) {
        val state by HomeCatalogSettingsRepository.uiState.collectAsState()
        val rendered by renderedKeys.collectAsState()
        val all = remember(state.items, kind) { forKind(state.items, kind) }
        var tab by remember { mutableStateOf(if (startOnRepeats) Tab.REPEATS else Tab.ALL).also { startOnRepeats = false } }
        val hiddenByPage by RepeatRows.hidden.collectAsState()
        val repeats = remember(hiddenByPage) { RepeatRows.all(hiddenByPage) }
        var query by remember { mutableStateOf("") }
        var editing by remember { mutableStateOf(false) }
        var undo by remember { mutableStateOf<HomeCatalogSettingsItem?>(null) }
        var notice by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(undo) { if (undo != null) { delay(5_000); undo = null } }
        LaunchedEffect(notice) { if (notice != null) { delay(3_000); notice = null } }
        // the same name from two add-ons: show which add-on each one is
        val dupNames = remember(all) { all.groupBy { it.displayTitle.lowercase() }.filterValues { it.size > 1 }.keys }
        val shown = remember(all, tab, query) {
            val q = query.trim().lowercase()
            all.filter {
                when (tab) {
                    Tab.ALL -> it.enabled
                    Tab.PINNED -> it.enabled && it.pinned
                    Tab.HIDDEN -> !it.enabled
                    Tab.REPEATS -> false
                }
            }.filter { q.isEmpty() || it.displayTitle.lowercase().contains(q) || it.addonName.lowercase().contains(q) }
        }
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            containerColor = MugiGlass.Panel,
            contentColor = MugiModern.Text,
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Catalogs", fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = MugiModern.Text, modifier = Modifier.weight(1f))
                    if (editing) {
                        Text(
                            "Done", color = MugiAether.Accent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { editing = false }.padding(8.dp),
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                // All / Pinned / Hidden / Repeats
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    Tab.entries.forEach { t ->
                        val on = t == tab
                        val count = when (t) { Tab.ALL -> 0; Tab.PINNED -> all.count { it.enabled && it.pinned }; Tab.HIDDEN -> all.count { !it.enabled }; Tab.REPEATS -> repeats.size }
                        Column(
                            Modifier.width(androidx.compose.foundation.layout.IntrinsicSize.Max).clip(RoundedCornerShape(8.dp))
                                .clickable(role = Role.Tab) { tab = t; editing = false }
                                .semantics { selected = on },
                        ) {
                            Row(Modifier.heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(t.label, color = if (on) MugiModern.Text else MugiModern.Muted, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                if (count > 0) Text("$count", color = MugiAether.Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 5.dp))
                            }
                            Box(Modifier.fillMaxWidth().height(2.5.dp).clip(RoundedCornerShape(2.dp)).background(if (on) MugiAether.Accent else Color.Transparent))
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                if (tab != Tab.REPEATS) {
                    // search
                    Row(
                        Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(12.dp))
                            .border(1.dp, MugiGlass.Edge, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Outlined.Search, contentDescription = null, tint = MugiModern.Muted, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Box(Modifier.weight(1f)) {
                            if (query.isEmpty()) Text("Search catalogs…", color = MugiModern.Muted, fontSize = 15.sp)
                            BasicTextField(
                                value = query, onValueChange = { query = it }, singleLine = true,
                                textStyle = TextStyle(color = MugiModern.Text, fontSize = 15.sp),
                                cursorBrush = SolidColor(MugiAether.Accent),
                                modifier = Modifier.fillMaxWidth().semantics { this.contentDescription = "Search catalogs" },
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }
                if (tab == Tab.REPEATS) RepeatsList()
                else if (shown.isEmpty()) {
                    Text(
                        when {
                            query.isNotBlank() -> "No catalogs match \"$query\"."
                            tab == Tab.PINNED -> "Pin a catalog to keep it near the top."
                            tab == Tab.HIDDEN -> "Nothing hidden. Hidden catalogs come back from here."
                            else -> "No catalogs for ${kind.label} from your add-ons yet."
                        },
                        color = MugiModern.Muted, fontSize = 14.sp, modifier = Modifier.padding(vertical = 24.dp),
                    )
                } else {
                    LazyColumn(
                        Modifier.fillMaxWidth().heightIn(max = 420.dp).clip(RoundedCornerShape(14.dp))
                            .background(MugiGlass.Smoke).border(1.dp, MugiGlass.Edge, RoundedCornerShape(14.dp)),
                    ) {
                        items(shown, key = { it.key }) { item ->
                            val pos = all.filter { it.enabled }.indexOfFirst { it.key == item.key }
                            val lastPos = all.count { it.enabled } - 1
                            CatalogRow(
                                item = item,
                                secondary = if (item.displayTitle.lowercase() in dupNames || query.isNotBlank()) item.addonName else null,
                                editing = editing && tab != Tab.HIDDEN,
                                canUp = pos > 0, canDown = pos in 0 until lastPos,
                                onOpen = {
                                    if (!item.enabled) return@CatalogRow
                                    if (item.key in rendered) { requestJump(item.key); onDismiss() }
                                    else if (repeats.any { it.key == item.key }) tab = Tab.REPEATS
                                    else notice = "${item.displayTitle} is still loading or has no ${kind.label.lowercase()} right now."
                                },
                                onPin = { HomeCatalogSettingsRepository.setPinned(item.key, !item.pinned) },
                                onHide = { HomeCatalogSettingsRepository.setEnabled(item.key, false); undo = item },
                                onRestore = { HomeCatalogSettingsRepository.setEnabled(item.key, true); notice = "${item.displayTitle} is back on Home" },
                                onUp = { moveWithin(all, item, -1) },
                                onDown = { moveWithin(all, item, +1) },
                            )
                        }
                    }
                }
                if (tab == Tab.ALL && !editing && shown.size > 1 && query.isBlank()) {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(10.dp))
                            .clickable(role = Role.Button) { editing = true }.padding(12.dp),
                        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Outlined.SwapVert, contentDescription = null, tint = MugiAether.Accent, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Manage catalog order", color = MugiAether.Accent, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    }
                }
                val u = undo
                val n = notice
                if (u != null || n != null) {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(12.dp))
                            .background(MugiGlass.Smoke).border(1.dp, MugiGlass.Edge, RoundedCornerShape(12.dp))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MugiAether.Accent, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(if (u != null) "Catalog hidden" else n.orEmpty(), color = MugiModern.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        if (u != null) {
                            Text(
                                "Undo", color = MugiAether.Accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) {
                                    HomeCatalogSettingsRepository.setEnabled(u.key, true); undo = null
                                }.padding(6.dp),
                            )
                        }
                    }
                }
                // (the sheet already keeps clear of the navigation bar; no second inset here)
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    /** Move among this category's visible catalogs, as one step of the existing order. */
    private fun moveWithin(all: List<HomeCatalogSettingsItem>, item: HomeCatalogSettingsItem, dir: Int) {
        val visible = all.filter { it.enabled }
        val i = visible.indexOfFirst { it.key == item.key }
        val other = visible.getOrNull(i + dir) ?: return
        val full = HomeCatalogSettingsRepository.uiState.value.items
        val from = full.indexOfFirst { it.key == item.key }
        val to = full.indexOfFirst { it.key == other.key }
        if (from >= 0 && to >= 0) HomeCatalogSettingsRepository.moveByIndex(from, to)
    }

    @Composable
    private fun CatalogRow(
        item: HomeCatalogSettingsItem,
        secondary: String?,
        editing: Boolean,
        canUp: Boolean,
        canDown: Boolean,
        onOpen: () -> Unit,
        onPin: () -> Unit,
        onHide: () -> Unit,
        onRestore: () -> Unit,
        onUp: () -> Unit,
        onDown: () -> Unit,
    ) {
        var menu by remember { mutableStateOf(false) }
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .clickable(enabled = item.enabled && !editing, role = Role.Button, onClickLabel = "Go to ${item.displayTitle}", onClick = onOpen)
                .semantics {
                    customActions = buildList {
                        if (item.enabled) {
                            add(CustomAccessibilityAction(if (item.pinned) "Unpin" else "Pin") { onPin(); true })
                            add(CustomAccessibilityAction("Hide from Home") { onHide(); true })
                            if (canUp) add(CustomAccessibilityAction("Move up") { onUp(); true })
                            if (canDown) add(CustomAccessibilityAction("Move down") { onDown(); true })
                        } else {
                            add(CustomAccessibilityAction("Show on Home") { onRestore(); true })
                        }
                    }
                }
                .padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                Text(item.displayTitle, color = if (item.enabled) MugiModern.Text else MugiModern.Muted, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (secondary != null) Text(secondary, color = MugiModern.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            when {
                editing -> {
                    IconButton(onClick = onUp, enabled = canUp) {
                        Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Move ${item.displayTitle} up", tint = if (canUp) MugiModern.Text else MugiModern.Border)
                    }
                    IconButton(onClick = onDown, enabled = canDown) {
                        Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Move ${item.displayTitle} down", tint = if (canDown) MugiModern.Text else MugiModern.Border)
                    }
                }
                !item.enabled -> {
                    Text(
                        "Show", color = MugiAether.Accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onRestore).padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
                else -> {
                    IconButton(onClick = onPin) {
                        Icon(
                            if (item.pinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                            contentDescription = if (item.pinned) "Unpin ${item.displayTitle}" else "Pin ${item.displayTitle}",
                            tint = if (item.pinned) MugiAether.Accent else MugiModern.Muted,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Box {
                        IconButton(onClick = { menu = true }) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "More for ${item.displayTitle}", tint = MugiModern.Muted)
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = MugiModern.SurfaceHigh) {
                            DropdownMenuItem(text = { Text("Hide from Home", color = MugiModern.Text) }, onClick = { menu = false; onHide() })
                            if (canUp) DropdownMenuItem(text = { Text("Move up", color = MugiModern.Text) }, onClick = { menu = false; onUp() })
                            if (canDown) DropdownMenuItem(text = { Text("Move down", color = MugiModern.Text) }, onClick = { menu = false; onDown() })
                        }
                    }
                }
            }
        }
    }
}
