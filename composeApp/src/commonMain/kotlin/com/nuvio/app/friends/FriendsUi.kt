package com.nuvio.app.friends

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/**
 * "Watch together" on a title page (private beta builds only). Starts a Friends party for the title's public id;
 * each friend then picks their own source, audio and subtitles.
 */
@Composable
fun FriendsWatchTogetherButton(metaId: String, metaType: String, title: String) {
    if (!FriendsBridge.available) return
    val scope = rememberCoroutineScope()
    val accent = com.nuvio.app.mugi.MugiAether.Accent
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp).heightIn(min = 44.dp).clip(RoundedCornerShape(50))
            .border(1.dp, accent.copy(alpha = 0.7f), RoundedCornerShape(50))
            .clickable(role = Role.Button, onClickLabel = "Watch together") {
                scope.launch {
                    val checked = runCatching { com.nuvio.app.features.tmdb.TmdbService.publicCatalogCheck(metaId, metaType) }.getOrNull()
                    val key = checked?.first ?: metaId.takeIf { id -> listOf("anilist:", "mal:", "kitsu:").any { id.startsWith(it) } }
                    if (key == null) {
                        com.nuvio.app.core.ui.NuvioToastController.show("Watch together needs a title from the public catalog.")
                        return@launch
                    }
                    FriendsBridge.open?.invoke(FriendsEntry.WatchTogether(key, if (metaType == "movie") "movie" else "series", title, null, null))
                }
            }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Groups, null, tint = accent, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text("Watch together", color = accent, fontSize = 15.sp)
    }
}

/**
 * "Watch together" as one of the title page's own action buttons (owner-approved placement, Dec 18: in the row with
 * My list / Mark watched), instead of a separate pill under it. Null when Friends isn't in this build.
 */
@Composable
fun rememberFriendsWatchTogetherAction(metaId: String, metaType: String, title: String): com.nuvio.app.features.details.components.DetailSecondaryAction? {
    if (!FriendsBridge.available) return null
    val scope = rememberCoroutineScope()
    return com.nuvio.app.features.details.components.DetailSecondaryAction(
        label = "Together",
        icon = Icons.Rounded.Groups,
        onClick = { scope.launch { startWatchTogether(metaId, metaType, title) } },
    )
}

/** Starts a Friends party for a public catalog title (each friend then picks their own source, audio and subtitles). */
private suspend fun startWatchTogether(metaId: String, metaType: String, title: String) {
    val checked = runCatching { com.nuvio.app.features.tmdb.TmdbService.publicCatalogCheck(metaId, metaType) }.getOrNull()
    val key = checked?.first ?: metaId.takeIf { id -> listOf("anilist:", "mal:", "kitsu:").any { id.startsWith(it) } }
    if (key == null) {
        com.nuvio.app.core.ui.NuvioToastController.show("Watch together needs a title from the public catalog.")
        return
    }
    val opener = FriendsBridge.open
    if (opener == null) {
        // never a silent tap: say why nothing opened
        com.nuvio.app.core.ui.NuvioToastController.show("Friends is still starting. Try again in a moment.")
        return
    }
    opener(FriendsEntry.WatchTogether(key, if (metaType == "movie") "movie" else "series", title, null, null))
}
