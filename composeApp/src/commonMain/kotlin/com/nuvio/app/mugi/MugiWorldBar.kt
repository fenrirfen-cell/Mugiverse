package com.nuvio.app.mugi

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.app.features.tube.TubeNav
import com.nuvio.app.features.tube.TubeWash

/**
 * The bottom bar of every world (owner-approved mockup, Dec 24): one bar, Worlds always at its end, and the color says
 * where you are: violet in Watch, pink in Shorts, the video's own colors in MugiTube. (The Library has the same bar in
 * its own app part, `ReadFoldDock`.)
 */
@Composable
internal fun MugiWorldBar(world: MugiWorld, items: List<MugiNavItem>, enabled: Boolean, onWorlds: () -> Unit) {
    val shape = RoundedCornerShape(31.dp)
    val accent = when (world) {
        MugiWorld.TUBE -> Color(0xFFFF9A6B)
        MugiWorld.SHORTS -> Color(0xFFFF9DB4)
        else -> MugiFold.Cyan
    }
    val badge by com.nuvio.app.friends.FriendsBridge.badge.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 8.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.widthIn(max = 620.dp).fillMaxWidth().height(62.dp).clip(shape).background(Color(0xFF17181E))) {
            if (world == MugiWorld.TUBE) {
                val tint by TubeNav.tint.collectAsState()
                TubeWash(tint, Modifier.matchParentSize(), fade = false, dim = 0.45f)
            } else Box(
                Modifier.matchParentSize().background(
                    Brush.linearGradient(if (world == MugiWorld.SHORTS) listOf(Color(0xFF6A2558), Color(0xFF451B3D), Color(0xFF7A2650)) else listOf(Color(0xFF3B2A78), Color(0xFF2A1D55), Color(0xFF4B2D7A))),
                ),
            )
            // Watch: the colors of the show on the big card, like the page around it
            if (world == MugiWorld.WATCH) MugiHeroTint(Modifier.matchParentSize())
            Box(Modifier.matchParentSize().border(1.dp, Color(0x33FFFFFF), shape))
            Row(Modifier.fillMaxSize().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                items.forEach { i -> Tab(i, i.selected, accent, enabled = true, dot = i.friendsDot && badge.total > 0, Modifier.weight(1f), i.onClick) }
                Box(Modifier.width(1.dp).height(30.dp).background(Color(0x38FFFFFF)))
                Tab(MugiNavItem("Worlds", false, onWorlds, Icons.Rounded.ViewCarousel), false, accent, enabled, dot = false, Modifier.weight(1f), onWorlds)
            }
        }
    }
}

@Composable
private fun Tab(item: MugiNavItem, on: Boolean, accent: Color, enabled: Boolean, dot: Boolean, modifier: Modifier, onTap: () -> Unit) {
    val color = if (on) Color.White else Color(0xD1FFFFFF)
    Column(
        modifier.fillMaxHeight().clip(RoundedCornerShape(24.dp)).clickable(enabled = enabled, role = Role.Tab, onClick = onTap).semantics { selected = on },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Box {
            val painter = item.painter
            if (item.icon != null) Icon(item.icon, null, tint = color, modifier = Modifier.size(22.dp))
            else if (painter != null) Icon(painter, null, tint = color, modifier = Modifier.size(22.dp))
            if (dot) Box(Modifier.align(Alignment.TopEnd).offset(x = 3.dp, y = (-2).dp).size(9.dp).clip(CircleShape).background(accent).border(1.5.dp, Color(0xFF17181E), CircleShape))
        }
        Text(item.label, color = color, fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Box(Modifier.padding(top = 2.dp).width(18.dp).height(3.dp).clip(CircleShape).background(if (on) accent else Color.Transparent))
    }
}
