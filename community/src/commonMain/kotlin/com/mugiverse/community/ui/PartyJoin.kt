package com.mugiverse.community.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** One of your own sources, when nothing matched the host's video well enough to start by itself. */
class PartyJoinSource(val name: String, val detail: String, val onPick: () -> Unit)

sealed interface PartyJoinStep {
    /** [progress] 0..1 of your sources answered. */
    data class Finding(val found: Int, val progress: Float) : PartyJoinStep
    data class Found(val facts: List<String>, val positionMs: Long?) : PartyJoinStep
    class Choice(val mine: String, val theirs: String, val sharper: Boolean, val sameCopy: Boolean, val onStart: (same: Boolean) -> Unit) : PartyJoinStep
    class NoMatch(val sources: List<PartyJoinSource>) : PartyJoinStep
}

/** Joining a party that's playing: your phone picks your own best source by itself (owner-approved mockup, Dec 22). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PartyJoinScreen(
    host: String,
    hostAvatar: String?,
    title: String,
    season: Int?,
    episode: Int?,
    step: PartyJoinStep,
    artwork: @Composable (Modifier) -> Unit,
    onClose: () -> Unit,
    onPickMyself: () -> Unit,
) {
    Box(Modifier.fillMaxSize().background(Color(0xFF050B18))) {
        artwork(Modifier.fillMaxWidth().fillMaxHeight(0.56f))
        Box(Modifier.fillMaxWidth().fillMaxHeight(0.565f).background(Brush.verticalGradient(0f to Color(0x33050B18), 0.4f to Color(0x22050B18), 1f to Color(0xFF050B18))))
        Column(
            Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.systemBars).widthIn(max = 560.dp).fillMaxWidth()
                .verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 72.dp, bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    hostAvatar?.let { FriendAvatar(it, active = false, size = 30.dp, dimmed = false) }
                    Text("Joining $host", color = Color(0xFFCFE3F7), fontSize = 14.sp)
                }
                Text(title, color = CommunityGlass.Text, fontSize = 32.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (season != null && episode != null) Text("Season $season, episode $episode", color = FriendsLook.Muted, fontSize = 15.sp)
            }
            when (step) {
                is PartyJoinStep.Finding -> Column(Modifier.fillMaxWidth().heroCard().padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Finding your best source", color = CommunityGlass.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text("Looking for one that matches $host's video, from your own sources", color = FriendsLook.Muted, fontSize = 14.sp, lineHeight = 20.sp)
                    }
                    Box(Modifier.fillMaxWidth().height(5.dp).clip(CommunityGlass.Pill).background(Color(0x1FFFFFFF))) {
                        Box(Modifier.fillMaxWidth(step.progress.coerceIn(0.06f, 1f)).fillMaxHeight().clip(CommunityGlass.Pill).background(FriendsLook.MainButton))
                    }
                    Text("${step.found} found so far", color = FriendsLook.Muted, fontSize = 13.sp)
                }
                is PartyJoinStep.Found -> Column(Modifier.fillMaxWidth().heroCard().padding(18.dp), verticalArrangement = Arrangement.spacedBy(15.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                        Box(Modifier.size(44.dp).clip(CircleShape).background(FriendsLook.MainButton), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Check, contentDescription = null, tint = FriendsLook.Ink, modifier = Modifier.size(24.dp))
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("Found a match", color = CommunityGlass.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Text("Starting where $host is" + step.positionMs?.let { ", ${clockTime(it)}" }.orEmpty(), color = FriendsLook.Muted, fontSize = 14.sp)
                        }
                    }
                    if (step.facts.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        step.facts.forEach { f ->
                            Text(
                                f, color = Color(0xFFCDEFFF), fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clip(CommunityGlass.Pill).background(Color(0x1F7FDBFF)).border(1.dp, Color(0x477FDBFF), CommunityGlass.Pill).padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
                is PartyJoinStep.Choice -> PictureCards(host, step)
                is PartyJoinStep.NoMatch -> {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(if (step.sources.isEmpty()) "No sources found" else "No exact match", color = CommunityGlass.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text(
                            if (step.sources.isEmpty()) "None of your sources have this one right now." else "Pick one of yours. Timing may be a little off.",
                            color = FriendsLook.Muted, fontSize = 14.sp,
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        step.sources.forEachIndexed { i, s ->
                            val shape = RoundedCornerShape(20.dp)
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(shape).background(if (i == 0) Color(0x217FDBFF) else Color(0x0DFFFFFF))
                                    .border(if (i == 0) 1.5.dp else 1.dp, if (i == 0) FriendsLook.Accent else Color(0x1AFFFFFF), shape)
                                    .clickable(role = Role.Button, onClickLabel = "Play", onClick = s.onPick).padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(s.name, color = CommunityGlass.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(s.detail, color = if (i == 0) FriendsLook.AccentSoft else FriendsLook.Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = FriendsLook.AccentSoft)
                            }
                        }
                    }
                }
            }
            SoftButton(
                when (step) { is PartyJoinStep.Finding -> "Pick it myself"; is PartyJoinStep.Found, is PartyJoinStep.Choice -> "Use a different one"; is PartyJoinStep.NoMatch -> "See all sources" },
                Modifier.fillMaxWidth().heightIn(min = 50.dp), onClick = onPickMyself,
            )
        }
        Box(Modifier.windowInsetsPadding(WindowInsets.systemBars).padding(start = 16.dp, top = 12.dp)) {
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(Color(0x8C050B18)).border(1.dp, Color(0x29FFFFFF), CircleShape).clickable(role = Role.Button, onClickLabel = "Close", onClick = onClose),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Close, contentDescription = "Close", tint = CommunityGlass.Text) }
        }
    }
}

/** The host has another quality: yours is picked, and starts by itself after five seconds (owner-approved mockup, Dec 25). */
@Composable
private fun PictureCards(host: String, step: PartyJoinStep.Choice) {
    var same by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var left by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(5) }
    androidx.compose.runtime.LaunchedEffect(same) {
        left = 5
        while (left > 0) {
            kotlinx.coroutines.delay(1_000)
            left--
        }
        step.onStart(same)
    }
    Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        PictureCard("My best", "${step.mine}, ${if (step.sharper) "sharpest for you" else "your usual pick"}", "Picked for you", FriendsLook.OnlineText, !same, Modifier.weight(1f)) { same = false }
        PictureCard("Same as $host", "${step.theirs}, ${if (step.sameCopy) "the same copy" else "another copy"}", if (step.sameCopy) "Lines up right away" else "Lines up after a moment", FriendsLook.Muted, same, Modifier.weight(1f)) { same = true }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(if (left == 1) "Starts in 1 second" else "Starts in $left seconds", Modifier.weight(1f), color = Color(0xFFCFE3F7), fontSize = 16.sp)
        MainButton("Start now") { step.onStart(same) }
    }
}

@Composable
private fun PictureCard(title: String, text: String, line: String, lineColor: Color, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier.fillMaxHeight().clip(shape).background(if (on) Color(0xFF123A52) else Color(0xFF14223F)).border(if (on) 2.5.dp else 1.5.dp, if (on) FriendsLook.Accent else Color(0x2EFFFFFF), shape)
            .clickable(role = Role.RadioButton, onClick = onClick).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(title, color = CommunityGlass.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(text, color = Color(0xFFC7D6E8), fontSize = 15.sp, lineHeight = 20.sp)
        Text(line, color = lineColor, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}
