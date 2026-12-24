package com.nuvio.app.features.tube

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.app.mugi.MugiNavItem

/** MugiTube's own bottom bar (owner-approved mockup, Dec 24): one bar in the colors of the video, Worlds at its end. */
@Composable
internal fun TubeBar(items: List<MugiNavItem>, enabled: Boolean, onWorlds: () -> Unit) {
    val tint by TubeNav.tint.collectAsState()
    val shape = RoundedCornerShape(31.dp)
    Box(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 8.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.widthIn(max = 620.dp).fillMaxWidth().height(62.dp).clip(shape).background(Color(0xFF17181E))) {
            TubeWash(tint, Modifier.matchParentSize(), fade = false, dim = 0.45f)
            Box(Modifier.matchParentSize().border(1.dp, Color(0x29FFFFFF), shape))
            Row(Modifier.fillMaxSize().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                items.forEach { i -> Tab(i.label, i.icon, i.selected, enabled = true, Modifier.weight(1f), i.onClick) }
                Box(Modifier.width(1.dp).height(30.dp).background(Color(0x38FFFFFF)))
                Tab("Worlds", Icons.Rounded.ViewCarousel, false, enabled, Modifier.weight(1f), onWorlds)
            }
        }
    }
}

@Composable
private fun Tab(name: String, icon: ImageVector?, on: Boolean, enabled: Boolean, modifier: Modifier, onTap: () -> Unit) {
    val color = if (on) Color.White else Color(0xD1FFFFFF)
    Column(
        modifier.fillMaxHeight().clip(RoundedCornerShape(24.dp)).clickable(enabled = enabled, role = Role.Tab, onClick = onTap).semantics { selected = on },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        if (icon != null) Icon(icon, null, tint = color, modifier = Modifier.size(22.dp))
        Text(name, color = color, fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Box(Modifier.padding(top = 2.dp).width(18.dp).height(3.dp).clip(CircleShape).background(if (on) TubeColors.Orange else Color.Transparent))
    }
}
