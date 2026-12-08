package com.nuvio.app.features.atlas.expansion

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nuvio.app.mugi.MugiAether
import com.nuvio.app.mugi.MugiModern

/** Shared look for the Atlas expansion: Modern dark base, smoked glass panels, ice-blue accent. */
internal object X {
    val Accent get() = MugiAether.Accent
    /** Dark ink on the filled accent (never white on ice blue). */
    val OnAccent = Color(0xFF06222E)
    val Bg get() = MugiModern.Background
    val Text get() = MugiModern.Text
    val Muted get() = MugiModern.Muted
    val Border get() = MugiModern.Border
    val Warn = Color(0xFFFFB547)
    val Good = Color(0xFF6EE7A8)
    /** Smoked glass: translucent vertical gradient + a faint top edge; static (no live blur). */
    val Glass = Brush.verticalGradient(listOf(Color(0xE8232731), Color(0xF0141619)))
    val Edge = Brush.verticalGradient(listOf(Color(0x40FFFFFF), Color(0x12FFFFFF), Color(0x0AFFFFFF)))
}

/** Full-screen expansion page (a dialog above Atlas / details), with back and optional refresh. */
@Composable
internal fun XPage(
    title: String,
    onBack: () -> Unit,
    subtitle: String? = null,
    onRefresh: (() -> Unit)? = null,
    refreshing: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(onDismissRequest = onBack, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(
            Modifier.fillMaxSize().background(X.Bg).padding(
                top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding(),
                bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
            ),
        ) {
            Row(Modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = X.Text) }
                Column(Modifier.weight(1f)) {
                    Text(title, color = X.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (subtitle != null) Text(subtitle, color = X.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (onRefresh != null) IconButton(onClick = onRefresh, enabled = !refreshing) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh", tint = X.Muted)
                }
            }
            if (refreshing) androidx.compose.material3.LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(2.dp), color = X.Accent, trackColor = Color.Transparent,
            )
            // tablets / unfolded: keep a readable column
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 720.dp).fillMaxSize(), content = content)
            }
        }
    }
}

/** Smoked-glass panel. */
@Composable
internal fun Glass(modifier: Modifier = Modifier, padding: Dp = 12.dp, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier.clip(shape).background(X.Glass).border(1.dp, X.Edge, shape).padding(padding),
        content = content,
    )
}

/** Filled accent action (dark text on ice blue), 48dp tall. */
@Composable
internal fun AccentButton(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier.defaultMinSize(minHeight = 48.dp).clip(shape).background(if (enabled) X.Accent else X.Accent.copy(alpha = 0.35f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = X.OnAccent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
}

/** Outlined action, 48dp tall. */
@Composable
internal fun GhostButton(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier.defaultMinSize(minHeight = 48.dp).clip(shape).border(1.dp, if (enabled) X.Accent.copy(alpha = 0.7f) else X.Border, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = if (enabled) X.Text else X.Muted, fontSize = 14.sp, maxLines = 1) }
}

/** Selectable chip (segmented choices); 40dp tall inside a 48dp row. */
@Composable
internal fun XChip(label: String, on: Boolean, modifier: Modifier = Modifier, role: Role = Role.Tab, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Text(
        label, color = if (on) X.OnAccent else X.Text, fontSize = 13.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1,
        modifier = modifier.clip(shape).background(if (on) X.Accent else Color.Transparent)
            .border(1.dp, if (on) X.Accent else X.Border, shape)
            .clickable(role = role, onClickLabel = label, onClick = onClick).semantics { selected = on }
            .padding(horizontal = 13.dp, vertical = 9.dp),
    )
}

/** Small status tag (outlined, accent or muted). */
@Composable
internal fun Tag(label: String, color: Color = X.Accent) {
    val shape = RoundedCornerShape(50)
    Text(
        label, color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
        modifier = Modifier.clip(shape).border(1.dp, color.copy(alpha = 0.6f), shape).padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

@Composable
internal fun SectionTitle(text: String, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = X.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        trailing()
    }
}

@Composable
internal fun Note(text: String, modifier: Modifier = Modifier, color: Color = X.Muted) {
    Text(text, color = color, fontSize = 12.sp, lineHeight = 16.sp, modifier = modifier.padding(horizontal = 16.dp, vertical = 4.dp))
}

@Composable
internal fun ChipRow(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = content,
    )
}
