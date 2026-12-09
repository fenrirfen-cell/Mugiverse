package com.nuvio.app.mugi

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.mugi_parchment
import nuvio.composeapp.generated.resources.parchment_banner
import nuvio.composeapp.generated.resources.red_sailcloth
import nuvio.composeapp.generated.resources.surprise_rope
import org.jetbrains.compose.resources.painterResource

/** MugiVerse Search (Watch in red and navy, Ani-Drama in violet). */
object MugiScreenColors {
    // Voyage: gold, ivory, navy / purple. Modern: graphite surfaces and the world's accent.
    private val m get() = MugiAppStyle.modern
    val Gold get() = if (m) MugiModern.Border else Color(0xFFD4AF65)
    val BrightGold get() = if (m) (if (MugiAniMode.on.value) MugiMode.ANI_DRAMA.accent else MugiMode.WATCH.accent) else Color(0xFFFFD478)
    val DarkGold get() = if (m) MugiModern.Border else Color(0xFFA87832)
    val Ivory get() = if (m) MugiModern.Text else Color(0xFFF5E8D0)
    val Secondary get() = if (m) MugiModern.Muted else Color(0xFFBDAE98)
    val WatchBackground get() = if (m) MugiModern.Background else Color(0xFF06141E)
    val WatchSurface get() = if (m) MugiModern.Surface else Color(0xFF101D27)
    val Red get() = if (m) MugiMode.WATCH.accent else Color(0xFFAB2028)
    val DarkRed get() = if (m) MugiMode.WATCH.accent else Color(0xFF591219)
    val Purple get() = if (m) MugiMode.ANI_DRAMA.accent else Color(0xFF7732B5)
    val DarkPurple get() = if (m) MugiMode.ANI_DRAMA.accent else Color(0xFF3A1659)
    val AniBackground get() = if (m) MugiModern.Background else Color(0xFF21102F)
    val AniSurface get() = if (m) MugiModern.Surface else Color(0xFF1B1127)
}

/** True while Watch is in Ani-Drama mode (set by the main tabs), so shared screens pick violet. */
object MugiAniMode {
    val on = androidx.compose.runtime.mutableStateOf(false)
}

/** Violet version of the red sailcloth artwork for Ani-Drama (same picture, recoloured). */
private val AniSailcloth = androidx.compose.ui.graphics.ColorFilter.colorMatrix(
    androidx.compose.ui.graphics.ColorMatrix(
        floatArrayOf(
            0.55f, 0.20f, 0f, 0f, 0f,
            0.15f, 0.50f, 0f, 0f, 0f,
            0.85f, 0.10f, 0.35f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        ),
    ),
)

/** Navy (or violet) with the red (or violet) sailcloth artwork draped across the top right. */
@Composable
fun MugiSearchBackground(ani: Boolean, modifier: Modifier = Modifier, sail: Boolean = true, gradientHeightPx: Float? = null) {
    if (MugiAppStyle.modern) { Box(modifier.fillMaxSize().background(MugiModern.Background)); return }
    val c = MugiScreenColors
    val top = if (ani) c.AniBackground else Color(0xFF0B1E2C)
    val mid = if (ani) Color(0xFF150B1F) else c.WatchBackground
    // always spread over the whole screen height: the sticky header and the page behind it then
    // show the same colour at every height (no hard line under the header)
    Box(
        modifier
            .fillMaxSize()
            .drawBehind { drawRect(Brush.verticalGradient(listOf(top, mid, Color(0xFF03090E)), startY = 0f, endY = gradientHeightPx ?: size.height)) },
    ) {
        if (sail && MugiMotion.showDecorations()) Image(
            painterResource(Res.drawable.red_sailcloth),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            colorFilter = if (ani) AniSailcloth else null,
            alpha = 0.9f,
            // a small corner accent behind the header (never over the title or the search field)
            modifier = Modifier.align(Alignment.TopEnd).width(135.dp).height(100.dp),
        )
    }
}

/** "Search" in gold serif. */
@Composable
fun MugiSearchTitle(title: String, modifier: Modifier = Modifier) {
    Text(
        title,
        color = if (MugiAppStyle.modern) MugiModern.Text else Color(0xFFF2D592),
        fontFamily = MugiCinzel,
        fontWeight = FontWeight.Bold,
        fontSize = if (MugiAppStyle.modern) 28.sp else 30.sp,
        maxLines = 1,
        modifier = modifier,
    )
}

/** Red (or violet) search field with a gold edge. */
@Composable
fun MugiSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    ani: Boolean,
    modifier: Modifier = Modifier,
    fieldModifier: Modifier = Modifier,
) {
    val c = MugiScreenColors
    val shape = RoundedCornerShape(if (MugiAppStyle.modern) 18.dp else 24.dp)
    Row(
        modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(shape)
            .then(
                if (MugiAppStyle.modern) {
                    // Modern: frosted-glass search panel (the shared Frost material, clear rim)
                    Modifier.mugiFrostPanel(shape)
                } else {
                    Modifier.background(Brush.verticalGradient(if (ani) listOf(Color(0xFF4A1D70), c.DarkPurple) else listOf(Color(0xFF6E1820), c.DarkRed)))
                        .border(1.5.dp, c.Gold, shape)
                },
            )
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Search, contentDescription = null, tint = if (MugiAppStyle.modern) MugiModern.Text else c.Gold, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(12.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text(placeholder, color = c.Secondary, fontFamily = if (MugiAppStyle.modern) null else MugiPlayfair, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(color = c.Ivory, fontSize = 17.sp, textDirection = TextDirection.Content),
                cursorBrush = SolidColor(c.BrightGold),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = fieldModifier.fillMaxWidth(),
            )
        }
        if (query.isNotEmpty()) {
            Box(
                Modifier.size(48.dp).clip(CircleShape).clickable(onClickLabel = "Clear search") { onQueryChange("") },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Clear search", tint = c.Gold)
            }
        }
    }
}

/** "Discover" written on the parchment, with a rope running behind it. */
@Composable
fun MugiDiscoverBanner(title: String, modifier: Modifier = Modifier) {
    if (MugiAppStyle.modern) {
        // Modern: a plain section heading
        Text(title, color = MugiModern.Text, fontWeight = FontWeight.Bold, fontSize = 20.sp, maxLines = 1, modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp))
        return
    }
    val rope = org.jetbrains.compose.resources.imageResource(Res.drawable.surprise_rope)
    Box(modifier.fillMaxWidth().height(46.dp), contentAlignment = Alignment.Center) {
        // the supplied twisted rope, its twist repeated across (never stretched)
        Box(
            Modifier
                .fillMaxWidth()
                .height(10.dp)
                .drawBehind {
                    val tileW = rope.width * (size.height / rope.height)
                    var x = 0f
                    while (x < size.width) {
                        drawImage(
                            rope,
                            dstOffset = androidx.compose.ui.unit.IntOffset(x.toInt(), 0),
                            dstSize = androidx.compose.ui.unit.IntSize(kotlin.math.ceil(tileW).toInt() + 1, size.height.toInt()),
                        )
                        x += tileW
                    }
                },
        )
        // 25 % smaller parchment than before
        Box(Modifier.widthIn(min = 165.dp).height(40.dp), contentAlignment = Alignment.Center) {
            Image(
                painterResource(Res.drawable.parchment_banner),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.matchParentSize(),
            )
            Text(
                title,
                color = Color(0xFF38200F),
                fontFamily = MugiPlayfair,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 26.dp),
            )
        }
    }
}

/** Movies | TV Shows (or the Ani-Drama types): one gold-edged capsule, the picked part filled. */
@Composable
fun MugiSegmentedSelector(
    options: List<String>,
    selectedIndex: Int,
    selectedColor: Color,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    surface: Color = MugiScreenColors.WatchSurface,
) {
    val shape = RoundedCornerShape(24.dp)
    val modern = MugiAppStyle.modern
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .height(if (modern) 48.dp else 44.dp)
            .then(
                // Modern: smoked-glass control; the picked option is an inset ice pill with dark text
                if (modern) Modifier.mugiGlassPanel(RoundedCornerShape(16.dp)).padding(3.dp)
                else Modifier.clip(shape).background(surface).border(1.dp, MugiScreenColors.Gold, shape),
            ),
    ) {
        options.forEachIndexed { i, label ->
            val selected = i == selectedIndex
            val a by animateFloatAsState(if (selected) 1f else 0f, tween(if (MugiMotion.reduceMotion()) 0 else 200), label = "mugiSeg")
            val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .then(if (modern) Modifier.clip(RoundedCornerShape(13.dp)) else Modifier)
                    .drawBehind {
                        if (a > 0f) {
                            if (modern) drawRect(selectedColor, alpha = a)
                            else drawRect(Brush.verticalGradient(listOf(selectedColor, selectedColor.copy(alpha = 0.75f))), alpha = a)
                        }
                    }
                    .selectable(selected = selected, role = Role.Tab, onClick = { MugiMotion.tap(haptic); onSelected(i) }),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, color = if (modern && selected) mugiOnFill(selectedColor) else if (modern) MugiModern.Text else MugiScreenColors.Ivory, fontFamily = if (modern) null else MugiPlayfair, fontWeight = FontWeight.SemiBold, fontSize = if (options.size >= 4) 13.sp else 16.sp, maxLines = 1)
            }
        }
    }
}

/** "Cinemeta • Movies" in gold italic serif with a thin line. */
@Composable
fun MugiProviderLabel(text: String, modifier: Modifier = Modifier) {
    if (MugiAppStyle.modern) {
        Text(text, color = MugiModern.Muted, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier.fillMaxWidth())
        return
    }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text,
            color = MugiScreenColors.Gold,
            fontFamily = MugiPlayfair,
            fontStyle = FontStyle.Italic,
            fontWeight = FontWeight.SemiBold,
            fontSize = 17.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.width(12.dp))
        Box(Modifier.weight(1f).height(1.dp).background(Brush.horizontalGradient(listOf(MugiScreenColors.Gold.copy(alpha = 0.8f), Color.Transparent))))
    }
}
