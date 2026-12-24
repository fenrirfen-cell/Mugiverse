package com.nuvio.app.features.tube

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** MugiTube's settings, Notifications (owner-approved mockup, Dec 24). */
@Composable
internal fun TubeAlertsPage(phone: TubeAlertsPhone, onBack: () -> Unit) {
    val data by TubeStore.state.collectAsState()
    val signedIn by TubeBridge.signedIn.collectAsState()
    val kept by phone.kept.collectAsState()
    val scope = rememberCoroutineScope()
    var allowed by remember { mutableStateOf(true) }
    var hears by remember { mutableStateOf(phone.hears()) }
    // you may have changed it in Android's own settings and come back
    LaunchedEffect(Unit) {
        while (true) {
            allowed = phone.allowed()
            val now = phone.hears()
            if (now && !hears) phone.sync()
            hears = now
            delay(1_000)
        }
    }
    fun set(block: () -> Unit) { block(); phone.sync() }
    Dialog(onDismissRequest = onBack, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(TubeColors.Page), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(48.dp).clip(CircleShape).background(TubeColors.Glass).clickable(role = Role.Button, onClick = onBack).semantics { contentDescription = "Back" }, contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, tint = Color.White, modifier = Modifier.size(24.dp))
                    }
                    Text("Notifications", color = Color.White, fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
                }
                if (!allowed && (data.alerts || data.alertsLive)) Step("Your phone is blocking them", "Notifications from MugiVerse are off.") {
                    Pill("Turn on") { scope.launch { if (!phone.ask()) phone.openNotificationSettings() } }
                }
                Group {
                    Line("New videos", "From the channels where your YouTube bell is on", data.alerts) { set { TubeStore.alerts(it) } }
                    Rule()
                    Line("Live now", "When one of them goes live", data.alertsLive) { set { TubeStore.alertsLive(it) } }
                }
                val any = data.alerts || data.alertsLive
                Group {
                    Line("Right away", "Shows it the moment the YouTube app gets it. Needs the YouTube app and one extra permission", data.alertsNow, any) { set { TubeStore.alertsNow(it) } }
                    if (data.alertsNow && any && !hears) Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Said("1.  Tap the button and switch MugiVerse on. Android will say it can read all notifications. MugiTube only looks at the ones from YouTube.")
                        Pill("Open the permission") { phone.openHearing() }
                        Said("2.  If your phone says \"Restricted setting\": open App info, tap the three dots at the top, then \"Allow restricted settings\". After that, do step 1 again.")
                        Pill("Open App info") { phone.openAppInfo() }
                    }
                    Rule()
                    Line("Hide the one from YouTube", "So you don't get it twice", data.alertsHide, any && data.alertsNow) { set { TubeStore.alertsHide(it) } }
                }
                Text(TubeAlerts.status(kept, signedIn, data.alertsNow && hears, phone::clock), color = TubeColors.Soft, fontSize = 15.sp, lineHeight = 21.sp, modifier = Modifier.padding(horizontal = 4.dp))
            }
        }
    }
}

@Composable
private fun Group(content: @Composable () -> Unit) = Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color(0xFF1C1C1F))) { content() }

@Composable
private fun Rule() = Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x22FFFFFF)))

@Composable
private fun Said(text: String) = Text(text, color = TubeColors.Soft, fontSize = 15.sp, lineHeight = 21.sp)

@Composable
private fun Step(name: String, about: String, button: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(TubeColors.Orange.copy(alpha = 0.18f)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(name, color = Color.White, fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.Bold)
        Said(about)
        button()
    }
}

@Composable
private fun Line(name: String, about: String, on: Boolean, enabled: Boolean = true, set: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).clickable(enabled = enabled, role = Role.Switch) { set(!on) }.alpha(if (enabled) 1f else 0.5f).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(name, color = Color.White, fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)
            Text(about, color = TubeColors.Soft, fontSize = 15.sp, lineHeight = 20.sp)
        }
        Switch(
            checked = on, onCheckedChange = set, enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedTrackColor = TubeColors.Orange, checkedThumbColor = TubeColors.Ink, uncheckedTrackColor = Color(0xFF3A3B44), uncheckedThumbColor = TubeColors.Soft, uncheckedBorderColor = Color.Transparent,
                disabledUncheckedTrackColor = Color(0xFF3A3B44), disabledUncheckedThumbColor = TubeColors.Soft, disabledUncheckedBorderColor = Color.Transparent, disabledCheckedTrackColor = TubeColors.Orange, disabledCheckedThumbColor = TubeColors.Ink,
            ),
        )
    }
}
