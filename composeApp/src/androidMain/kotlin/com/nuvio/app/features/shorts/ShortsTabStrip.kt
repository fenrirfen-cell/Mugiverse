package com.nuvio.app.features.shorts

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** What's open, right under the top bar (owner's mockup, Dec 23): tap one to switch, X closes it, + opens another. */
@Composable
internal fun ShortsTabStrip(data: ShortsData, front: String, onPick: (ShortTab) -> Unit, onClose: (ShortTab) -> Unit, onAdd: () -> Unit) {
    val list = rememberLazyListState()
    val at = data.tabs.indexOfFirst { it.id == front }
    LaunchedEffect(front, data.tabs.size) { if (at >= 0) list.animateScrollToItem(at) }
    Row(
        Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (data.tabs.size == 1) {
            Tab(data, data.tabs.single(), true, Modifier.weight(1f), onPick, onClose)
        } else {
            LazyRow(Modifier.weight(1f), state = list, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(data.tabs, key = { it.id }) { t -> Tab(data, t, t.id == front, Modifier.width(155.dp), onPick, onClose) }
            }
        }
        Box(
            Modifier.size(48.dp).clip(CircleShape).background(ShortsColors.Rose.copy(alpha = 0.18f))
                .clickable(role = Role.Button, onClickLabel = "Open another", onClick = onAdd).semantics { contentDescription = "Open another" },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Add, null, tint = ShortsColors.Rose, modifier = Modifier.size(26.dp)) }
    }
}

@Composable
private fun Tab(data: ShortsData, tab: ShortTab, on: Boolean, modifier: Modifier, onPick: (ShortTab) -> Unit, onClose: (ShortTab) -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    val site = data.labelOn(tab.url, tab.site)
    val name = tab.title.ifEmpty { site }
    Row(
        modifier.height(48.dp).clip(shape).background(if (on) ShortsColors.Rose.copy(alpha = 0.24f) else Color(0xFF2A1424))
            .border(1.dp, if (on) ShortsColors.Rose else Color(0x29FFFFFF), shape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).fillMaxHeight().selectable(selected = on, role = Role.Tab) { onPick(tab) }.padding(start = 5.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (tab.title.isEmpty()) SiteBadge(site, tab.url, 30.dp) else ShortsArt(tab.image, Modifier.size(30.dp, 36.dp).clip(RoundedCornerShape(9.dp)))
            Column(Modifier.weight(1f)) {
                Text(name, color = Color.White, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (tab.title.isEmpty()) "Site" else tab.episode ?: site, color = if (on) Color(0xFFFFC9D6) else Color(0xFFCDBBC6),
                    fontSize = 12.sp, lineHeight = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Box(
            Modifier.width(36.dp).fillMaxHeight().clickable(role = Role.Button, onClickLabel = "Close $name") { onClose(tab) }.semantics { contentDescription = "Close $name" },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Close, null, tint = if (on) Color(0xFFFFC9D6) else Color(0xFFCDBBC6), modifier = Modifier.size(18.dp)) }
    }
}

/** The same tabs as a list, for over a full screen video: tap one to switch, X closes it. */
@Composable
internal fun ShortsTabList(data: ShortsData, front: String, onPick: (ShortTab) -> Unit, onClose: (ShortTab) -> Unit, onAdd: () -> Unit) {
    Text("Open tabs", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp).semantics { heading() })
    Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        data.tabs.forEach { tab ->
            val on = tab.id == front
            val site = data.labelOn(tab.url, tab.site)
            val name = tab.title.ifEmpty { site }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (on) Color(0x24FFFFFF) else Color.Transparent),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    Modifier.weight(1f).selectable(selected = on, role = Role.Tab) { onPick(tab) }.padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(Modifier.width(44.dp), contentAlignment = Alignment.Center) {
                        if (tab.title.isEmpty()) SiteBadge(site, tab.url, 44.dp) else ShortsArt(tab.image, Modifier.size(44.dp, 58.dp).clip(RoundedCornerShape(10.dp)))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(name, color = Color.White, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOfNotNull("Watching now".takeIf { on }, if (tab.title.isEmpty()) "Site" else tab.episode ?: site).joinToString(" \u00b7 "),
                            color = if (on) ShortsColors.Rose else Color(0xFFDDCBD5), fontSize = 13.sp, lineHeight = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Box(
                    Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Close $name") { onClose(tab) }.semantics { contentDescription = "Close $name" },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.Close, null, tint = Color(0xFFDDCBD5), modifier = Modifier.size(20.dp)) }
            }
        }
    }
    RosePill("Open another", Icons.Rounded.Add, onAdd, Modifier.fillMaxWidth().padding(horizontal = 20.dp))
}

/** A sheet from the bottom of the Shorts screen. */
@Composable
internal fun ShortsSheet(open: Boolean, onDone: () -> Unit, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    BackHandler(enabled = open, onBack = onDone)
    AnimatedVisibility(visible = open, enter = fadeIn(), exit = fadeOut()) {
        Box(Modifier.fillMaxSize().background(Color(0xA8080206)).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClickLabel = "Close", onClick = onDone))
    }
    Box(Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(visible = open, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
            val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
            Column(
                Modifier.fillMaxWidth().heightIn(max = 620.dp).clip(shape).background(ShortsColors.Panel).border(1.dp, Color(0x66FF9DB4), shape)
                    // a tap beside the pictures isn't a tap on what's behind the sheet
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                    .verticalScroll(rememberScrollState()).navigationBarsPadding().padding(top = 20.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                content = content,
            )
        }
    }
}

/** The page's address: copy it, or go to one you paste or type. */
@Composable
internal fun ShortsAddress(now: String, onCopy: (String) -> Unit, paste: () -> String, go: (String) -> String?) {
    var text by remember { mutableStateOf(TextFieldValue(now, TextRange(0, now.length))) }
    var problem by remember { mutableStateOf<String?>(null) }
    val run = { problem = go(text.text) }
    Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Address", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
        OutlinedTextField(
            value = text, onValueChange = { text = it; problem = null }, singleLine = true, isError = problem != null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go, autoCorrectEnabled = false), keyboardActions = KeyboardActions(onGo = { run() }),
            shape = RoundedCornerShape(14.dp), colors = fieldColors(), modifier = Modifier.fillMaxWidth(),
        )
        problem?.let { Text(it, color = Color(0xFFFFB4AB), fontSize = 14.sp, lineHeight = 19.sp) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SoftPill("Copy", Modifier.weight(1f)) { onCopy(text.text) }
            SoftPill("Paste", Modifier.weight(1f)) {
                val new = paste()
                if (new.isEmpty()) problem = "Nothing copied yet" else { text = TextFieldValue(new, TextRange(new.length)); problem = null }
            }
            RosePill("Go", null, { run() }, Modifier.weight(1f), enabled = text.text.isNotBlank())
        }
    }
}

/** You held a link on the page. */
@Composable
internal fun ShortsHeld(url: String, onOpen: (() -> Unit)?, onCopy: () -> Unit) {
    Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(url.substringAfter("://"), color = Color(0xFFDDCBD5), fontSize = 14.sp, lineHeight = 19.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (onOpen != null) RosePill("Open in new tab", null, onOpen, Modifier.fillMaxWidth())
        SoftPill("Copy address", Modifier.fillMaxWidth(), onCopy)
    }
}

/** The + sheet: what you watched lately and saved, and your sites. */
@Composable
internal fun ShortsOpenAnother(data: ShortsData, open: Boolean, onOpen: (url: String, site: String) -> Unit, onAdd: () -> Unit, onDone: () -> Unit) {
    // not the ones that are open already
    val dramas = (listOfNotNull(data.last) + data.recent + data.saved).distinctBy { it.site.lowercase() + "|" + it.title.lowercase() }.filter { d -> data.tabs.none { it.isOn(d) } }.take(20)
    ShortsSheet(open, onDone) {
        Text("Open another", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp).semantics { heading() })
        if (data.tabs.size >= ShortsData.TABS) Text(
            "${ShortsData.TABS} are open. The one you haven't watched for the longest time will close.",
            color = Color(0xFFE9DCE6), fontSize = 14.sp, lineHeight = 19.sp, modifier = Modifier.padding(horizontal = 20.dp),
        )
        if (dramas.isNotEmpty()) {
            Label("Recently watched and saved")
            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(dramas, key = { it.site + "|" + it.title }) { d ->
                    Column(Modifier.width(110.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClickLabel = "Open ${d.title}") { onOpen(d.url, d.site) }.padding(bottom = 9.dp)) {
                        ShortsArt(d.image, Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(12.dp)))
                        Spacer(Modifier.height(6.dp))
                        Text(d.title, color = Color.White, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(d.episode ?: data.labelOn(d.url, d.site), color = Color(0xFFDDCBD5), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        Label("Your sites")
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp)) {
            items(data.shelf(), key = { it.url }) { s ->
                Column(
                    Modifier.width(92.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClickLabel = "Open ${s.label}") { onOpen(s.url, s.name) }.padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    SiteBadge(s.label, s.url, 60.dp)
                    SiteName(s.label)
                }
            }
            item(key = "add-a-site") { AddTile("Add a site", onAdd) }
        }
    }
}

@Composable
private fun Label(text: String) = Text(text, color = Color(0xFFE9DCE6), fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp).semantics { heading() })
