package com.nuvio.app.mugi

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.readmode.FenrirPluginUpdates
import com.nuvio.app.readmode.FenrirPlugins
import com.nuvio.app.readmode.FenrirSourceHome

/**
 * Behind the MugiVerse icon (owner, Jan 2): small, since the pills under the tabs hold the sources now. Where a tab's
 * lists come from, Trackers, Assistant, Update and Change this page.
 */
@Composable
fun MugiLogoMenu(onDismiss: () -> Unit) {
    val category by MugiBrowseFrom.category.collectAsStateWithLifecycle()
    val source by FenrirSourceHome.selected.collectAsStateWithLifecycle()
    val hosts = remember { FenrirPlugins.all }
    val updates = hosts.map { it.state.collectAsStateWithLifecycle().value }.sumOf { s -> s.installed.count { it.hasUpdate && !it.needsTrust } }
    val running = FenrirPluginUpdates.progress.collectAsStateWithLifecycle().value?.running == true
    // the rows of Movies and TV Shows can be moved and hidden
    val canChange = MugiWatch.selectorShown.value && source == null && (category == MugiAether.Category.MOVIES || category == MugiAether.Category.TV)
    val show = remember { Animatable(if (MugiMotion.reduceMotion()) 1f else 0f) }
    LaunchedEffect(Unit) { show.animateTo(1f, tween(220)) }
    Popup(alignment = Alignment.TopStart, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        Box(
            Modifier.fillMaxSize().background(Color(0xFF0C0716).copy(alpha = 0.55f * show.value))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClickLabel = "Close", onClick = onDismiss),
        ) {
            val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
            Column(
                Modifier.align(Alignment.BottomCenter).widthIn(max = 560.dp).fillMaxWidth()
                    .graphicsLayer { translationY = (1f - show.value) * size.height }
                    .clip(shape).background(Brush.verticalGradient(listOf(Color(0xFF4A3766), Color(0xFF281B3E)))).border(1.dp, MugiGlassCards.edge, shape)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                    .padding(start = 16.dp, end = 16.dp, top = 9.dp, bottom = 14.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()),
            ) {
                Box(Modifier.align(Alignment.CenterHorizontally).size(width = 38.dp, height = 4.dp).clip(CircleShape).background(Color(0x66FFFFFF)))
                Text("Lists for ${category.label} come from", color = MugiModern.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 12.dp, bottom = 9.dp, start = 2.dp))
                val active = MugiBrowseFrom.active(category)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MugiBrowseFrom.providersFor(category).forEach { p ->
                        val on = p == active
                        Box(
                            Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(22.dp)).background(if (on) Color(0x52FFFFFF) else Color(0x1AFFFFFF))
                                .border(1.dp, if (on) Color(0x8CFFFFFF) else Color(0x33FFFFFF), RoundedCornerShape(22.dp))
                                .semantics(mergeDescendants = true) { contentDescription = p.label + if (on) ", in use" else if (p.available) "" else ", coming soon" },
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(p.label, color = Color.White.copy(alpha = if (p.available) 1f else 0.7f), fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (!p.available) Text("Soon", color = Color(0xFFD3CCDF), fontSize = 11.sp, lineHeight = 13.sp, maxLines = 1)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x33FFFFFF)))
                Row(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                    val n = MugiTrackersRow.connectedCount()
                    Entry(Icons.Rounded.Link, "Trackers", if (n > 0) "$n on" else null) { onDismiss(); MugiTrackersRow.open() }
                    if (com.nuvio.app.readmode.ReadModeBridge.isAvailable) Entry(MugiAether.AssistantIcon, "Assistant", null) { onDismiss(); com.nuvio.app.assistant.AssistantController.show() }
                    Entry(Icons.Rounded.Download, if (running) "Updating" else if (updates > 0) "Update $updates" else "Up to date", null, on = updates > 0 && !running) { FenrirPluginUpdates.updateEverything() }
                    if (canChange) Entry(Icons.Rounded.SwapVert, "Edit page", null) { onDismiss(); MugiCatalogs.sheetOpen.value = true }
                }
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Entry(icon: ImageVector, name: String, note: String?, on: Boolean = true, onClick: () -> Unit) {
    Column(
        Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable(enabled = on, role = Role.Button, onClickLabel = name, onClick = onClick).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(Color(0x26FFFFFF)), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = Color.White.copy(alpha = if (on) 1f else 0.6f), modifier = Modifier.size(22.dp))
        }
        Text(name, color = MugiModern.Text, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 5.dp))
        Text(note ?: " ", color = Color(0xFFD3CCDF), fontSize = 12.sp, lineHeight = 15.sp, maxLines = 1)
    }
}
