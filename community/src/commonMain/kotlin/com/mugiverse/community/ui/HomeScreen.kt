package com.mugiverse.community.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mugiverse.community.api.CommunityException
import com.mugiverse.community.model.CommunityConfig
import com.mugiverse.community.model.Me
import com.mugiverse.community.model.RoomInfo
import com.mugiverse.community.state.CommunityController
import kotlinx.coroutines.delay

private enum class Tab(val label: String) { Discover("Discover"), MyRooms("My Rooms"), WatchParty("Watch Party") }

@Composable
internal fun HomeScreen(controller: CommunityController, me: Me, config: CommunityConfig, open: (Screen) -> Unit, back: () -> Unit) {
    var tab by rememberSaveable { mutableStateOf(Tab.Discover) }
    ToTopHost(Modifier.fillMaxSize(), 24.dp) { Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = CommunityGlass.Text) }
            Text("Community", color = CommunityGlass.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Box(Modifier.clip(RoundedCornerShape(50)).clickable(role = Role.Button) { open(Screen.Account) }.padding(4.dp)) {
                PresetAvatar(me.avatar, 36.dp)
            }
        }
        // Messages stays hidden until direct messages are reviewed.
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tab.entries.forEach { t -> GlassPill(t.label, t == tab) { tab = t } }
        }
        when (tab) {
            Tab.Discover -> Discover(controller, me, open)
            Tab.MyRooms -> MyRooms(controller, open)
            Tab.WatchParty -> WatchPartyTab(controller, open)
        }
    } }
}

@Composable
private fun Discover(controller: CommunityController, me: Me, open: (Screen) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("all") }
    var rooms by remember { mutableStateOf<List<RoomInfo>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(query, filter) {
        if (query.isNotEmpty()) delay(300)
        rooms = try {
            controller.call { it.rooms(query = query, area = if (filter == "mature") "mature" else null) }
        } catch (e: CommunityException) {
            error = e.message
            emptyList()
        }
    }
    val systemKinds = setOf("lounge", "recommendations", "feedback", "cinema", "library")
    val visible = rooms.orEmpty().filter { r ->
        when (filter) {
            "cinema" -> r.kind == "cinema" || r.mediaType in setOf("movie", "tv", "anime", "asian_drama")
            "library" -> r.kind == "library" || r.mediaType in setOf("manga", "manhwa", "manhua", "webtoon", "light_novel", "web_novel", "novel", "comic")
            else -> true
        }
    }
    LazyColumn(Modifier.fillMaxSize(), state = androidx.compose.foundation.lazy.rememberLazyListState().withToTop(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 24.dp)) {
        item {
            Column(Modifier.padding(16.dp).fillMaxWidth().frostedGlass().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Find your crew", color = CommunityGlass.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text("Join story rooms, discuss, and meet fellow fans across genres.", color = CommunityGlass.Text.copy(alpha = 0.85f))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it.take(60) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = CommunityGlass.TextMuted) },
                    placeholder = { Text("Search rooms by title") },
                    singleLine = true,
                    colors = glassFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        item {
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (listOf("all" to "All", "cinema" to "Cinema", "library" to "Library") + if (me.matureEligible) listOf("mature" to "Mature 18+") else emptyList())
                    .forEach { (key, label) -> GlassPill(label, filter == key) { filter = key } }
            }
        }
        error?.let { item { Notice(it, warning = true) } }
        if (rooms == null) {
            item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = CommunityGlass.IceBlue) } }
        }
        val stories = visible.filter { it.kind == "story" }
        if (stories.isNotEmpty()) {
            item { SectionTitle("Story Rooms") }
            items(stories, key = { it.id }) { room -> RoomRow(room) { open(Screen.Room(room)) } }
        }
        val system = visible.filter { it.kind in systemKinds }
        if (system.isNotEmpty()) {
            item { SectionTitle("Lounges") }
            items(system, key = { it.id }) { room -> RoomRow(room) { open(Screen.Room(room)) } }
        }
        item {
            // Mature Community: 18+ by declaration (separate confirmation, 7-day-old account, no restrictions).
            Row(
                Modifier.padding(16.dp).fillMaxWidth().smokedGlass().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(Icons.Rounded.Lock, contentDescription = null, tint = CommunityGlass.Warning, modifier = Modifier.size(28.dp))
                Column(Modifier.weight(1f)) {
                    Text("Mature Community · 18+", color = CommunityGlass.Text, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (me.matureEligible) "Tap \"Mature 18+\" above to browse mature rooms." else "Join from your Community profile: confirm you're 18+ (account must be 7 days old).",
                        color = CommunityGlass.TextMuted, fontSize = 13.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun MyRooms(controller: CommunityController, open: (Screen) -> Unit) {
    var rooms by remember { mutableStateOf<List<RoomInfo>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        rooms = try {
            controller.call { it.myRooms() }
        } catch (e: CommunityException) {
            error = e.message
            emptyList()
        }
    }
    LazyColumn(Modifier.fillMaxSize(), state = androidx.compose.foundation.lazy.rememberLazyListState().withToTop()) {
        error?.let { item { Notice(it, warning = true) } }
        val list = rooms
        if (list == null) {
            item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = CommunityGlass.IceBlue) } }
        } else if (list.isEmpty()) {
            item { Notice("Rooms you follow show up here. Open a room and tap Follow.") }
        } else {
            items(list, key = { it.id }) { room -> RoomRow(room) { open(Screen.Room(room)) } }
        }
    }
}

@Composable
internal fun RoomRow(room: RoomInfo, onClick: () -> Unit) {
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 5.dp).fillMaxWidth().heightIn(min = 64.dp).smokedGlass()
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(room.title, color = CommunityGlass.Text, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = listOfNotNull(
                room.mediaType?.replace('_', ' ')?.replaceFirstChar { it.uppercase() },
                "${room.followers} following",
                if (room.recentlyActive) "Active today" else null,
                if (room.locked) "Locked" else null,
            ).joinToString(" · ")
            Text(sub, color = CommunityGlass.TextMuted, fontSize = 13.sp)
        }
    }
}

/** From a title's details page or Atlas: opens (or creates) that title's Story Room. */
@Composable
internal fun OpenStoryRoom(controller: CommunityController, target: Screen.OpenStory, onOpened: (RoomInfo) -> Unit, back: () -> Unit) {
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(target) {
        try {
            onOpened(controller.call { it.storyRoom(target.mediaKey, target.mediaType, target.title) })
        } catch (e: CommunityException) {
            error = e.message
        }
    }
    val e = error
    if (e == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = CommunityGlass.IceBlue) }
    } else {
        Message(e, back)
    }
}
