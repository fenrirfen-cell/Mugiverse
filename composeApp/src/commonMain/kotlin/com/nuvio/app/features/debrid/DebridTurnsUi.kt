package com.nuvio.app.features.debrid

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.app.features.streams.StreamItem
import com.nuvio.app.mugi.MugiAether
import com.nuvio.app.mugi.MugiModern

/** The device that already plays with this link's service, or null when the link is free. Lights up again by itself. */
@Composable
internal fun rememberTakenBy(stream: StreamItem): String? {
    if (!DebridTurns.available) return null
    val inUse by DebridTurns.inUse.collectAsState()
    val choice by DebridTurns.choice.collectAsState()
    val service = remember(stream) { DebridTurns.serviceOf(stream) }
    LaunchedEffect(service, stream.addonId) { if (service != null) DebridTurns.learn(service, stream.addonId) }
    return DebridTurns.takenBy(service, inUse, choice)
}

/** A greyed-out link was tapped. */
@Composable
internal fun DebridInUseDialog(service: String?, device: String?, onPlayAnyway: () -> Unit, onDismiss: () -> Unit) {
    val name = DebridProviders.displayName(service)
    // it became free while the question was open
    if (device == null) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MugiModern.Surface,
        title = { Text("$name is in use", color = MugiModern.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Playing on $device.", color = MugiModern.Text, fontSize = 16.sp)
                Text("Starting it here too could get your account blocked. Pick a link that isn't grey, or stop it there first.", color = MugiModern.Muted, fontSize = 15.sp, lineHeight = 21.sp)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Pick another", color = MugiAether.Accent, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = { onDismiss(); onPlayAnyway() }) { Text("Play anyway", color = MugiModern.Muted) } },
    )
}
