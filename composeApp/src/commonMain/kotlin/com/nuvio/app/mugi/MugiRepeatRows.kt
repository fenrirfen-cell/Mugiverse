package com.nuvio.app.mugi

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import com.nuvio.app.core.ui.NuvioToastController
import com.nuvio.app.core.ui.ScreenActivityEffect
import com.nuvio.app.features.home.RepeatRows
import kotlinx.coroutines.delay

/**
 * "2 repeat rows hidden · Undo" above the bottom bar, once ever (owner's OK on the look, Dec 27). It waits until the page
 * has loaded, and stays longer for people whose phone is set to need more time. A tap on it opens the list.
 * [onOpen] is null on pages without the Catalogs menu: the list then opens by itself.
 */
@Composable
fun RepeatRowsHost(count: Int, loading: Boolean, page: String? = null, onOpen: (() -> Unit)? = null) {
    val told by RepeatRows.told.collectAsState()
    var visible by remember { mutableStateOf(false) }
    var last by remember { mutableStateOf(0) }
    var list by remember { mutableStateOf(false) }
    val access = LocalAccessibilityManager.current
    ScreenActivityEffect(count, loading, told) { active ->
        visible = false
        if (!active || loading || told || count == 0) return@ScreenActivityEffect
        delay(1_200)
        last = count
        visible = true
        delay(access?.calculateRecommendedTimeoutMillis(8_000, containsIcons = true, containsText = true, containsControls = true) ?: 8_000)
        RepeatRows.setTold()
    }
    val dock = MugiBarSpace.height.value.takeIf { it > 0.dp } ?: 100.dp
    // above the 40 dp where the page fades out behind the bar: inside it the message came out dim
    Box(Modifier.fillMaxSize().padding(bottom = dock + 44.dp), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(visible, enter = fadeIn() + slideInVertically { it / 2 }, exit = fadeOut() + slideOutVertically { it / 2 }) {
            Row(
                Modifier.padding(horizontal = 16.dp).shadow(14.dp, CircleShape).clip(CircleShape).background(MugiModern.SurfaceHigh).border(1.dp, MugiGlass.Edge, CircleShape)
                    .clickable(role = Role.Button, onClickLabel = "See which rows") { RepeatRows.setTold(); if (onOpen != null) onOpen() else list = true }
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .padding(start = 16.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.ContentCopy, null, tint = MugiAether.Accent, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(10.dp))
                Text(if (last == 1) "1 repeat row hidden" else "$last repeat rows hidden", color = MugiModern.Text, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                TextAction("Undo") { RepeatRows.setOn(false); NuvioToastController.show("All rows are back") }
            }
        }
    }
    if (list) RepeatRowsSheet(page) { list = false }
}

@Composable
private fun TextAction(label: String, onClick: () -> Unit) {
    Box(Modifier.heightIn(min = 48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
        Text(label, color = MugiAether.Accent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RepeatRowsSheet(page: String? = null, onDone: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDone, containerColor = MugiGlass.Panel, contentColor = MugiModern.Text) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Text("Repeat rows", fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = MugiModern.Text)
            RepeatsList(page)
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** The switch, what's hidden and why, and rows brought back. Used in Catalogs and in [RepeatRowsSheet]; [page] shows one page's only. */
@Composable
internal fun RepeatsList(page: String? = null) {
    val on by RepeatRows.on.collectAsState()
    val byPage by RepeatRows.hidden.collectAsState()
    val back by RepeatRows.shownAnyway.collectAsState()
    val hidden = remember(byPage, page) { if (page != null) byPage[page].orEmpty() else RepeatRows.all(byPage) }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).toggleable(on, role = Role.Switch) { RepeatRows.setOn(it) }.padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text("Hide repeat rows", color = MugiModern.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text("Hides copies, and each row starts with something new", color = MugiModern.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 3.dp))
        }
        Switch(on, onCheckedChange = null, colors = SwitchDefaults.colors(checkedTrackColor = MugiAether.Accent, checkedThumbColor = MugiModern.SurfaceHigh))
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(MugiModern.Border.copy(alpha = 0.5f)))
    if (!on || (hidden.isEmpty() && back.isEmpty())) {
        Text(if (on) "No repeats right now." else "Every row is showing.", color = MugiModern.Muted, fontSize = 14.sp, modifier = Modifier.padding(vertical = 24.dp))
        return
    }
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp).padding(top = 6.dp)) {
        items(hidden, key = { "h" + it.key }) { row ->
            Line(row.title, "Same as ${row.sameAs}", "Show", row.posters) { RepeatRows.show(row) }
        }
        items(back.toList(), key = { "b" + it.first }) { (key, title) ->
            Line(title, "Always shown", "Hide", emptyList()) { RepeatRows.hideAgain(key) }
        }
    }
}

@Composable
private fun Line(title: String, note: String, action: String, posters: List<String>, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (posters.isNotEmpty()) {
            Box(Modifier.padding(end = 14.dp).size(84.dp, 62.dp)) {
                posters.forEachIndexed { i, url ->
                    AsyncImage(
                        model = url, contentDescription = null, contentScale = ContentScale.Crop,
                        modifier = Modifier.zIndex(-i.toFloat()).offset(x = (21 * i).dp).size(42.dp, 62.dp).border(1.5.dp, MugiModern.SurfaceHigh, RoundedCornerShape(9.dp)).clip(RoundedCornerShape(9.dp)).background(MugiModern.SurfaceHigh),
                    )
                }
            }
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = MugiModern.Text, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(note, color = MugiModern.Muted, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
        }
        TextAction(action, onAction)
    }
}
