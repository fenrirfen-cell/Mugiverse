package com.nuvio.app.features.shorts

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.semantics.Role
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
import com.nuvio.app.mugi.MugiBarSpace
import com.nuvio.app.mugi.MugiGlass
import com.nuvio.app.mugi.MugiModern
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

internal object ShortsColors {
    val Rose = Color(0xFFFF9DB4)
    val Ink = Color(0xFF3A0A1C)
    val Page = Color(0xFF1A0612)
    val Panel = Color(0xFF3A1628)
}

/** The bottom bar's Home button, while you're in Shorts: back to the top of the page. */
object ShortsHome {
    val toTop = MutableStateFlow(0)
}

/** Shorts (owner-approved mockup, Dec 22): carry on, saved dramas and your own drama sites. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ShortsScreen(modifier: Modifier = Modifier) {
    LaunchedEffect(Unit) { ShortsStore.ensureLoaded(); ShortsBridge.prepare?.invoke() }
    val data by ShortsStore.state.collectAsState()
    val list = rememberLazyListState()
    var adding by rememberSaveable { mutableStateOf(false) }
    var pinNew by rememberSaveable { mutableStateOf(false) } // the site being added goes straight to Pinned
    var choosing by rememberSaveable { mutableStateOf(false) }
    var held by remember { mutableStateOf<ShortSite?>(null) }
    var clearing by remember { mutableStateOf(false) }
    val add = { pin: Boolean -> pinNew = pin; adding = true }
    var removing by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    val open: (ShortDrama) -> Unit = { ShortsBridge.open?.invoke(it.url, it.site) }

    LaunchedEffect(Unit) {
        val seen = ShortsHome.toTop.value
        ShortsHome.toTop.collect { if (it != seen) list.animateScrollToItem(0) }
    }

    Box(
        modifier.fillMaxSize().drawBehind {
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
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 14.dp,
                bottom = MugiBarSpace.height.value + 20.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "title") {
                Row(Modifier.fillMaxWidth().padding(end = 12.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { Heading("Shorts", 26) }
                    ShortsUpdateButton()
                }
            }
            if (data.sites.isNotEmpty()) {
                item(key = "pinned-title") { Heading("Pinned", 20) }
                item(key = "pinned") {
                    val pins = data.pins()
                    LazyRow(contentPadding = PaddingValues(horizontal = 9.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(pins, key = { it.url }) { s -> PinTile(s, { ShortsBridge.open?.invoke(s.url, s.name) }) { held = s } }
                        // every site pinned already: straight to adding a new one
                        item(key = "pin-a-site") { PinAddTile { if (data.sites.all { it.pinned }) add(true) else choosing = true } }
                    }
                }
            }
            data.last?.let { d -> item(key = "last") { CarryOnCard(d, { open(d) }) { removing = "Take ${d.title} off Carry on?" to { ShortsStore.forgetLast() } } } }
            val recent = data.recentRow()
            if (recent.isNotEmpty()) {
                item(key = "recent-title") {
                    Row(Modifier.fillMaxWidth().padding(end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { Heading("Recently watched", 20) }
                        TextButton(onClick = { removing = "Clear Recently watched? Saved dramas stay." to { ShortsStore.clearRecent() } }) {
                            Text("Clear", color = ShortsColors.Rose, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                item(key = "recent") {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(recent, key = { it.site + "|" + it.title }) { d ->
                            DramaPoster(d, { open(d) }, "Remove from Recently watched") { removing = "Remove ${d.title} from Recently watched?" to { ShortsStore.forgetRecent(d) } }
                        }
                    }
                }
            }
            if (data.saved.isNotEmpty()) {
                item(key = "saved-title") { Heading("Saved", 20) }
                item(key = "saved") {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(data.saved, key = { it.site + "|" + it.title }) { d ->
                            DramaPoster(d, { open(d) }) { removing = "Remove ${d.title} from Saved?" to { ShortsStore.toggleSaved(d) } }
                        }
                    }
                }
            }
            if (data.sites.isEmpty()) {
                item(key = "first") { FirstSiteCard { add(false) } }
            } else {
                item(key = "sites-title") { Heading("Your sites", 20) }
                item(key = "sites") {
                    val shape = RoundedCornerShape(18.dp)
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(shape).background(Color(0x1AFF9DB4)).border(1.dp, MugiGlass.Edge, shape)) {
                        data.sites.forEach { s ->
                            SiteRow(s, { ShortsBridge.open?.invoke(s.url, s.name) }) { held = s }
                            Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x17FFFFFF)))
                        }
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 58.dp).clickable(role = Role.Button, onClickLabel = "Add a site") { add(false) }.padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.width(40.dp), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Add, null, tint = ShortsColors.Rose, modifier = Modifier.size(24.dp)) }
                            Spacer(Modifier.width(12.dp))
                            Text("Add a site", color = ShortsColors.Rose, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            item(key = "block-ads") { BlockAdsRow(data.blockAds) { ShortsStore.blockAds(it); ShortsBridge.prepare?.invoke() } }
            item(key = "listen-away") { ListenAwayRow(data.listenAway) { ShortsStore.listenAway(it) } }
            if (ShortsBridge.clearBrowsing != null) item(key = "clear") { ClearBrowsingRow { clearing = true } }
        }
    }

    if (adding) AddSiteSheet(pinNew) { adding = false }
    if (choosing) PinChooserSheet(data.sites.filterNot { it.pinned }, onNew = { choosing = false; add(true) }) { choosing = false }
    held?.let { s ->
        SiteSheet(s, onRemove = { held = null; removing = "Remove ${s.name}? Saved dramas stay." to { ShortsStore.removeSite(s) } }) { held = null }
    }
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
                        com.nuvio.app.core.ui.NuvioToastController.show(if (ok) "Browsing data cleared" else "That didn't work. Close the app, open it and try again.")
                    }
                }) { Text("Clear", color = ShortsColors.Rose, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { clearing = false }) { Text("Cancel", color = MugiModern.Text) } },
        )
    }
    removing?.let { (question, action) ->
        AlertDialog(
            onDismissRequest = { removing = null },
            containerColor = ShortsColors.Panel,
            text = { Text(question, color = MugiModern.Text, fontSize = 16.sp) },
            confirmButton = { TextButton(onClick = { action(); removing = null }) { Text("Remove", color = ShortsColors.Rose, fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Keep", color = MugiModern.Text) } },
        )
    }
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
private fun CarryOnCard(d: ShortDrama, onOpen: () -> Unit, onHold: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 220.dp).clip(shape).background(Color(0xFF1A0713)).border(1.dp, Color(0x33FFFFFF), shape)
            .combinedClickable(onClickLabel = "Carry on with ${d.title}", onLongClickLabel = "Remove", onLongClick = onHold, onClick = onOpen),
    ) {
        Box(Modifier.matchParentSize(), contentAlignment = Alignment.CenterEnd) { ShortsArt(d.image, Modifier.fillMaxHeight().fillMaxWidth(0.7f)) }
        Box(Modifier.matchParentSize().background(Brush.horizontalGradient(0.3f to Color(0xFF1A0713), 0.7f to Color(0x801A0713), 1f to Color(0x331A0713))))
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth(0.72f).padding(18.dp)) {
            Text(d.title, color = Color(0xFFFFF6EC), fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 27.sp, lineHeight = 31.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            Text(if (d.episode != null) "${d.episode} on ${d.site}" else d.site, color = Color(0xFFE9DCE6), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(14.dp))
            RosePill("Carry on", Icons.Rounded.PlayArrow, onOpen)
        }
    }
}

@Composable
internal fun RosePill(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector?, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Row(
        modifier.heightIn(min = 46.dp).clip(CircleShape).background(ShortsColors.Rose.copy(alpha = if (enabled) 1f else 0.4f))
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = label, onClick = onClick).padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) { Icon(icon, null, tint = ShortsColors.Ink, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(6.dp)) }
        Text(label, color = ShortsColors.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DramaPoster(d: ShortDrama, onOpen: () -> Unit, holdLabel: String = "Remove from Saved", onHold: () -> Unit) {
    Column(Modifier.width(112.dp)) {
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
        Text(d.episode ?: d.site, color = MugiModern.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SiteBadge(name: String, url: String, size: Dp = 40.dp) {
    val icons = remember(url) { ShortsRules.iconsOf(url) }
    var at by remember(url) { mutableIntStateOf(0) }
    var shown by remember(url) { mutableStateOf(false) }
    val color = BadgeColors[(ShortsRules.hostOf(url) ?: name).sumOf { it.code } % BadgeColors.size]
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.3f)).background(color), contentAlignment = Alignment.Center) {
        // the letter stays until the site's own icon is there (some sites have none)
        if (!shown) Text(name.take(1).uppercase(), color = Color.White, fontSize = (size.value * 0.44f).sp, fontWeight = FontWeight.Bold)
        icons.getOrNull(at)?.let { icon ->
            AsyncImage(
                model = icon, contentDescription = null, contentScale = if (at == 0) ContentScale.Crop else ContentScale.Fit,
                onSuccess = { shown = true }, onError = { shown = false; at++ },
                // the big icon fills the badge; the small one would only get blurry
                modifier = if (at == 0) Modifier.fillMaxSize() else Modifier.size(size * 0.5f),
            )
        }
    }
}

private val BadgeColors = listOf(Color(0xFFC23D63), Color(0xFF7A4FD0), Color(0xFF1F7F8C), Color(0xFFB0562A), Color(0xFF3F63C4))

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PinTile(site: ShortSite, onOpen: () -> Unit, onHold: () -> Unit) {
    Column(
        Modifier.width(78.dp).clip(RoundedCornerShape(20.dp))
            .combinedClickable(role = Role.Button, onClickLabel = "Open ${site.name}", onLongClickLabel = "Unpin or remove", onLongClick = onHold, onClick = onOpen)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        SiteBadge(site.name, site.url, 64.dp)
        Text(site.name, color = MugiModern.Text, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun PinAddTile(onClick: () -> Unit) {
    Column(
        Modifier.width(78.dp).clip(RoundedCornerShape(20.dp)).clickable(role = Role.Button, onClickLabel = "Pin a site", onClick = onClick).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(
            Modifier.size(64.dp).drawBehind {
                val line = 1.5.dp.toPx()
                drawRoundRect(
                    ShortsColors.Rose.copy(alpha = 0.7f), Offset(line / 2, line / 2), androidx.compose.ui.geometry.Size(size.width - line, size.height - line), CornerRadius(19.dp.toPx()),
                    style = Stroke(line, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))),
                )
            },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Add, null, tint = ShortsColors.Rose, modifier = Modifier.size(26.dp)) }
        Text("Pin a site", color = ShortsColors.Rose, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** Holding a site: pin or unpin it, or remove it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SiteSheet(site: ShortSite, onRemove: () -> Unit, onDone: () -> Unit) {
    NuvioModalBottomSheet(onDismissRequest = onDone, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = ShortsColors.Panel, contentColor = MugiModern.Text) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 18.dp, end = 18.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                SiteBadge(site.name, site.url, 52.dp)
                Column {
                    Text(site.name, color = MugiModern.Text, fontSize = 21.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
                    Text(ShortsRules.hostOf(site.url).orEmpty(), color = Color(0xFFDDCBD5), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color(0x12FFFFFF))) {
                SheetAction(
                    Icons.Rounded.PushPin, if (site.pinned) "Unpin" else "Pin to the top",
                    if (site.pinned) "It stays in Your sites" else "It gets its own button in Pinned",
                ) { ShortsStore.pin(site, !site.pinned); onDone() }
                Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x17FFFFFF)))
                SheetAction(Icons.Rounded.DeleteOutline, "Remove site", "Saved dramas stay", onRemove)
            }
        }
    }
}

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

/** "Pin a site": one of yours, or a new one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PinChooserSheet(sites: List<ShortSite>, onNew: () -> Unit, onDone: () -> Unit) {
    NuvioModalBottomSheet(onDismissRequest = onDone, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = ShortsColors.Panel, contentColor = MugiModern.Text) {
        LazyColumn(Modifier.fillMaxWidth().navigationBarsPadding(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 20.dp)) {
            item { Text("Pin a site", color = MugiModern.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 10.dp).semantics { heading() }) }
            items(sites, key = { it.url }) { s ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClickLabel = "Pin ${s.name}") { ShortsStore.pin(s, true); onDone() }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SiteBadge(s.name, s.url)
                    Text(s.name, color = MugiModern.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Icon(Icons.Rounded.PushPin, null, tint = ShortsColors.Rose, modifier = Modifier.size(22.dp))
                }
            }
            item {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 58.dp).clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClick = onNew),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(Modifier.width(40.dp), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Add, null, tint = ShortsColors.Rose, modifier = Modifier.size(24.dp)) }
                    Text("A new site", color = ShortsColors.Rose, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SiteRow(site: ShortSite, onOpen: () -> Unit, onHold: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp)
            .combinedClickable(role = Role.Button, onClickLabel = "Open ${site.name}", onLongClickLabel = "Pin or remove ${site.name}", onLongClick = onHold, onClick = onOpen)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SiteBadge(site.name, site.url)
        Column(Modifier.weight(1f)) {
            Text(site.name, color = MugiModern.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(ShortsRules.hostOf(site.url).orEmpty(), color = MugiModern.Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (site.pinned) Icon(Icons.Rounded.PushPin, "Pinned", tint = ShortsColors.Rose, modifier = Modifier.size(20.dp))
        else Icon(Icons.Rounded.ChevronRight, null, tint = MugiModern.Muted, modifier = Modifier.size(22.dp))
    }
}

/** Block all ads, or go back to stopping only pop-ups and scams. */
@Composable
private fun BlockAdsRow(on: Boolean, onChange: (Boolean) -> Unit) = SwitchRow(
    Icons.Outlined.Shield, "Block all ads",
    if (on) "Banners and most video ads too. If a video won't play, turn this off." else "Off: only pop-ups, scams and fake alerts are stopped.",
    on, onChange,
)

@Composable
private fun ListenAwayRow(on: Boolean, onChange: (Boolean) -> Unit) = SwitchRow(
    Icons.Rounded.Headphones, "Background listening",
    if (on) "The sound goes on when you leave the app or turn the screen off." else "Off: a drama pauses when you leave the app.",
    on, onChange,
)

@Composable
private fun SwitchRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, text: String, on: Boolean, onChange: (Boolean) -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 6.dp).clip(shape).background(Color(0x1AFF9DB4)).border(1.dp, MugiGlass.Edge, shape)
            .toggleable(value = on, role = Role.Switch, onValueChange = onChange).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, null, tint = ShortsColors.Rose, modifier = Modifier.size(24.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = MugiModern.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(
                text,
                color = Color(0xFFDDCBD5), fontSize = 13.sp, lineHeight = 18.sp,
            )
        }
        Switch(
            checked = on, onCheckedChange = null,
            colors = SwitchDefaults.colors(checkedThumbColor = ShortsColors.Ink, checkedTrackColor = ShortsColors.Rose, uncheckedThumbColor = MugiModern.Muted, uncheckedTrackColor = Color(0x33FFFFFF), uncheckedBorderColor = Color(0x55FFFFFF)),
        )
    }
}

@Composable
private fun ClearBrowsingRow(onClear: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(shape).background(Color(0x1AFF9DB4)).border(1.dp, MugiGlass.Edge, shape)
            .clickable(role = Role.Button, onClickLabel = "Clear browsing data", onClick = onClear).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(Icons.Rounded.DeleteOutline, null, tint = ShortsColors.Rose, modifier = Modifier.size(24.dp))
        Column(Modifier.weight(1f)) {
            Text("Clear browsing data", color = MugiModern.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text("Cookies, sign-ins and saved pages from your Shorts sites.", color = Color(0xFFDDCBD5), fontSize = 13.sp, lineHeight = 18.sp)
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
private fun AddSiteSheet(pin: Boolean, onDone: () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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

    NuvioModalBottomSheet(onDismissRequest = onDone, sheetState = sheet, containerColor = ShortsColors.Panel, contentColor = MugiModern.Text) {
        Column(
            Modifier.fillMaxWidth().imePadding().navigationBarsPadding().padding(start = 18.dp, end = 18.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(if (pin) "Add and pin a site" else "Add a site", color = MugiModern.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
            OutlinedTextField(
                value = link,
                onValueChange = { link = it; found = null; problem = null },
                label = { Text("Link") },
                singleLine = true,
                isError = problem != null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onGo = { check() }),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ShortsColors.Rose, focusedLabelColor = ShortsColors.Rose, cursorColor = ShortsColors.Rose,
                    unfocusedBorderColor = Color(0x66FFFFFF), unfocusedLabelColor = MugiModern.Muted,
                    focusedTextColor = MugiModern.Text, unfocusedTextColor = MugiModern.Text, errorTextColor = MugiModern.Text,
                ),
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
                else RosePill("Add ${f.name}", null, { ShortsStore.addSite(f.url, f.name, pin); onDone() }, Modifier.fillMaxWidth())
            }
        }
    }
}
