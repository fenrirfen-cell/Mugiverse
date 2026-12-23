package com.nuvio.app.features.shorts

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.app.mugi.MugiBarSpace
import com.nuvio.app.mugi.MugiModern
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

private val Fill = Color(0x1FFF9DB4)
private val Soft = Color(0xFFDDCBD5)
private val Round = 18.dp

/** Shorts settings (owner-approved mockup, Dec 23): Playback, Your sites (drag to reorder), Privacy. */
@Composable
internal fun ShortsSettings(data: ShortsData, onBack: () -> Unit, onAdd: () -> Unit, onSite: (ShortSite) -> Unit, onClear: (() -> Unit)?) {
    val haptic = LocalHapticFeedback.current
    val list = rememberLazyListState()
    val shelf = data.shelf()
    // the order while your finger is down; it's kept once you let go
    var order by remember(shelf) { mutableStateOf(shelf) }
    fun moved(from: Int, to: Int): Boolean {
        // a pinned site stays among the pinned ones, the others behind them
        if (from !in order.indices || to !in order.indices || order[from].pinned != order[to].pinned) return false
        order = order.toMutableList().apply { add(to, removeAt(from)) }
        return true
    }
    val drag = rememberReorderableLazyListState(lazyListState = list) { from, to ->
        if (moved(order.indexOfFirst { it.url == from.key }, order.indexOfFirst { it.url == to.key })) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    LazyColumn(
        state = list,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 14.dp,
            bottom = MugiBarSpace.height.value + 20.dp,
        ),
    ) {
        item(key = "settings-title") {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Back to Shorts", onClick = onBack).semantics { contentDescription = "Back" },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, tint = MugiModern.Text, modifier = Modifier.size(24.dp)) }
                Text(
                    "Shorts settings", color = MugiModern.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 2.dp).semantics { heading() },
                )
            }
        }

        item(key = "playback-label") { Label("Playback") }
        item(key = "playback") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(Round)).background(Fill)) {
                SwitchRow(
                    Icons.Rounded.Headphones, "Background listening",
                    if (data.listenAway) "The sound goes on when you leave the app or turn the screen off." else "Off: a drama pauses when you leave the app.",
                    data.listenAway, ShortsStore::listenAway,
                )
                SheetLine()
                SwitchRow(
                    Icons.Outlined.Shield, "Block all ads",
                    if (data.blockAds) "Banners and most video ads too. If a video won't play, turn this off." else "Off: only pop-ups, scams and fake alerts are stopped.",
                    data.blockAds,
                ) { ShortsStore.blockAds(it); ShortsBridge.prepare?.invoke() }
            }
        }

        item(key = "sites-label") { Label("Your sites") }
        itemsIndexed(order, key = { _, s -> s.url }) { i, s ->
            ReorderableItem(drag, key = s.url) { dragging ->
                val shape = when {
                    dragging -> RoundedCornerShape(Round)
                    i == 0 -> RoundedCornerShape(topStart = Round, topEnd = Round)
                    else -> RoundedCornerShape(0.dp)
                }
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(shape).background(if (dragging) Color(0xFF5A2A40) else Fill)) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 58.dp).clickable(role = Role.Button, onClickLabel = "More for ${s.label}") { onSite(s) }.padding(start = 16.dp, end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SiteBadge(s.label, s.url, 36.dp)
                        Text(s.label, color = MugiModern.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        if (s.pinned) Text("Pinned", color = Soft, fontSize = 13.sp)
                        Box(
                            Modifier.size(48.dp)
                                .draggableHandle(
                                    onDragStarted = { haptic.performHapticFeedback(HapticFeedbackType.LongPress) },
                                    onDragStopped = { ShortsStore.order(order.map { it.url }) },
                                )
                                .semantics {
                                    contentDescription = "Move ${s.label}"
                                    fun step(label: String, by: Int) = CustomAccessibilityAction(label) {
                                        val at = order.indexOfFirst { it.url == s.url }
                                        moved(at, at + by).also { if (it) ShortsStore.order(order.map { o -> o.url }) }
                                    }
                                    customActions = listOf(step("Move up", -1), step("Move down", 1))
                                },
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Rounded.DragHandle, null, tint = Soft, modifier = Modifier.size(24.dp)) }
                    }
                    if (!dragging) SheetLine()
                }
            }
        }
        item(key = "add-site") {
            val shape = if (order.isEmpty()) RoundedCornerShape(Round) else RoundedCornerShape(bottomStart = Round, bottomEnd = Round)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(shape).background(Fill).heightIn(min = 58.dp)
                    .clickable(role = Role.Button, onClickLabel = "Add a site", onClick = onAdd).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.width(36.dp), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Add, null, tint = ShortsColors.Rose, modifier = Modifier.size(24.dp)) }
                Spacer(Modifier.width(12.dp))
                Text("Add a site", color = ShortsColors.Rose, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        if (onClear != null) {
            item(key = "privacy-label") { Label("Privacy") }
            item(key = "privacy") {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(Round)).background(Fill)
                        .clickable(role = Role.Button, onClickLabel = "Clear browsing data", onClick = onClear).padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Icon(Icons.Rounded.DeleteOutline, null, tint = ShortsColors.Rose, modifier = Modifier.size(24.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Clear browsing data", color = MugiModern.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text("Cookies, sign-ins and saved pages from your Shorts sites.", color = Soft, fontSize = 13.sp, lineHeight = 18.sp)
                    }
                    Icon(Icons.Rounded.ChevronRight, null, tint = Soft, modifier = Modifier.size(22.dp))
                }
            }
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(
        text, color = ShortsColors.Rose, fontSize = 14.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 8.dp).semantics { heading() },
    )
}

@Composable
private fun SwitchRow(icon: ImageVector, title: String, text: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(value = on, role = Role.Switch, onValueChange = onChange).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, null, tint = ShortsColors.Rose, modifier = Modifier.size(24.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = MugiModern.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(text, color = Soft, fontSize = 13.sp, lineHeight = 18.sp)
        }
        Switch(
            checked = on, onCheckedChange = null,
            colors = SwitchDefaults.colors(checkedThumbColor = ShortsColors.Ink, checkedTrackColor = ShortsColors.Rose, uncheckedThumbColor = MugiModern.Muted, uncheckedTrackColor = Color(0x33FFFFFF), uncheckedBorderColor = Color(0x55FFFFFF)),
        )
    }
}
