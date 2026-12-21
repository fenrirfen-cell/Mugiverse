package com.nuvio.app.features.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Report a problem: a short, user-reviewed diagnostic text. Nothing is uploaded; you copy it and
 * share it yourself. It holds only the app version, platform, the time and the type of problem
 * you pick: no accounts, tokens, cookies, URLs, titles, covers, history or file paths.
 */
object ReportProblem {
    val kinds = listOf("Playback", "Sources / extensions", "Reading", "Library", "Display / layout", "Crash", "Other")

    fun build(kind: String, includeDevice: Boolean, nowMillis: Long): String = buildString {
        appendLine("MugiVerse problem report")
        appendLine("Version: ${com.nuvio.app.core.build.AppVersionConfig.VERSION_NAME}")
        appendLine("Platform: ${if (includeDevice) com.nuvio.app.getPlatform().name else "(not included)"}")
        appendLine("Problem type: $kind")
        appendLine("Time (UTC ms): $nowMillis")
        appendLine("App style: ${com.nuvio.app.mugi.MugiAppStyle.style.name.lowercase()}")
        appendLine()
        appendLine("Describe what happened:")
    }

    /** Removes anything that looks like a URL, an e-mail, a token or a file path from user text. */
    fun sanitize(text: String): String = text
        .replace(Regex("""https?://\S+"""), "[link]")
        .replace(Regex("""[\w.+-]+@[\w-]+\.[\w.]+"""), "[email]")
        .replace(Regex("""(?i)(token|key|password|cookie|secret)\s*[:=]\s*\S+"""), "$1=[removed]")
        .replace(Regex("""(/[\w.-]+){2,}"""), "[path]")
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ReportProblemDialog(onDismiss: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    var kind by remember { mutableStateOf(ReportProblem.kinds.first()) }
    var device by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    val now = remember { kotlin.time.Clock.System.now().toEpochMilliseconds() }
    val report = ReportProblem.sanitize(ReportProblem.build(kind, device, now))
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Report a problem") },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                Text("Nothing is sent automatically. Review the report, copy it, then paste it where you want to share it.", fontSize = 13.sp)
                androidx.compose.foundation.layout.FlowRow {
                    ReportProblem.kinds.forEach { k ->
                        androidx.compose.material3.FilterChip(selected = k == kind, onClick = { kind = k }, label = { Text(k) }, modifier = Modifier.heightIn(min = 40.dp))
                    }
                }
                androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    androidx.compose.material3.Checkbox(checked = device, onCheckedChange = { device = it })
                    Text("Include device platform", fontSize = 14.sp)
                }
                Text("Preview", fontSize = 13.sp)
                Text(report, fontSize = 12.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
            }
        },
        confirmButton = {
            TextButton(onClick = { clipboard.setText(AnnotatedString(report)); copied = true }) { Text(if (copied) "Copied" else "Copy report") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}
