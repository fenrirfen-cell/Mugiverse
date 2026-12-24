package com.nuvio.app.features.shorts

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.app.core.build.AppFeaturePolicy
import com.nuvio.app.core.ui.NuvioModalBottomSheet
import com.nuvio.app.features.updater.AppUpdate
import com.nuvio.app.features.updater.AppUpdaterPlatform
import com.nuvio.app.features.updater.AppUpdaterUiState
import com.nuvio.app.mugi.MugiModern
import com.nuvio.app.readmode.FenrirAppUpdates
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.mugi_launcher_icon
import org.jetbrains.compose.resources.painterResource

/** What the update button says, and the short list of what's new. */
object ShortsUpdateText {
    /** At most four plain points from the release's notes. */
    fun points(notes: String): List<String> = notes.lines().map { it.trim() }
        .filter { it.startsWith("- ") || it.startsWith("* ") }
        .map { it.drop(2).replace("**", "").replace("`", "").trim() }
        .filter { it.isNotEmpty() }.take(4)

    fun button(downloading: Boolean, progress: Float?, ready: Boolean, failed: Boolean): String = when {
        downloading -> if (progress == null) "Starting" else "${(progress * 100).toInt().coerceIn(0, 100)}%"
        ready -> "Install"
        failed -> "Try again"
        else -> "Update"
    }
}

/** App updates without leaving Shorts (owner, Dec 22): a small arrow to check, a rose button when one is ready. */
@Composable
internal fun ShortsUpdateButton(modifier: Modifier = Modifier) {
    if (!AppFeaturePolicy.inAppUpdaterEnabled || !AppUpdaterPlatform.isSupported) return
    val updater = FenrirAppUpdates.controller
    val state by updater.uiState.collectAsState()
    var open by remember { mutableStateOf(false) }
    val update = state.update
    if (update == null) {
        Box(
            modifier.size(48.dp).clip(CircleShape).background(ShortsColors.Rose.copy(alpha = 0.16f))
                .clickable(enabled = !state.isChecking, role = Role.Button, onClickLabel = "Check for an update") { updater.checkForUpdates(force = true, showNoUpdateFeedback = true) }
                .semantics { contentDescription = if (state.isChecking) "Checking for an update" else "Check for an update" },
            contentAlignment = Alignment.Center,
        ) {
            if (state.isChecking) CircularProgressIndicator(color = ShortsColors.Rose, strokeWidth = 2.5.dp, modifier = Modifier.size(22.dp))
            else Icon(Icons.Rounded.Download, null, tint = ShortsColors.Rose, modifier = Modifier.size(24.dp))
        }
    } else {
        RosePill(state.label(), Icons.Rounded.Download, { open = true }, modifier)
        if (open) UpdateSheet(update, state, onGo = { if (state.downloadedApkPath != null) updater.installDownloadedUpdate() else updater.downloadUpdate() }) { open = false }
    }
}

internal fun AppUpdaterUiState.label() = ShortsUpdateText.button(isDownloading, downloadProgress, downloadedApkPath != null, errorMessage != null)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UpdateSheet(update: AppUpdate, state: AppUpdaterUiState, onGo: () -> Unit, color: Color = ShortsColors.Rose, ink: Color = ShortsColors.Ink, panel: Color = ShortsColors.Panel, onDone: () -> Unit) {
    NuvioModalBottomSheet(onDismissRequest = onDone, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = panel) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 22.dp, end = 22.dp, bottom = 18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(Res.drawable.mugi_launcher_icon), null, Modifier.size(56.dp).clip(CircleShape))
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(if (state.downloadedApkPath != null) "Ready to install" else "Update ready", color = MugiModern.Text, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                    Text("New version ${update.tag.substringAfterLast("-")}", color = MugiModern.Muted, fontSize = 15.sp)
                }
            }
            val points = remember(update.tag) { ShortsUpdateText.points(update.notes) }
            if (points.isNotEmpty()) Column(Modifier.padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                points.forEach { p ->
                    Row {
                        Box(Modifier.padding(top = 8.dp).size(7.dp).clip(CircleShape).background(color))
                        Spacer(Modifier.width(10.dp))
                        Text(p, color = MugiModern.Text, fontSize = 15.sp, lineHeight = 21.sp)
                    }
                }
            }
            state.errorMessage?.let { Text(it, color = color, fontSize = 14.sp, modifier = Modifier.padding(top = 14.dp)) }
            Spacer(Modifier.height(20.dp))
            RosePill(
                when {
                    state.isDownloading -> "Downloading ${state.label()}"
                    state.downloadedApkPath != null -> "Install now"
                    state.errorMessage != null -> "Try again"
                    else -> "Update now"
                },
                null, onGo, Modifier.fillMaxWidth(), enabled = !state.isDownloading, color = color, ink = ink,
            )
            TextButton(onClick = onDone, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                Text(if (state.isDownloading) "Hide" else "Later", color = MugiModern.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
