package com.nuvio.app.features.atlas.expansion

import com.nuvio.app.mugi.mugiPage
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import com.nuvio.app.mugi.mugiGlassCover
import com.nuvio.app.mugi.MugiAether
import com.nuvio.app.mugi.MugiModern

/** Shared look for the Atlas expansion: Modern dark base, smoked glass panels, ice-blue accent. */
internal object X {
    val Accent get() = MugiAether.Accent
    /** Dark ink on the filled accent (never white on ice blue). */
    val OnAccent = Color(0xFF1A0A33)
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
        com.nuvio.app.mugi.ToTopHost(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().mugiPage(X.Bg).padding(
                top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding(),
                bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
            ),
        ) {
            Row(
                Modifier.fillMaxWidth().defaultMinSize(minHeight = 64.dp).xHeaderWave().padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // back: a smoked-glass circle (Atlas reference)
                Box(
                    Modifier.size(48.dp).xGlass(radius = 24.dp).clickable(role = Role.Button, onClickLabel = "Back", onClick = onBack),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = X.Text) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    // narrow screens (Fold cover): the title shrinks a little to fit on one line before it would be cut
                    androidx.compose.foundation.text.BasicText(
                        title,
                        style = androidx.compose.ui.text.TextStyle(color = X.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 17.sp, maxFontSize = 24.sp, stepSize = 1.sp),
                    )
                    if (subtitle != null) Text(subtitle, color = X.Muted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
}

/** Smoked-glass panel (frosted for featured cards). */
@Composable
internal fun Glass(modifier: Modifier = Modifier, padding: Dp = 12.dp, frosted: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.xGlass(if (frosted) XGlass.Frosted else XGlass.Smoked, 18.dp).padding(padding), content = content)
}

/* ── Atlas glass (owner's Atlas Compose kit, ported onto the shared MugiGlass tokens) ──
 * Kit layers: opaque body, localized top-left sheen, diagonal clear rim and a faint inner rim. Changes from
 * the kit: the sheen is drawn BEHIND the content (the kit drew it over text and artwork), the bodies are the
 * shared Smoke / Frost tokens (no second colour system), and only the thin rims sit on top. */
internal enum class XGlass { Smoked, Frosted, Selected }

internal fun Modifier.xGlass(kind: XGlass = XGlass.Smoked, radius: Dp = 18.dp): Modifier {
    val shape = RoundedCornerShape(radius)
    val body = when (kind) {
        XGlass.Smoked -> com.nuvio.app.mugi.MugiGlass.Smoke
        XGlass.Frosted -> com.nuvio.app.mugi.MugiGlass.Frost
        XGlass.Selected -> Brush.verticalGradient(listOf(Color(0xFFB2E8FF), X.Accent, Color(0xFF5AAACB)))
    }
    return this.clip(shape).background(body).drawWithCache {
        val r = radius.toPx()
        val w = 0.9.dp.toPx()
        val rim = Brush.linearGradient(
            listOf(Color.White.copy(alpha = 0.55f), Color(0xFFB9D7E6).copy(alpha = 0.22f), Color.White.copy(alpha = 0.08f)),
            start = Offset.Zero, end = Offset(size.width, size.height),
        )
        val sheen = Brush.radialGradient(
            listOf(Color.White.copy(alpha = if (kind == XGlass.Selected) 0.22f else 0.10f), Color.Transparent),
            center = Offset(size.width * 0.12f, 0f), radius = (size.width * 0.65f).coerceAtLeast(1f),
        )
        onDrawWithContent {
            drawRoundRect(sheen, cornerRadius = CornerRadius(r))
            drawContent()
            if (size.width > w * 4 && size.height > w * 4) {
                drawRoundRect(rim, topLeft = Offset(w / 2, w / 2), size = Size(size.width - w, size.height - w), cornerRadius = CornerRadius((r - w / 2).coerceAtLeast(0f)), style = Stroke(w))
                drawRoundRect(
                    Color.White.copy(alpha = 0.06f), topLeft = Offset(w * 2, w * 2), size = Size(size.width - w * 4, size.height - w * 4),
                    cornerRadius = CornerRadius((r - w * 2).coerceAtLeast(0f)), style = Stroke(w / 2),
                )
            }
        }
    }
}

/** A soft ice-blue wave in the top-right of page headers (drawn, no artwork). */
internal fun Modifier.xHeaderWave(): Modifier = this.drawBehind {
    val w = size.width
    val h = size.height
    val path = androidx.compose.ui.graphics.Path().apply {
        moveTo(w * 0.55f, 0f)
        cubicTo(w * 0.72f, h * 0.55f, w * 0.86f, h * 0.15f, w, h * 0.65f)
        lineTo(w, 0f); close()
    }
    drawPath(path, Brush.linearGradient(listOf(Color.Transparent, X.Accent.copy(alpha = 0.10f), X.Accent.copy(alpha = 0.04f)), start = Offset(w * 0.55f, 0f), end = Offset(w, h)))
}

/** Artwork in clear glass (shared cover rim); a neutral tile when there's no verified art. */
@Composable
internal fun XArt(model: Any?, modifier: Modifier = Modifier, radius: Dp = 14.dp, contentDescription: String? = null) {
    Box(modifier.clip(RoundedCornerShape(radius)).background(Color(0xFF1A1E25))) {
        if (model != null) coil3.compose.AsyncImage(
            model = model, contentDescription = contentDescription, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = Modifier.matchParentSize().mugiGlassCover(true, radius),
        )
    }
}

/** Featured hero: artwork with a dark foot and the title over it (frosted card). */
@Composable
internal fun XHero(art: Any?, title: String, subtitle: String?, modifier: Modifier = Modifier, eyebrow: String? = null, content: @Composable ColumnScope.() -> Unit = {}) {
    Column(modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).xGlass(XGlass.Frosted, 22.dp)) {
        Box(Modifier.fillMaxWidth().height(190.dp)) {
            if (art != null) coil3.compose.AsyncImage(
                model = art, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                alignment = Alignment.TopCenter, modifier = Modifier.matchParentSize(),
            )
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(0.3f to Color.Transparent, 1f to Color(0xF2121519))))
            Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 14.dp, vertical = 10.dp)) {
                if (eyebrow != null) Text(eyebrow.uppercase(), color = Color(0xFFD5D9E0), fontSize = 11.sp, letterSpacing = 0.8.sp, fontWeight = FontWeight.SemiBold)
                Text(title, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 29.sp)
                if (subtitle != null) Text(subtitle, color = Color(0xFFD5D9E0), fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), content = content)
    }
}

/** Full-width segmented control (Map / List, Last episode / Story so far …), dark text on ice. */
@Composable
internal fun XSegmented(options: List<String>, selected: Int, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    Row(modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).height(48.dp).xGlass(radius = 24.dp).padding(3.dp)) {
        options.forEachIndexed { i, l ->
            val on = i == selected
            Box(
                Modifier.weight(1f).fillMaxSize().then(if (on) Modifier.xGlass(XGlass.Selected, 21.dp) else Modifier.clip(RoundedCornerShape(21.dp)))
                    .clickable(role = Role.Tab, onClickLabel = l) { onSelect(i) }.semantics { this.selected = on },
                contentAlignment = Alignment.Center,
            ) { Text(l, color = if (on) X.OnAccent else X.Text, fontSize = 15.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }
        }
    }
}

/** Ice progress bar with an optional percent. */
@Composable
internal fun XProgress(fraction: Float?, modifier: Modifier = Modifier, label: String? = null) {
    if (fraction == null || !fraction.isFinite()) return
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(50)).background(Color(0xFF39434D))) {
            Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().clip(RoundedCornerShape(50)).background(X.Accent))
        }
        if (label != null) Text(label, color = X.Text, fontSize = 13.sp, modifier = Modifier.padding(start = 10.dp))
    }
}

/** "Data sources & credits": collapsible, attribution inside (required credits stay one tap away). */
@Composable
internal fun XCredits(content: @Composable ColumnScope.() -> Unit) {
    var open by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).xGlass(radius = 16.dp)) {
        Row(
            Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp).clickable(onClickLabel = if (open) "Hide data sources" else "Show data sources") { open = !open }
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("ⓘ", color = X.Muted, fontSize = 16.sp)
            Spacer(Modifier.width(10.dp))
            Text("Data sources & credits", color = X.Text, fontSize = 15.sp, modifier = Modifier.weight(1f))
            Text(if (open) "▴" else "▾", color = X.Muted, fontSize = 16.sp)
        }
        if (open) Column(Modifier.padding(bottom = 8.dp), content = content)
    }
}

/** Big bottom action in the selected (ice) glass. */
@Composable
internal fun XBigAction(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).height(56.dp)
            .then(if (enabled) Modifier.xGlass(XGlass.Selected, 28.dp) else Modifier.xGlass(radius = 28.dp))
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = if (enabled) X.OnAccent else X.Muted, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 2, lineHeight = 18.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }
}

/** Filled accent action (dark text on ice blue), 48dp tall. */
@Composable
internal fun AccentButton(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier.defaultMinSize(minHeight = 48.dp).then(if (enabled) Modifier.xGlass(XGlass.Selected, 24.dp) else Modifier.clip(shape).background(X.Accent.copy(alpha = 0.35f)))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = X.OnAccent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, lineHeight = 18.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }
}

/** Outlined action, 48dp tall. */
@Composable
internal fun GhostButton(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier.defaultMinSize(minHeight = 48.dp).xGlass(radius = 24.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = if (enabled) X.Text else X.Muted, fontSize = 14.sp, maxLines = 2, lineHeight = 18.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }
}

/** Selectable chip (segmented choices); 40dp tall inside a 48dp row. */
@Composable
internal fun XChip(label: String, on: Boolean, modifier: Modifier = Modifier, role: Role = Role.Tab, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Text(
        label, color = if (on) X.OnAccent else X.Text, fontSize = 13.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1,
        modifier = modifier.then(if (on) Modifier.xGlass(XGlass.Selected, 20.dp) else Modifier.xGlass(radius = 20.dp))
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
        Text(text, color = X.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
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
