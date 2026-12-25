package com.mugiverse.community.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mugiverse.community.api.CommunityException
import com.mugiverse.community.model.Friend
import com.mugiverse.community.state.CommunityController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * "Watch this together" (owner-approved mockup, Dec 25): the friends button in the player's top row opens this card.
 * Pick people, tap Invite, done; the show goes on. [already] is who's in the party with you (empty: no party yet).
 */
@Composable
fun PartyInviteCard(
    controller: CommunityController, at: String, already: Set<String>, inParty: Boolean,
    onInvite: suspend (List<String>) -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier,
) {
    var friends by remember { mutableStateOf<List<Friend>?>(null) }
    var chosen by remember { mutableStateOf(setOf<String>()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(already) {
        try {
            val all = controller.call { it.friends() }.friends.filter { it.id !in already }
            friends = all
            if (all.size == 1) chosen = setOf(all[0].id)
        } catch (e: CommunityException) {
            error = e.message
        }
    }
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier.width(320.dp).clip(shape).background(FriendsLook.HeroFill).border(1.dp, FriendsLook.HeroRim, shape)
            .pointerInput(Unit) { detectTapGestures { } } // a tap beside a face isn't a tap on the show
            .verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(if (inParty) "Invite more friends" else "Watch this together", color = CommunityGlass.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("They start where you are: $at", color = FriendsLook.Muted, fontSize = 15.sp)
        }
        val list = friends
        when {
            list == null && error == null -> Box(Modifier.fillMaxWidth().heightIn(min = 84.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp), color = FriendsLook.Accent) }
            list.isNullOrEmpty() -> if (error == null) Text(if (inParty) "All your friends are already here." else "No friends yet. Add them in Friends, under People.", color = CommunityGlass.Text, fontSize = 15.sp)
            else -> Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                list.forEach { f ->
                    val on = f.id in chosen
                    Column(
                        Modifier.width(84.dp).clip(RoundedCornerShape(16.dp))
                            .clickable(enabled = !busy, role = Role.Checkbox) { chosen = if (on) chosen - f.id else if (chosen.size < 7 - already.size) chosen + f.id else chosen }
                            .semantics { selected = on; contentDescription = "Invite ${f.handle}" }.padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(Modifier.size(58.dp).border(3.dp, if (on) FriendsLook.Accent else Color.Transparent, CircleShape), contentAlignment = Alignment.Center) { PresetAvatar(f.avatar, 48.dp) }
                        Text(f.handle, color = CommunityGlass.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                    }
                }
            }
        }
        error?.let { Text(it, color = CommunityGlass.Danger, fontSize = 14.sp) }
        if (!list.isNullOrEmpty()) MainButton(if (busy) "Inviting…" else "Invite", Modifier.fillMaxWidth(), enabled = !busy && chosen.isNotEmpty()) {
            busy = true
            error = null
            scope.launch {
                try {
                    onInvite(chosen.toList())
                    val names = list.filter { it.id in chosen }.map { it.handle }
                    controller.notice("Invited ${names.joinToString(" and ")}")
                    onClose()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: CommunityException) {
                    error = e.message
                } finally {
                    busy = false
                }
            }
        }
    }
}
