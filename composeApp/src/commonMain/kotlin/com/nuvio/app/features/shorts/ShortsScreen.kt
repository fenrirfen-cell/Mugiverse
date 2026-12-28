package com.nuvio.app.features.shorts

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.nuvio.app.core.ui.NuvioModalBottomSheet
import com.nuvio.app.core.ui.NuvioToastController
import com.nuvio.app.core.ui.PlatformBackHandler
import com.nuvio.app.features.tube.TubeRules
import com.nuvio.app.mugi.MugiBarSpace
import com.nuvio.app.mugi.MugiGlass
import com.nuvio.app.mugi.MugiModern
import com.nuvio.app.voyage.VoyageBridge
import com.nuvio.app.voyage.nowMs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

internal object ShortsColors {
    val Rose = Color(0xFFFF9DB4)
    val Ink = Color(0xFF3A0A1C)
    val Page = Color(0xFF1A0612)
    val Panel = Color(0xFF3A1628)
}

/** The pages behind the bottom bar's buttons while you're in Shorts (owner-approved mockup, Dec 24). */
object ShortsNav {
    enum class Page(val label: String) { HOME("Home"), HISTORY("History"), SAVED("Saved"), SITES("Sites") }

    val page = MutableStateFlow(Page.HOME)
    val toTop = MutableStateFlow(0)

    /** Tapping the page you're on goes back to its top. */
    fun go(to: Page) { if (page.value == to) toTop.value++ else page.value = to }
}

/** Shorts: Home, History, Saved and Sites, picked in the bottom bar; settings are a page of their own. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ShortsScreen(modifier: Modifier = Modifier) {
    LaunchedEffect(Unit) { ShortsStore.ensureLoaded(); ShortsBridge.prepare?.invoke() }
    val data by ShortsStore.state.collectAsState()
    val page by ShortsNav.page.collectAsState()
    val lists = ShortsNav.Page.entries.associateWith { rememberLazyListState() }
    var adding by rememberSaveable { mutableStateOf(false) }
    var settings by rememberSaveable { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<ShortSite?>(null) }
    var held by remember { mutableStateOf<ShortSite?>(null) }
    var clearing by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf<Ask?>(null) }
    val open: (ShortDrama) -> Unit = { ShortsBridge.open?.invoke(it.url, it.site) }

    LaunchedEffect(Unit) {
        val seen = ShortsNav.toTop.value
        ShortsNav.toTop.collect { if (it != seen) { settings = false; lists.getValue(ShortsNav.page.value).animateScrollToItem(0) } }
    }
    LaunchedEffect(Unit) {
        // another page from the bottom bar closes the settings
        ShortsNav.page.drop(1).collect { settings = false }
    }
    PlatformBackHandler(enabled = settings || page != ShortsNav.Page.HOME) { if (settings) settings = false else ShortsNav.page.value = ShortsNav.Page.HOME }

    com.nuvio.app.mugi.ToTopHost(
        bottom = MugiBarSpace.height.value + 12.dp, fill = ShortsColors.Panel, arrow = ShortsColors.Rose,
        modifier = modifier.fillMaxSize().drawBehind {
            drawRect(ShortsColors.Page)
            fun glow(x: Float, y: Float, r: Float, c: Color) {
                val at = Offset(size.width * x, size.height * y)
                val radius = minOf(size.width, size.height) * r
                drawCircle(Brush.radialGradient(listOf(c, Color.Transparent), at, radius), radius, at)
            }
            glow(0.85f, 0.08f, 1.1f, Color(0x57FF6E96))
            glow(0f, 0.8f, 0.95f, Color(0x4DB4285A))
        },
    ) {
        if (settings) ShortsSettings(
            data, onBack = { settings = false }, onAdd = { adding = true }, onSite = { held = it },
            onClear = if (ShortsBridge.clearBrowsing != null) ({ clearing = true }) else null,
        ) else BoxWithConstraints(Modifier.fillMaxSize()) {
            // as many as fit: 3 on a phone, more on an open foldable
            val across = ((maxWidth - 22.dp) / 122.dp).toInt().coerceAtLeast(3)
            val tiles = ((maxWidth - 16.dp) / TileWidth).toInt().coerceAtLeast(3)
            LazyColumn(
                state = lists.getValue(page).also { com.nuvio.app.mugi.ReturnToTop(it) },
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 14.dp,
                    bottom = MugiBarSpace.height.value + 20.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (page) {
                    ShortsNav.Page.HOME -> {
                        item(key = "title") {
                            Row(Modifier.fillMaxWidth().padding(end = 12.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.weight(1f)) { Heading("Shorts", 26) }
                                ShortsUpdateButton()
                                Spacer(Modifier.width(8.dp))
                                SettingsButton { settings = true }
                            }
                        }
                        data.last?.let { d -> item(key = "last") { CarryOnCard(d, data.labelOn(d.url, d.site), { open(d) }) { asking = Ask("Take ${d.title} off the Resume card?") { ShortsStore.forgetLast() } } } }
                        if (data.sites.isEmpty()) item(key = "first") { FirstSiteCard { adding = true } }
                        val recent = data.recentRow().take(across * 4)
                        if (recent.isNotEmpty()) {
                            item(key = "recent-title") { Heading("Recently watched", 20) }
                            posters("recent", recent, across, data, open) { d -> asking = Ask("Remove ${d.title} from Recently watched?") { ShortsStore.forgetRecent(d) } }
                        } else if (data.last == null && data.sites.isNotEmpty()) item(key = "none") {
                            Empty("Nothing watched yet. Pick a site to start.", "Open Sites") { ShortsNav.page.value = ShortsNav.Page.SITES }
                        }
                    }
                    ShortsNav.Page.HISTORY -> {
                        val today = VoyageBridge.localDay(nowMs())
                        val days = data.history({ VoyageBridge.localDay(it) }) { TubeRules.dayName(it, today) }
                        item(key = "title") {
                            Row(Modifier.fillMaxWidth().padding(end = 6.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.weight(1f)) { Heading("History", 26) }
                                if (days.isNotEmpty()) TextButton(onClick = { asking = Ask("Clear your History? Saved dramas stay.", "Clear") { ShortsStore.clearHistory() } }) {
                                    Text("Clear", color = ShortsColors.Rose, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                        if (days.isEmpty()) item(key = "none") { Empty("What you watch shows up here.") }
                        days.forEach { (day, seen) ->
                            item(key = "day-$day") { Heading(day, 20) }
                            posters("on-$day", seen, across, data, open, "Remove from History") { d -> asking = Ask("Remove ${d.title} from History?") { ShortsStore.forgetWatched(d) } }
                        }
                    }
                    ShortsNav.Page.SAVED -> {
                        item(key = "title") { Title("Saved") }
                        if (data.saved.isEmpty()) item(key = "none") { Empty("Tap the bookmark at the top while you watch, and the drama is kept here.") }
                        else posters("saved", data.saved, across, data, open, "Remove from Saved") { d -> asking = Ask("Remove ${d.title} from Saved?") { ShortsStore.toggleSaved(d) } }
                    }
                    ShortsNav.Page.SITES -> {
                        item(key = "title") { Title("Sites") }
                        val shelf = buildList<ShortSite?> { addAll(data.shelf()); add(null) }
                        items(shelf.chunked(tiles), key = { row -> row.first()?.url ?: "add" }) { row ->
                            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                                row.forEach { s ->
                                    Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                                        if (s == null) AddTile("Add a site") { adding = true } else SiteTile(s, { ShortsBridge.open?.invoke(s.url, s.name) }) { held = s }
                                    }
                                }
                                repeat(tiles - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
        }
    }

    if (adding) AddSiteSheet { adding = false }
    held?.let { s ->
        SiteSheet(
            s,
            onRename = { held = null; renaming = s },
            onClear = ShortsBridge.clearSite?.let { clear ->
                {
                    held = null
                    asking = Ask("Clear ${s.label}'s data? This removes its cookies, sign-in and saved pages. The site and your dramas stay.", "Clear", "Cancel") {
                        clear(s.url) { ok -> NuvioToastController.show(if (ok) "${s.label}'s data cleared" else "That didn't work. Close the app, open it and try again.") }
                    }
                }
            },
            onRemove = { held = null; asking = Ask("Remove ${s.label}? Saved dramas stay.") { ShortsStore.removeSite(s) } },
        ) { held = null }
    }
    renaming?.let { s -> RenameDialog(s) { renaming = null } }
    if (clearing) {
        AlertDialog(
            onDismissRequest = { clearing = false },
            containerColor = ShortsColors.Panel,
            title = { Text("Clear browsing data?", color = MugiModern.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold) },
            text = { Text("This removes cookies, sign-ins and saved pages from your Shorts sites. Your sites, pins, saved and recently watched dramas stay.", color = MugiModern.Text, fontSize = 16.sp, lineHeight = 22.sp) },
            confirmButton = {
                TextButton(onClick = {
                    clearing = false
                    ShortsBridge.clearBrowsing?.invoke { ok ->
                        NuvioToastController.show(if (ok) "Browsing data cleared" else "That didn't work. Close the app, open it and try again.")
                    }
                }) { Text("Clear", color = ShortsColors.Rose, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { clearing = false }) { Text("Cancel", color = MugiModern.Text) } },
        )
    }
    asking?.let { ask ->
        AlertDialog(
            onDismissRequest = { asking = null },
            containerColor = ShortsColors.Panel,
            text = { Text(ask.question, color = MugiModern.Text, fontSize = 16.sp, lineHeight = 22.sp) },
            confirmButton = { TextButton(onClick = { asking = null; ask.action() }) { Text(ask.yes, color = ShortsColors.Rose, fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = { asking = null }) { Text(ask.no, color = MugiModern.Text) } },
        )
    }
}

/** Rows of posters, [across] next to each other. */
private fun LazyListScope.posters(
    name: String, dramas: List<ShortDrama>, across: Int, data: ShortsData, open: (ShortDrama) -> Unit,
    holdLabel: String = "Remove from Recently watched", onHold: (ShortDrama) -> Unit,
) = items(dramas.chunked(across), key = { row -> name + "|" + row.first().site + "|" + row.first().title }) { row ->
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        row.forEach { d -> DramaPoster(d, data.labelOn(d.url, d.site), { open(d) }, holdLabel, Modifier.weight(1f)) { onHold(d) } }
        repeat(across - row.size) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
private fun Title(text: String) = Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) { Heading(text, 26) }

@Composable
private fun Empty(text: String, action: String? = null, onAction: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(18.dp)).background(Color(0x1FFF9DB4)).padding(18.dp)) {
        Text(text, color = MugiModern.Text, fontSize = 16.sp, lineHeight = 22.sp)
        if (action != null) { Spacer(Modifier.height(12.dp)); RosePill(action, null, onAction) }
    }
}

/** A question before something goes away. */
private class Ask(val question: String, val yes: String = "Remove", val no: String = "Keep", val action: () -> Unit)

/** Your own name for a site. Left empty, the site's own name comes back. */
@Composable
private fun RenameDialog(site: ShortSite, onDone: () -> Unit) {
    var text by rememberSaveable(site.url) { mutableStateOf(site.label) }
    val save = { ShortsStore.rename(site, text); onDone() }
    AlertDialog(
        onDismissRequest = onDone,
        containerColor = ShortsColors.Panel,
        title = { Text("Rename site", color = MugiModern.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold) },
        text = {
            OutlinedTextField(
                value = text, onValueChange = { text = it.take(40) }, label = { Text("Name") }, placeholder = { Text(site.name, color = MugiModern.Muted) }, singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { save() }),
                shape = RoundedCornerShape(14.dp), colors = fieldColors(), modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(onClick = save) { Text("Save", color = ShortsColors.Rose, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancel", color = MugiModern.Text) } },
    )
}

@Composable
internal fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = ShortsColors.Rose, focusedLabelColor = ShortsColors.Rose, cursorColor = ShortsColors.Rose,
    unfocusedBorderColor = Color(0x66FFFFFF), unfocusedLabelColor = MugiModern.Muted,
    focusedTextColor = MugiModern.Text, unfocusedTextColor = MugiModern.Text, errorTextColor = MugiModern.Text,
)

@Composable
private fun SettingsButton(onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(CircleShape).background(ShortsColors.Rose.copy(alpha = 0.16f))
            .clickable(role = Role.Button, onClickLabel = "Open Shorts settings", onClick = onClick).semantics { contentDescription = "Shorts settings" },
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.Rounded.Tune, null, tint = ShortsColors.Rose, modifier = Modifier.size(24.dp)) }
}

@Composable
private fun Heading(text: String, size: Int) {
    Text(
        text, color = MugiModern.Text, fontSize = size.sp, fontWeight = FontWeight.Bold, maxLines = 1,
        modifier = Modifier.padding(horizontal = 16.dp).semantics { heading() },
    )
}

/** The page's own picture, or a plain rose light when the site gives none. */
@Composable
internal fun ShortsArt(image: String?, modifier: Modifier = Modifier) {
    Box(modifier.background(Brush.verticalGradient(listOf(Color(0xFFC2466B), Color(0xFF5E1732), Color(0xFF1E0713))))) {
        if (image != null) AsyncImage(model = image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CarryOnCard(d: ShortDrama, site: String, onOpen: () -> Unit, onHold: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 220.dp).clip(shape).background(Color(0xFF1A0713)).border(1.dp, Color(0x33FFFFFF), shape)
            .combinedClickable(onClickLabel = "Resume ${d.title}", onLongClickLabel = "Remove", onLongClick = onHold, onClick = onOpen),
    ) {
        Box(Modifier.matchParentSize(), contentAlignment = Alignment.CenterEnd) { ShortsArt(d.image, Modifier.fillMaxHeight().fillMaxWidth(0.7f)) }
        Box(Modifier.matchParentSize().background(Brush.horizontalGradient(0.3f to Color(0xFF1A0713), 0.7f to Color(0x801A0713), 1f to Color(0x331A0713))))
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth(0.72f).padding(18.dp)) {
            Text(d.title, color = Color(0xFFFFF6EC), fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 27.sp, lineHeight = 31.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            Text(if (d.episode != null) "${d.episode} on $site" else site, color = Color(0xFFE9DCE6), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(14.dp))
            RosePill("Resume", Icons.Rounded.PlayArrow, onOpen)
        }
    }
}

@Composable
internal fun RosePill(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector?, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, color: Color = ShortsColors.Rose, ink: Color = ShortsColors.Ink) {
    Row(
        modifier.heightIn(min = 46.dp).clip(CircleShape).background(color.copy(alpha = if (enabled) 1f else 0.4f))
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = label, onClick = onClick).padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) { Icon(icon, null, tint = ink, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(6.dp)) }
        Text(label, color = ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DramaPoster(d: ShortDrama, site: String, onOpen: () -> Unit, holdLabel: String, modifier: Modifier, onHold: () -> Unit) {
    Column(modifier) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(12.dp))
                .combinedClickable(onClickLabel = "Open ${d.title}", onLongClickLabel = holdLabel, onLongClick = onHold, onClick = onOpen),
        ) {
            ShortsArt(d.image, Modifier.fillMaxSize())
            if (d.image == null) Text(
                d.title, color = Color(0xFFFFF6EC), fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 19.sp,
                textAlign = TextAlign.Center, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.align(Alignment.Center).padding(8.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(d.title, color = MugiModern.Text, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
        Text(d.episode ?: site, color = MugiModern.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun SiteBadge(name: String, url: String, size: Dp = 40.dp) {
    val icons = remember(url) { ShortsRules.iconsOf(url) }
    var at by remember(url) { mutableIntStateOf(0) }
    var shown by remember(url) { mutableStateOf(false) }
    var big by remember(url) { mutableStateOf(true) }
    val tilePx = with(LocalDensity.current) { size.toPx() }
    val color = BadgeColors[(ShortsRules.hostOf(url) ?: name).sumOf { it.code } % BadgeColors.size]
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.3f)).background(if (shown && !big) SmallIconTile else color), contentAlignment = Alignment.Center) {
        // the letter stays until the site's own icon is there (some sites have none)
        if (!shown) Text(name.take(1).uppercase(), color = Color.White, fontSize = (size.value * 0.44f).sp, fontWeight = FontWeight.Bold)
        icons.getOrNull(at)?.let { icon ->
            AsyncImage(
                model = icon, contentDescription = null, contentScale = if (big) ContentScale.Crop else ContentScale.Fit,
                onSuccess = { big = it.result.image.width * 2 >= tilePx; shown = true }, onError = { shown = false; big = true; at++ },
                // a big enough icon fills the tile; a small one would only get blurry, so it sits on a quiet dark tile
                modifier = if (big) Modifier.fillMaxSize() else Modifier.size(size * 0.66f),
            )
        }
    }
}

private val SmallIconTile = Color(0xFF2E1322)
private val BadgeColors = listOf(Color(0xFFC23D63), Color(0xFF7A4FD0), Color(0xFF1F7F8C), Color(0xFFB0562A), Color(0xFF3F63C4))

/** Wide enough for a name like "Dramaexpress"; the 60 dp icon still lines up with the page's edge. */
private val TileWidth = 92.dp

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SiteTile(site: ShortSite, onOpen: () -> Unit, onHold: () -> Unit) {
    Column(
        Modifier.width(TileWidth).clip(RoundedCornerShape(12.dp))
            .combinedClickable(role = Role.Button, onClickLabel = "Open ${site.label}", onLongClickLabel = "More for ${site.label}", onLongClick = onHold, onClick = onOpen)
            .padding(start = 2.dp, end = 2.dp, top = 7.dp, bottom = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box {
            SiteBadge(site.label, site.url, 60.dp)
            if (site.pinned) Box(
                Modifier.align(Alignment.TopEnd).offset(x = 5.dp, y = (-5).dp).size(22.dp).clip(CircleShape).background(ShortsColors.Rose),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.PushPin, "Pinned", tint = ShortsColors.Ink, modifier = Modifier.size(14.dp)) }
        }
        SiteName(site.label)
    }
}

/** A long name gets smaller letters instead of losing its last one to the next line. */
@Composable
internal fun SiteName(name: String) {
    val longest = name.split(' ').maxOf { it.length }
    Text(
        name, color = MugiModern.Text, fontSize = (if (longest <= 10) 13f else (130f / longest).coerceAtLeast(9.5f)).sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
        maxLines = if (' ' in name.trim()) 2 else 1, overflow = TextOverflow.Ellipsis,
    )
}

@Composable
internal fun SoftPill(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.heightIn(min = 46.dp).clip(CircleShape).background(ShortsColors.Rose.copy(alpha = 0.2f)).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
        Text(label, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
internal fun AddTile(label: String, onClick: () -> Unit) {
    Column(
        Modifier.width(TileWidth).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClickLabel = "Add a site", onClick = onClick).padding(top = 7.dp, bottom = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(
            Modifier.size(60.dp).drawBehind {
                val line = 1.5.dp.toPx()
                drawRoundRect(
                    ShortsColors.Rose.copy(alpha = 0.7f), Offset(line / 2, line / 2), androidx.compose.ui.geometry.Size(size.width - line, size.height - line), CornerRadius(18.dp.toPx()),
                    style = Stroke(line, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))),
                )
            },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Add, null, tint = ShortsColors.Rose, modifier = Modifier.size(26.dp)) }
        Text(label, color = ShortsColors.Rose, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** Holding a site: pin or unpin it, rename it, clear its data, or remove it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SiteSheet(site: ShortSite, onRename: () -> Unit, onClear: (() -> Unit)?, onRemove: () -> Unit, onDone: () -> Unit) {
    NuvioModalBottomSheet(onDismissRequest = onDone, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = ShortsColors.Panel, contentColor = MugiModern.Text) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 18.dp, end = 18.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                SiteBadge(site.label, site.url, 52.dp)
                Column {
                    Text(site.label, color = MugiModern.Text, fontSize = 21.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
                    Text(ShortsRules.hostOf(site.url).orEmpty(), color = Color(0xFFDDCBD5), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color(0x12FFFFFF))) {
                SheetAction(
                    Icons.Rounded.PushPin, if (site.pinned) "Unpin" else "Pin to the front",
                    if (site.pinned) "It stays in Your sites" else "It goes before your other sites",
                ) { ShortsStore.pin(site, !site.pinned); onDone() }
                SheetLine()
                SheetAction(Icons.Rounded.Edit, "Rename", "Your own name for it", onRename)
                if (onClear != null) {
                    SheetLine()
                    SheetAction(Icons.Rounded.DeleteOutline, "Clear this site's data", "Cookies, sign-in and saved pages", onClear)
                }
                SheetLine()
                SheetAction(Icons.Rounded.Close, "Remove site", "Saved dramas stay", onRemove)
            }
        }
    }
}

@Composable
internal fun SheetLine() = Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x17FFFFFF)))

@Composable
private fun SheetAction(icon: ImageVector, title: String, line: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 66.dp).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(icon, null, tint = ShortsColors.Rose, modifier = Modifier.size(24.dp))
        Column {
            Text(title, color = MugiModern.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(line, color = Color(0xFFDDCBD5), fontSize = 13.sp)
        }
    }
}

@Composable
private fun FirstSiteCard(onAdd: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(shape).background(Color(0x1FFF9DB4)).border(1.dp, MugiGlass.Edge, shape).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text("Add your first drama site", color = MugiModern.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(3.dp))
            Text("It opens right here, without the pop-ups.", color = Color(0xFFDDCBD5), fontSize = 14.sp, lineHeight = 19.sp)
        }
        RosePill("Add", null, onAdd)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddSiteSheet(onDone: () -> Unit) {
    NuvioModalBottomSheet(onDismissRequest = onDone, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = ShortsColors.Panel, contentColor = MugiModern.Text) {
        Column(Modifier.imePadding().navigationBarsPadding().padding(bottom = 20.dp)) { AddSiteForm(onDone = onDone) }
    }
}

/** The form itself, also in the + sheet while you watch. */
@Composable
internal fun AddSiteForm(onAdded: (url: String, name: String) -> Unit = { _, _ -> }, onDone: () -> Unit) {
    @Suppress("DEPRECATION") val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val blockAds = ShortsStore.state.collectAsState().value.blockAds
    var link by rememberSaveable { mutableStateOf("") }
    var checking by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var found by remember { mutableStateOf<ShortsRules.LinkCheck.Ok?>(null) }

    fun check() {
        if (checking) return
        problem = null
        when (val r = ShortsRules.checkLink(link)) {
            is ShortsRules.LinkCheck.Stop -> problem = r.reason
            is ShortsRules.LinkCheck.Ok -> {
                checking = true
                scope.launch {
                    val probe = runCatching { ShortsBridge.probe?.invoke(r.url) }.getOrNull()
                    checking = false
                    // the site may forward to its real address: that one is checked too
                    val end = probe?.let { ShortsRules.checkLink(it.url) }
                    when {
                        probe == null || !probe.opens -> problem = "${r.host} didn't open. Check the link, or try again in a moment."
                        end is ShortsRules.LinkCheck.Stop -> problem = end.reason
                        end is ShortsRules.LinkCheck.Ok -> found = ShortsRules.LinkCheck.Ok(r.url, end.host, probe.name ?: end.name)
                    }
                }
            }
        }
    }

        Column(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("Add a site", color = MugiModern.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
            OutlinedTextField(
                value = link,
                onValueChange = { link = it; found = null; problem = null },
                label = { Text("Link") },
                singleLine = true,
                isError = problem != null,
                trailingIcon = {
                    TextButton(onClick = {
                        val copied = clipboard.getText()?.text?.trim().orEmpty().take(2_000)
                        found = null
                        if (copied.isEmpty()) problem = "Nothing copied yet" else { link = copied; problem = null }
                    }) { Text("Paste", color = ShortsColors.Rose, fontWeight = FontWeight.Bold) }
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onGo = { check() }),
                shape = RoundedCornerShape(14.dp),
                colors = fieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )
            problem?.let { Text(it, color = Color(0xFFFFB4AB), fontSize = 14.sp, lineHeight = 19.sp) }
            found?.let { f ->
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color(0x14FFFFFF)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        SiteBadge(f.name, f.url)
                        Column {
                            Text(f.name, color = MugiModern.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("Opens fine", color = Color(0xFFDDCBD5), fontSize = 14.sp)
                        }
                    }
                    listOf("Secure link", "Not a look-alike name").forEach { t ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                            Icon(Icons.Rounded.Check, null, tint = Color(0xFF7BE0A8), modifier = Modifier.size(18.dp))
                            Text(t, color = MugiModern.Text, fontSize = 14.sp)
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Outlined.Shield, null, tint = ShortsColors.Rose, modifier = Modifier.size(22.dp))
                Text(if (blockAds) "Pop-ups, scams and most ads are stopped. If a video won't play, let the ads through on that site." else "Pop-ups and jumps to other apps are stopped. The site's own video ads still play.", color = Color(0xFFE8D8E1), fontSize = 14.sp, lineHeight = 20.sp)
            }
            if (checking) {
                Box(Modifier.fillMaxWidth().height(50.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = ShortsColors.Rose, modifier = Modifier.size(28.dp)) }
            } else {
                val f = found
                if (f == null) RosePill("Check the link", null, { check() }, Modifier.fillMaxWidth(), enabled = link.isNotBlank())
                else RosePill("Add ${f.name}", null, { ShortsStore.addSite(f.url, f.name); onDone(); onAdded(f.url, f.name) }, Modifier.fillMaxWidth())
            }
        }
}
