// MugiVerse design kit (adapted to this app: package, back handler, compose resources).
package com.nuvio.app.mugi

import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.draw.shadow
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.sin

enum class MugiMode(val title: String, val description: String, private val voyageAccent: Color, private val modernAccent: Color) {
    // Modern: one accent everywhere (ice blue, #7DD3FC); Voyage keeps its world colours
    WATCH("Watch", "Movies & TV", Color(0xFFB82430), Color(0xFFC9A7FF)),
    ANI_DRAMA("Ani-Drama", "Anime & drama", Color(0xFF903BDD), Color(0xFFC9A7FF)),
    READ("Read", "Manga & novels", Color(0xFFCBA34F), Color(0xFFC9A7FF));

    /** This world's accent in the app style in use (Modern or Voyage). */
    val accent: Color get() = if (MugiAppStyle.modern) modernAccent else voyageAccent
}

/** Modern (clean, flat, sans-serif) or Voyage (the pirate artwork). */
enum class AppStyle(val title: String) { MODERN("Modern"), VOYAGE("Voyage") }

/**
 * The app-wide style, independent of the world you're in. Changing it only changes how things
 * look: data, progress, sources, sign-ins and settings stay as they are.
 */
object MugiAppStyle {
    private val state = mutableStateOf(AppStyle.MODERN)
    private var persist: ((AppStyle) -> Unit)? = null

    /** Read in composition: screens redraw when the style changes. */
    val style: AppStyle get() = state.value
    val modern: Boolean get() = state.value == AppStyle.MODERN

    /**
     * Owner (Dec 8): Modern is the only active theme until it's approved. Voyage stays in the code and in
     * the selector (locked, "Coming soon") but can't be turned on from anywhere. Someone who had Voyage runs
     * on Modern; their saved choice is left untouched, so nothing of theirs is lost when Voyage returns.
     * One switch to reopen it: set this to false.
     */
    var voyageLocked: Boolean = true

    fun install(style: AppStyle, persist: (AppStyle) -> Unit) {
        this.persist = persist
        state.value = if (voyageLocked && style == AppStyle.VOYAGE) AppStyle.MODERN else style
    }

    fun set(style: AppStyle) {
        if (voyageLocked && style == AppStyle.VOYAGE) return
        if (state.value == style) return
        state.value = style
        persist?.invoke(style)
    }
}

/** Modern's shared colours (graphite surfaces; each world adds its accent). */
object MugiModern {
    // owner Dec 18: Amethyst (was graphite)
    val Background = Color(0xFF0F0A1A)
    val Surface = Color(0xFF1C1430)
    val SurfaceHigh = Color(0xFF2A1E44)
    val Border = Color(0xFF3E2C60)
    val Text = Color(0xFFF5F7FA)
    val Muted = Color(0xFFB9BEC9)
}

/**
 * Owner Dec 18 (Amethyst): the Cinema page — deep purple base with a violet light on the left and a soft lavender
 * light on the right (the Library keeps its own navy).
 */
fun Modifier.mugiAmethystPage(): Modifier = this.then(Modifier.drawBehind { amethyst(size) })

/**
 * The page behind anything: a whole page, or a strip that covers what scrolls under it (sticky headings). A strip draws
 * the part of the page it sits on, so it can't be told apart from the page (owner, Dec 27: solid strips and pages looked
 * like black bars). Outside the Modern look it's the plain [fallback] color, as before.
 */
@Composable
fun Modifier.mugiPage(fallback: Color): Modifier {
    if (!mugiModern()) return this.background(fallback)
    val window = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize
    val at = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    return this
        .onGloballyPositioned { at.value = it.positionInWindow() }
        .drawBehind {
            val page = androidx.compose.ui.geometry.Size(maxOf(window.width.toFloat(), size.width), maxOf(window.height.toFloat(), size.height))
            clipRect { translate(-at.value.x, -at.value.y) { amethyst(page) } }
        }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.amethyst(size: androidx.compose.ui.geometry.Size) {
    drawRect(MugiModern.Background, size = size)
    fun glow(x: Float, y: Float, r: Float, c: Color, a: Float) {
        val p = androidx.compose.ui.geometry.Offset(size.width * x, size.height * y)
        val radius = size.width * r
        drawCircle(androidx.compose.ui.graphics.Brush.radialGradient(listOf(c.copy(alpha = a), Color.Transparent), p, radius), radius, p)
    }
    glow(-0.05f, 0.25f, 0.9f, Color(0xFF9B6BFF), 0.22f)
    glow(1.05f, 0.65f, 0.95f, Color(0xFFDCAAFF), 0.12f)
    glow(0.4f, 1.0f, 0.8f, Color(0xFF9B6BFF), 0.10f)
}

/** The MugiVerse shell in its Modern style. */
@Composable
fun mugiModern(): Boolean = mugiOn() && MugiAppStyle.modern

/** The MugiVerse shell in its Voyage (pirate artwork) style. */
@Composable
fun mugiVoyage(): Boolean = mugiOn() && !MugiAppStyle.modern

/**
 * One set of colours per mode, shared by every MugiVerse screen (Home, Search, My List, Settings,
 * Surprise Me, Calendar, Alerts, Captain's Log, Voyage Recap and dialogs). The illustrated
 * backgrounds stay; these are the fallbacks and component colours.
 */
@Immutable
data class MugiModePalette(
    val accent: Color,
    val background: Color,
    val surface: Color,
    val gold: Color = Color(0xFFD9B66F),
    val text: Color = Color(0xFFF2E6CE),
) {
    /** A deeper and a lighter accent for gradients (buttons, progress, selected chips). */
    val accentDark: Color get() = androidx.compose.ui.graphics.lerp(accent, Color.Black, 0.35f)
    val accentLight: Color get() = androidx.compose.ui.graphics.lerp(accent, Color.White, 0.18f)
}

fun paletteFor(mode: MugiMode): MugiModePalette = if (MugiAppStyle.modern) {
    MugiModePalette(accent = mode.accent, background = MugiModern.Background, surface = MugiModern.Surface, gold = mode.accent, text = MugiModern.Text)
} else when (mode) {
    MugiMode.WATCH -> MugiModePalette(accent = Color(0xFFB82430), background = Color(0xFF071A25), surface = Color(0xFF102430))
    MugiMode.ANI_DRAMA -> MugiModePalette(accent = Color(0xFF903BDD), background = Color(0xFF150B26), surface = Color(0xFF241433))
    MugiMode.READ -> MugiModePalette(accent = Color(0xFFCBA34F), background = Color(0xFF1A100B), surface = Color(0xFF302016))
}

/** The current mode (set once where the tabs are drawn); read it with [mugiPalette]. */
val LocalMugiMode = androidx.compose.runtime.staticCompositionLocalOf { MugiMode.WATCH }

/** The palette of the mode on screen. Outside the tabs (dialogs) it follows the last mode shown. */
@androidx.compose.runtime.Composable
fun mugiPalette(): MugiModePalette = paletteFor(currentMugiMode())

/** The mode on screen: the provided one, or Ani-Drama when that mode is showing elsewhere. */
@androidx.compose.runtime.Composable
fun currentMugiMode(): MugiMode {
    val local = LocalMugiMode.current
    return if (local == MugiMode.WATCH && MugiAniMode.on.value) MugiMode.ANI_DRAMA else local
}

enum class WatchKind(val label: String) { MOVIES("Movies"), TV_SHOWS("TV Shows") }

object MugiPalette {
    val Navy = Color(0xFF071720)
    val PurpleNavy = Color(0xFF130D21)
    val Wood = Color(0xFF28170F)
    val Gold get() = if (MugiAppStyle.modern) MugiModern.Border else Color(0xFFC9954D)
    val Ivory get() = if (MugiAppStyle.modern) MugiModern.Text else Color(0xFFF4E3C1)
    val Muted get() = if (MugiAppStyle.modern) MugiModern.Muted else Color(0xFFB9B3A8)
    fun background(mode: MugiMode) = paletteFor(mode).background
}

@Immutable
data class MugiArt(
    val logo: Painter,
    val compass: Painter,
    val watch: Painter,
    val aniDrama: Painter,
    val read: Painter,
    val parchment: Painter,
    val ropeFrame: Painter,
    val readingFrame: Painter,
    val libraryCabin: Painter,
    val shelfRow: Painter
) {
    fun mode(mode: MugiMode): Painter = when (mode) {
        MugiMode.WATCH -> watch
        MugiMode.ANI_DRAMA -> aniDrama
        MugiMode.READ -> read
    }
}

/** Use a shared root content slot, NOT a separate mock app; caller owns navigation state. */
@Composable
fun MugiModeShell(
    mode: MugiMode,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onModeChange: (MugiMode) -> Unit,
    art: MugiArt,
    modifier: Modifier = Modifier,
    // Existing navigation receives compass tap callback. Keep original tabs and routes.
    navigation: @Composable (menuExpanded: Boolean, onCompassClick: () -> Unit) -> Unit,
    extras: List<MugiMenuAction> = emptyList(),
    content: @Composable () -> Unit
) {
    com.nuvio.app.core.ui.PlatformBackHandler(enabled = expanded) { onExpandedChange(false) }
    val reveal = remember { Animatable(0f) }
    // pulses along the lines, only while the menu is open
    val flow = remember { Animatable(0f) }
    LaunchedEffect(expanded) {
        // a few pulses when the menu opens, then still (no endless animation)
        if (expanded) repeat(2) {
            flow.snapTo(0f)
            flow.animateTo(1f, tween(1700, easing = androidx.compose.animation.core.LinearEasing))
        }
    }
    LaunchedEffect(expanded) {
        reveal.animateTo(if (expanded) 1f else 0f, tween(if (expanded) 320 else 190, easing = FastOutSlowInEasing))
    }
    Box(modifier.fillMaxSize()) {
        content()
        if (expanded || reveal.value > 0.001f) {
            Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = .64f * reveal.value))
                .clickable(enabled = expanded, onClickLabel = "Close mode selector") { onExpandedChange(false) })
            // Align to the navigation compass. Root should handle system insets once.
            BoxWithConstraints(Modifier.align(Alignment.BottomCenter).padding(bottom = 49.dp)
                .fillMaxWidth().height(282.dp)) {
                val menuWidth = minOf(maxWidth, 520.dp)
                val badgeSize = if (menuWidth < 360.dp) 60.dp else 72.dp
                val cardWidth = minOf(120.dp, menuWidth * .25f)
                val targets = listOf(MugiMode.WATCH to .23f, MugiMode.ANI_DRAMA to .50f, MugiMode.READ to .77f)
                val topOffsets = listOf(97.dp, 18.dp, 97.dp)
                Box(Modifier.align(Alignment.BottomCenter).width(menuWidth).height(282.dp)) {
                    Canvas(Modifier.matchParentSize()) {
                        // Fenrir: every line starts at the compass centre and ends under its medallion,
                        // following it while the menu opens or closes, so they always stay connected.
                        val origin = Offset(size.width * .5f, size.height)
                        val p = reveal.value.coerceIn(0f,1f)
                        targets.forEachIndexed { index, item ->
                            val cx = size.width * .5f + (size.width * item.second - size.width * .5f) * p
                            val top = topOffsets[index] * p + 210.dp * (1 - p)
                            // into the symbol itself (the medallion is drawn over the line's end)
                            val end = Offset(cx, (top + (badgeSize + 8.dp) / 2).toPx())
                            val rise = origin.y - end.y
                            val p1 = Offset(origin.x + (end.x-origin.x)*.10f, origin.y - rise * .38f)
                            val p2 = Offset(end.x, end.y + rise * .32f)
                            val curve = Path().apply {
                                moveTo(origin.x, origin.y)
                                cubicTo(p1.x, p1.y, p2.x, p2.y, end.x, end.y)
                            }
                            val c = item.first.accent
                            drawPath(curve,c.copy(alpha=.10f*p),style=Stroke(9.dp.toPx()))
                            drawPath(curve,c.copy(alpha=.25f*p),style=Stroke(4.dp.toPx()))
                            drawPath(curve,c.copy(alpha=.9f*p),style=Stroke(1.3.dp.toPx()))
                            // light pulses running from the compass up into the symbol
                            for (j in 0 until 3) {
                                val tt = ((flow.value + j / 3f + index * .11f) % 1f)
                                val v = 1f - tt
                                val pt = Offset(
                                    v*v*v*origin.x+3*v*v*tt*p1.x+3*v*tt*tt*p2.x+tt*tt*tt*end.x,
                                    v*v*v*origin.y+3*v*v*tt*p1.y+3*v*tt*tt*p2.y+tt*tt*tt*end.y,
                                )
                                drawCircle(c.copy(alpha=.28f*p), 7.dp.toPx(), pt)
                                drawCircle(c.copy(alpha=.6f*p), 3.5.dp.toPx(), pt)
                                drawCircle(Color(0xFFFFF5E1).copy(alpha=p), 1.8.dp.toPx(), pt)
                            }
                        }
                    }
                    targets.forEachIndexed { index, item ->
                        val p = reveal.value.coerceIn(0f,1f)
                        val x = (menuWidth * item.second - cardWidth / 2) * p + (menuWidth / 2 - cardWidth / 2) * (1-p)
                        val y = topOffsets[index]*p + (210.dp)*(1-p)
                        if (p > .05f) {
                            Column(Modifier.offset(x=x,y=y).width(cardWidth)
                                .clickable(enabled=expanded,role=Role.Button,onClickLabel="Switch to ${item.first.title}") {
                                    onExpandedChange(false)
                                    if(item.first != mode) onModeChange(item.first)
                                },horizontalAlignment=Alignment.CenterHorizontally) {
                                Box(Modifier.size(badgeSize + 8.dp),contentAlignment=Alignment.Center) {
                                    Box(Modifier.matchParentSize().background(Brush.radialGradient(listOf(item.first.accent.copy(alpha=.65f*p),Color.Transparent)),CircleShape))
                                    Image(art.mode(item.first),contentDescription=null,modifier=Modifier.size(badgeSize))
                                }
                                ParchmentLabel(item.first.title,art.parchment,Modifier.width(cardWidth).height(25.dp),if(menuWidth<360.dp) 11 else 13)
                                Text(item.first.description,color=MugiPalette.Ivory,fontFamily=MugiPlayfair,fontSize=10.sp,
                                    maxLines=1,textAlign=TextAlign.Center)
                            }
                        }
                    }
                }
            }
        }
            // extra actions (Assistant) as gold-rimmed pills above the Ani-Drama medallion; the three-mode
            // animation underneath is unchanged
            if (extras.isNotEmpty() && (expanded || reveal.value > 0.001f)) {
                val p = reveal.value.coerceIn(0f,1f)
                Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 49.dp + 282.dp + 10.dp)
                    .graphicsLayer { alpha = p; translationY = (1f - p) * 24.dp.toPx() },
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    extras.forEach { action ->
                        val shape = RoundedCornerShape(50)
                        Row(Modifier.heightIn(min=44.dp).clip(shape).background(Color(0xF00E1822))
                            .border(1.dp, MugiPalette.Gold, shape)
                            .clickable(enabled = expanded, role = Role.Button, onClickLabel = action.label) {
                                onExpandedChange(false)
                                action.onClick()
                            }
                            .padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.Icon(action.icon, null, tint = MugiPalette.Gold, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(action.label, color = MugiPalette.Ivory, fontFamily = MugiPlayfair, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
                        }
                    }
                }
            }
        Box(Modifier.align(Alignment.BottomCenter)) { navigation(expanded) { onExpandedChange(!expanded) } }
    }
}

/** Render the existing nav destinations using their existing icons/actions; insert Compass as a slot. */
@Composable
fun MugiCompassButton(art: MugiArt, expanded: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.size(62.dp).clip(CircleShape).clickable(role=Role.Button,onClickLabel=if(expanded) "Close mode selector" else "Open mode selector",onClick=onClick), contentAlignment=Alignment.Center) {
        Image(art.compass,null,Modifier.fillMaxSize(),contentScale=ContentScale.Fit)
    }
}

@Composable
fun MugiNavSurface(modifier: Modifier = Modifier, color: Color = Color(0xF206141E), content: @Composable RowScope.() -> Unit) {
    Row(modifier.fillMaxWidth().padding(horizontal=14.dp,vertical=8.dp)
        .clip(RoundedCornerShape(34.dp)).background(color)
        .border(1.dp,MugiPalette.Gold,RoundedCornerShape(34.dp)).padding(horizontal=8.dp,vertical=3.dp),
        horizontalArrangement=Arrangement.SpaceEvenly,verticalAlignment=Alignment.CenterVertically,content=content)
}

/** Use actual page safe-area handling, not hard-coded camera dimensions. */
@Composable
fun MugiHeader(mode: MugiMode, art: MugiArt, modifier: Modifier = Modifier,
               actions: @Composable RowScope.() -> Unit) {
    Row(modifier.fillMaxWidth().statusBarsPadding().padding(horizontal=20.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically) {
        Column(Modifier.weight(1f),horizontalAlignment=Alignment.Start) {
            Image(art.logo,"MugiVerse",Modifier.widthIn(max=168.dp).height(48.dp),contentScale=ContentScale.Fit)
            Text(mode.title.uppercase(),color=MugiPalette.Ivory, fontFamily=MugiPlayfair,fontWeight=FontWeight.Bold,
                fontSize=11.sp,modifier=Modifier.padding(start=35.dp).clip(RoundedCornerShape(3.dp))
                    .background(mode.accent.copy(alpha=.83f)).padding(horizontal=14.dp,vertical=2.dp))
        }
        Row(verticalAlignment=Alignment.CenterVertically,content=actions)
    }
}

@Composable
fun WatchKindSelector(value: WatchKind,onChange:(WatchKind)->Unit,modifier:Modifier=Modifier,compact:Boolean=false) {
    // See-through pill so the art behind shows through. [compact] is the small one in the header.
    val shape=RoundedCornerShape(50)
    val modern = MugiAppStyle.modern
    val pill = @Composable { m: Modifier ->
        Row(m.clip(shape)
            .background(if (modern) MugiModern.Surface else MugiPalette.Navy.copy(alpha=if(compact) .7f else .8f))
            .border(1.dp, if (modern) Brush.verticalGradient(listOf(MugiModern.Border, MugiModern.Border)) else Brush.verticalGradient(listOf(Color(0xFFF6DA92),Color(0xFFB0812F))),shape)
            .padding(if(compact) 2.5.dp else 3.dp)) {
            WatchKind.values().forEach { kind ->
                val selected=kind==value
                Box(Modifier.weight(1f).fillMaxHeight().clip(shape)
                    .then(if(selected) Modifier.background(if (modern) Brush.verticalGradient(listOf(MugiMode.WATCH.accent, MugiMode.WATCH.accent)) else Brush.verticalGradient(listOf(Color(0xFFDE3038),Color(0xFF8B1019)))) else Modifier)
                    .clickable(role=Role.Tab,onClickLabel=kind.label){onChange(kind)},contentAlignment=Alignment.Center) {
                    Text(kind.label,color=if(selected) (if (com.nuvio.app.mugi.MugiAppStyle.modern) Color(0xFF1A0A33) else Color.White) else if (modern) MugiModern.Text else Color(0xFFF4E5C7),
                        fontFamily=if (modern) null else MugiPlayfair,fontWeight=FontWeight.Bold,
                        fontSize=if(compact) 12.sp else 19.sp,maxLines=1)
                }
            }
        }
    }
    if (compact) {
        // 48dp tall touch area around the 32dp pill
        Box(modifier.width(164.dp).heightIn(min=48.dp),contentAlignment=Alignment.Center) { pill(Modifier.fillMaxWidth().height(32.dp)) }
    } else {
        Box(modifier.fillMaxWidth(),contentAlignment=Alignment.Center) {
            // Modern: full-width toggle like the reference; Voyage: the centred capsule
            if (modern) pill(Modifier.padding(horizontal = 16.dp).widthIn(max = 600.dp).fillMaxWidth().height(44.dp))
            else pill(Modifier.widthIn(max=300.dp).fillMaxWidth(0.82f).height(44.dp))
        }
    }
}

@Composable
fun ParchmentLabel(text:String, art:Painter, modifier:Modifier=Modifier, textSize:Int=16) {
    Box(modifier,contentAlignment=Alignment.Center) {
        Image(art,null,Modifier.matchParentSize(),contentScale=ContentScale.FillBounds)
        Text(text,color=Color(0xFF2E180A),fontFamily=MugiPlayfair,fontWeight=FontWeight.Bold,
            fontSize=textSize.sp, maxLines=1,overflow=TextOverflow.Ellipsis, modifier=Modifier.padding(horizontal=8.dp))
    }
}

/** A miniature ship is positioned at the true playback progress; don't fake saved progress. */
@Composable
fun SailingProgress(progress:Float,accent:Color,modifier:Modifier=Modifier) {
    val v=progress.takeIf { it.isFinite() }?.coerceIn(0f,1f) ?: 0f
    Canvas(modifier.fillMaxWidth().height(23.dp)) {
        val inset=10.dp.toPx();val y=size.height*.72f;val w=(size.width-inset*2).coerceAtLeast(0f)
        val x=inset+w*v
        drawLine(Color(0xFF343944),Offset(inset,y),Offset(inset+w,y),strokeWidth=5.dp.toPx(),cap=androidx.compose.ui.graphics.StrokeCap.Round)
        drawLine(accent,Offset(inset,y),Offset(x,y),strokeWidth=5.dp.toPx(),cap=androidx.compose.ui.graphics.StrokeCap.Round)
        val d=1.dp.toPx();val gold=Color(0xFFFFD472)
        val sail=Path().apply {moveTo(x,y-18*d);lineTo(x-6*d,y-4*d);lineTo(x,y-4*d);close()}
        val sail2=Path().apply {moveTo(x+1*d,y-17*d);lineTo(x+7*d,y-5*d);lineTo(x+1*d,y-5*d);close()}
        val hull=Path().apply {moveTo(x-8*d,y-3*d);lineTo(x+8*d,y-3*d);lineTo(x+4*d,y+1*d);lineTo(x-4*d,y+1*d);close()}
        drawPath(sail,gold);drawPath(sail2,Color(0xFFE6A545));drawPath(hull,Color(0xFFC58634));drawLine(gold,Offset(x,y-18*d),Offset(x,y-2*d),strokeWidth=d)
    }
}

/** Put one rope frame on EACH list item, not a frame around an entire LazyRow. */
@Composable
fun RopeResumeCard(art:MugiArt, modifier:Modifier=Modifier, content:@Composable RowScope.()->Unit) {
    Box(modifier.heightIn(min=112.dp)) {
        Box(Modifier.matchParentSize().padding(6.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xEE0A1018)))
        Image(art.ropeFrame,null,Modifier.matchParentSize(),contentScale=ContentScale.FillBounds)
        Row(Modifier.fillMaxWidth().padding(14.dp),verticalAlignment=Alignment.CenterVertically,content=content)
    }
}

/** Slot-in decorated panel: keep current book renderer, opening animation and reader callback. */
@Composable
fun CaptainReadingPanel(art:MugiArt,modifier:Modifier=Modifier,content:@Composable RowScope.()->Unit) {
    Box(modifier.fillMaxWidth().heightIn(min=190.dp)) {
        Box(Modifier.matchParentSize().padding(16.dp).background(Color(0xCC28170F),RoundedCornerShape(10.dp)))
        Image(art.readingFrame,null,Modifier.matchParentSize(),contentScale=ContentScale.FillBounds)
        ParchmentLabel("Continue Reading",art.parchment,Modifier.align(Alignment.TopCenter).padding(top=25.dp).width(165.dp).height(28.dp),14)
        Row(Modifier.fillMaxWidth().padding(start=29.dp,end=29.dp,top=58.dp,bottom=28.dp),verticalAlignment=Alignment.CenterVertically,content=content)
    }
}

/** Repeat this row using real books; do not stretch a single static screenshot. */
@Composable
fun CaptainShelfRow(art:MugiArt,modifier:Modifier=Modifier,content:@Composable RowScope.()->Unit) {
    Box(modifier.fillMaxWidth().height(176.dp)) {
        Image(art.shelfRow,null,Modifier.matchParentSize(),contentScale=ContentScale.FillBounds)
        Row(Modifier.fillMaxSize().padding(start=15.dp,end=15.dp,bottom=23.dp,top=8.dp),
            verticalAlignment=Alignment.Bottom,horizontalArrangement=Arrangement.spacedBy(10.dp),content=content)
    }
}

/** Native version of approved Three Tides. Parent runs this once after Android system splash. */
@Composable
fun ThreeTidesIntro(logo:Painter,onFinished:()->Unit,modifier:Modifier=Modifier,reduceMotion:Boolean=false) {
    val time=remember { Animatable(0f) };val done by rememberUpdatedState(onFinished)
    LaunchedEffect(reduceMotion) {
        if(reduceMotion) { time.snapTo(3.33f);done() }
        else { time.animateTo(3.33f,tween(3330,easing=androidx.compose.animation.core.LinearEasing));done() }
    }
    fun smooth(v:Float):Float { val x=v.coerceIn(0f,1f);return x*x*(3f-2f*x) }
    val u=smooth((time.value-.94f)/.66f)
    Box(modifier.fillMaxSize().background(Color(0xFF090F17)),contentAlignment=Alignment.Center) {
        BoxWithConstraints(Modifier.fillMaxWidth().heightIn(max=600.dp).aspectRatio(720f/1140f)) {
            Canvas(Modifier.matchParentSize()) {
                val c=Offset(size.width*.5f,size.height*.489f)
                val paths=listOf(listOf(Offset(-.125f,.69f),Offset(.174f,.64f),Offset(.319f,.28f)),
                    listOf(Offset(1.12f,.28f),Offset(.90f,.31f),Offset(.64f,.72f)),
                    listOf(Offset(.46f,.114f),Offset(.63f,.267f),Offset(.146f,.509f)))
                val colors=listOf(MugiMode.WATCH.accent,MugiMode.ANI_DRAMA.accent,MugiMode.READ.accent)
                fun cubic(p:List<Offset>,t:Float):Offset {val v=1-t;val a=Offset(p[0].x*size.width,p[0].y*size.height);val b=Offset(p[1].x*size.width,p[1].y*size.height);val d=Offset(p[2].x*size.width,p[2].y*size.height);return a*(v*v*v)+b*(3*v*v*t)+d*(3*v*t*t)+c*(t*t*t)}
                paths.forEachIndexed { index,path ->
                    val p=((time.value-index*.075f)/.79f).coerceIn(0f,1f)
                    if(p>0f&&p<1f){ val start=(p-.38f).coerceAtLeast(0f);var prev=cubic(path,start)
                        for(step in 1..50){val fraction=step/50f;val next=cubic(path,start+(p-start)*fraction);val width=(if(index==2) 18f else 15f)*sin(PI*fraction).toFloat().coerceAtLeast(.02f)*size.width/720f
                            drawLine(colors[index],prev,next,width,cap=androidx.compose.ui.graphics.StrokeCap.Round);drawLine(Color.White.copy(alpha=.20f),prev,next,width*.12f);prev=next}
                    }
                }
                val q=smooth((time.value-.67f)/.35f);val fade=1-smooth((time.value-1.05f)/.36f)
                if(q>0f&&fade>0f){val r=size.width*.21f*q;val w=size.width*.018f*q
                    listOf(Offset(0f,-1f),Offset(1f,0f),Offset(0f,1f),Offset(-1f,0f)).forEach { unit ->
                        val normal=Offset(-unit.y,unit.x);val star=Path().apply {moveTo(c.x+unit.x*r,c.y+unit.y*r);lineTo(c.x+normal.x*w,c.y+normal.y*w);lineTo(c.x-unit.x*r*.09f,c.y-unit.y*r*.09f);lineTo(c.x-normal.x*w,c.y-normal.y*w);close()};drawPath(star,MugiPalette.Ivory.copy(alpha=fade)) }
                }
            }
            val logoWidth = maxWidth * .86f
            Box(Modifier.align(Alignment.Center).fillMaxWidth(.86f).height(110.dp).clipToBounds()) {
                // Center-out wipe; clip descendants without changing logo aspect ratio.
                Box(Modifier.align(Alignment.Center).fillMaxWidth(u).fillMaxHeight().clipToBounds()) {
                    Image(logo,"MugiVerse",Modifier.requiredWidth(logoWidth).fillMaxHeight().align(Alignment.Center),contentScale=ContentScale.Fit)
                }
            }
        }
    }
}

/** Readable text on a filled colour: dark ink on light fills (ice blue, gold), white on dark ones. */
fun mugiOnFill(fill: Color): Color = if (fill.luminance() > 0.45f) Color(0xFF1A0A33) else Color.White

/**
 * MugiVerse Modern Liquid Glass — ONE material for Cinema and Library.
 * The Library (tsundoku, a separate Gradle build that cannot import this module) carries a mirror,
 * `MugiReadGlass` in MugiReadClearWater.kt, with exactly these values; `.github/scripts/glass_parity.py`
 * fails the build if the two ever differ. Change both together.
 *
 * Three treatments (handoff "Visual design system"):
 *  1. smoked glass  — panels, menus, sheets, headers, filters, islands: [panel], [Smoke], [Edge]
 *  2. cover edge    — opaque art with a clear protective rim: [coverEdge]
 *  3. adaptive glass — cards over their own cached artwork: [Tint] over a blurred, downsampled image
 * Static brushes; the only blur is one image per visible card, never per grid item.
 */
/** Smoked glass on any shape: body with reflection + clear rim. */
fun androidx.compose.ui.Modifier.mugiGlassPanel(shape: androidx.compose.ui.graphics.Shape): androidx.compose.ui.Modifier =
    this.clip(shape).background(MugiGlass.Smoke).border(1.dp, MugiGlass.Edge, shape)

/** Frosted glass (Continue cards, featured discovery panels): lighter body, soft top light, same clear rim. */
fun androidx.compose.ui.Modifier.mugiFrostPanel(shape: androidx.compose.ui.graphics.Shape): androidx.compose.ui.Modifier =
    this.clip(shape).background(MugiGlass.Frost).background(MugiGlass.FrostSheen).border(1.dp, MugiGlass.Edge, shape)

/** Clear protective edge drawn over opaque artwork (no blur, no allocation per frame). */
fun androidx.compose.ui.Modifier.mugiCoverEdge(radius: androidx.compose.ui.unit.Dp): androidx.compose.ui.Modifier =
    this.drawWithContent {
        drawContent()
        val r = androidx.compose.ui.geometry.CornerRadius(radius.toPx())
        val w = 1.dp.toPx()
        drawRoundRect(MugiGlass.PosterEdge, topLeft = androidx.compose.ui.geometry.Offset(w / 2, w / 2), size = androidx.compose.ui.geometry.Size(size.width - w, size.height - w), cornerRadius = r, style = androidx.compose.ui.graphics.drawscope.Stroke(w))
        // a thin inner light along the top only
        drawLine(Color(0x26FFFFFF), androidx.compose.ui.geometry.Offset(radius.toPx(), w * 2), androidx.compose.ui.geometry.Offset(size.width - radius.toPx(), w * 2), strokeWidth = w)
    }


/** True where Compose blur renders (Android 12+, iOS); the Android app sets it at start. */
var mugiBlurSupported: Boolean = true

object MugiGlass {
    // GLASS-TOKENS-BEGIN (same token names as tsundoku MugiReadGlass; owner Dec 18: Cinema is amethyst, the Library navy)
    /** Body with its reflection: a lit top fading into deep smoke; ~95–97 % opaque so text never fights art. */
    val Smoke: androidx.compose.ui.graphics.Brush = androidx.compose.ui.graphics.Brush.verticalGradient(
        0f to Color(0xF23A2A5A), 0.38f to Color(0xF5261C40), 1f to Color(0xF81A1430),
    )
    /** Edge: a clear rim, brightest along the top, never neon. */
    val Edge: androidx.compose.ui.graphics.Brush = androidx.compose.ui.graphics.Brush.verticalGradient(
        0f to Color(0x6BFFFFFF), 0.4f to Color(0x26FFFFFF), 1f to Color(0x17FFFFFF),
    )
    /** Island body: the same glass, a touch denser so labels stay clear over bright art. */
    val Island: androidx.compose.ui.graphics.Brush = androidx.compose.ui.graphics.Brush.verticalGradient(
        0f to Color(0xF73C2C5C), 0.4f to Color(0xFA261C40), 1f to Color(0xFC160F28),
    )
    /** Mode capsule: its own lighter glass and a brighter rim, so it reads against the island. */
    val CapsuleBody: androidx.compose.ui.graphics.Brush = androidx.compose.ui.graphics.Brush.verticalGradient(
        0f to Color(0xFF4E3C70), 0.5f to Color(0xFF31244E), 1f to Color(0xFF221A38),
    )
    val CapsuleRim: androidx.compose.ui.graphics.Brush = androidx.compose.ui.graphics.Brush.verticalGradient(
        0f to Color(0x8CFFFFFF), 1f to Color(0x33FFFFFF),
    )
    /** Clear protective rim on posters and covers. */
    val PosterEdge: androidx.compose.ui.graphics.Brush = androidx.compose.ui.graphics.Brush.verticalGradient(
        0f to Color(0x80FFFFFF), 0.5f to Color(0x29FFFFFF), 1f to Color(0x47FFFFFF),
    )
    /** Solid-colour slots (Material menus, sheets, dialogs): the glass body's average. */
    val Panel = Color(0xFA221836)
    /** Adaptive glass tint over blurred artwork: lets the art's colour through, keeps text crisp. */
    val Tint: androidx.compose.ui.graphics.Brush = androidx.compose.ui.graphics.Brush.horizontalGradient(
        0f to Color(0x73140E22), 0.55f to Color(0x9E140E22), 1f to Color(0xB3140E22),
    )
    /** Matching fallback where blur is unavailable (before Android 12): a little denser. */
    val TintNoBlur: androidx.compose.ui.graphics.Brush = androidx.compose.ui.graphics.Brush.horizontalGradient(
        0f to Color(0x99140E22), 0.55f to Color(0xB8140E22), 1f to Color(0xC7140E22),
    )
    /** Even tint for cards whose text runs across the art (Atlas franchise cards). */
    val TintEven: androidx.compose.ui.graphics.Brush = androidx.compose.ui.graphics.Brush.verticalGradient(
        0f to Color(0x9E140E22), 1f to Color(0xB8140E22),
    )
    val TintEvenNoBlur: androidx.compose.ui.graphics.Brush = androidx.compose.ui.graphics.Brush.verticalGradient(
        0f to Color(0xB8140E22), 1f to Color(0xCC140E22),
    )
    /** Clear glass cover (owner's glass-cover reference): diagonal rim, inner rim and corner glint stops. */
    val CoverRim = arrayOf(
        0f to Color(0x9EFFFFFF), 0.24f to Color(0x4DC9A7FF), 0.55f to Color(0x29FFFFFF), 0.83f to Color(0x61000000), 1f to Color(0x5CFFFFFF),
    )
    val CoverInner = arrayOf(
        0f to Color(0x33FFFFFF), 0.5f to Color(0x00FFFFFF), 1f to Color(0x42000000),
    )
    val CoverGlint = arrayOf(
        0f to Color(0x24FFFFFF), 1f to Color(0x00FFFFFF),
    )
    /** Frosted glass (Continue cards, featured discovery): lighter and a little clearer than smoke, no blur. */
    val Frost: androidx.compose.ui.graphics.Brush = androidx.compose.ui.graphics.Brush.verticalGradient(
        0f to Color(0xD9433460), 0.45f to Color(0xE02C2246), 1f to Color(0xEB1E1630),
    )
    /** Frost's soft top light (drawn over the body). */
    val FrostSheen: androidx.compose.ui.graphics.Brush = androidx.compose.ui.graphics.Brush.verticalGradient(
        0f to Color(0x1FFFFFFF), 0.35f to Color(0x00FFFFFF),
    )
    /** Island glass (premium smoked): a fully opaque deep body, so nothing behind can show through. */
    val IslandBody: Brush = Brush.verticalGradient(
        0f to Color(0xFF241A3C), 0.45f to Color(0xFF1B1430), 1f to Color(0xFF130E22),
    )
    /** Island top reflection: a soft sheen over the upper part (drawn over the body). */
    val IslandSheen: Brush = Brush.verticalGradient(
        0f to Color(0x17FFFFFF), 0.42f to Color(0x04FFFFFF), 0.55f to Color(0x00FFFFFF),
    )
    /** Island inner shade: the lower part darkens, for thickness. */
    val IslandShade: Brush = Brush.verticalGradient(
        0.55f to Color(0x00000000), 1f to Color(0x59000000),
    )
    /** Island reflective edge: brightest at the top-left, a cool ice turn, dim along the bottom (diagonal). */
    val IslandRim = arrayOf(
        0f to Color(0x8CFFFFFF), 0.22f to Color(0x40C9A7FF), 0.5f to Color(0x1FFFFFFF), 0.8f to Color(0x0FFFFFFF), 1f to Color(0x33FFFFFF),
    )
    /** Island inner rim (inset): a dark line along the bottom for a dimensional edge. */
    val IslandInnerRim: Brush = Brush.verticalGradient(
        0f to Color(0x14FFFFFF), 0.5f to Color(0x00000000), 1f to Color(0x66000000),
    )
    /** Restrained ice light around the compass well (top centre). */
    val IslandLensGlow = arrayOf(
        0f to Color(0x2EC9A7FF), 0.6f to Color(0x0DC9A7FF), 1f to Color(0x00C9A7FF),
    )
    /** Floating shadow colour under the island. */
    val IslandShadow = Color(0xFF000000)
    // GLASS-TOKENS-END

    /**
     * Adaptive glass backdrop: the card's own cached artwork, requested tiny (so it is already soft),
     * blurred where the platform supports it, then the tint. Put inside a Box, before the content.
     */
    @androidx.compose.runtime.Composable
    fun ArtBackdrop(model: Any?, modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier, even: Boolean = false) {
        if (model != null) {
            val ctx = coil3.compose.LocalPlatformContext.current
            val req = androidx.compose.runtime.remember(model) {
                coil3.request.ImageRequest.Builder(ctx).data(model).size(64, 96).build()
            }
            coil3.compose.AsyncImage(
                model = req, contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = modifier.blur(28.dp, androidx.compose.ui.draw.BlurredEdgeTreatment.Rectangle),
            )
        }
        androidx.compose.foundation.layout.Box(modifier.background(if (even) { if (mugiBlurSupported) TintEven else TintEvenNoBlur } else if (mugiBlurSupported) Tint else TintNoBlur))
    }

    /**
     * The mode indicator under the compass: a small smoked-glass capsule (≈50 × 12 dp) with two
     * rounded bars; [lit] 0 = Cinema (left lit), 1 = Library (right lit), in between while switching.
     * Decorative for TalkBack (the island has its own "Switch to …" action); it states the mode.
     */
    @androidx.compose.runtime.Composable
    fun ModeCapsule(lit: Float, libraryLabel: Boolean) {
        val shown by androidx.compose.animation.core.animateFloatAsState(
            lit, androidx.compose.animation.core.tween(240, easing = androidx.compose.animation.core.FastOutSlowInEasing), label = "modeCapsule",
        )
        val ice = Color(0xFFC9A7FF)
        val off = Color(0xFF4A505C)
        val shape = androidx.compose.foundation.shape.RoundedCornerShape(50)
        androidx.compose.foundation.layout.Box(
            androidx.compose.ui.Modifier
                .size(width = 50.dp, height = 12.dp)
                .clip(shape)
                // a lighter glass than the island so the enclosure reads as its own piece
                .background(CapsuleBody)
                .border(1.dp, CapsuleRim, shape)
                .semantics { contentDescription = if (libraryLabel) "Mode: Library" else "Mode: Cinema" },
            contentAlignment = androidx.compose.ui.Alignment.Center,
        ) {
            androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(3.dp)) {
                // each light blends charcoal → ice blue with the light's position; a soft glow when lit
                listOf(1f - shown, shown).forEach { a ->
                    val t = a.coerceIn(0f, 1f)
                    androidx.compose.foundation.layout.Box(
                        androidx.compose.ui.Modifier.size(width = 18.dp, height = 5.dp)
                            .drawBehind {
                                if (t > 0.02f) drawRoundRect(ice.copy(alpha = 0.28f * t), topLeft = androidx.compose.ui.geometry.Offset(-2.dp.toPx(), -1.5f.dp.toPx()), size = androidx.compose.ui.geometry.Size(size.width + 4.dp.toPx(), size.height + 3.dp.toPx()), cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height))
                            }
                            .clip(shape)
                            .background(androidx.compose.ui.graphics.lerp(off, ice, t)),
                    )
                }
            }
        }
    }
}

/**
 * Modern clear glass cover — adapted from the owner's ModernGlassCover.kt reference: a diagonal clear rim,
 * a faint inner rim for depth and a short corner glint, drawn over the artwork only (badges and progress
 * sit on top, outside this layer). Cached geometry and brushes; no blur, no extra image work. The colour
 * stops are shared tokens (MugiGlass.CoverRim / CoverInner / CoverGlint), identical in Cinema and Library.
 */
fun androidx.compose.ui.Modifier.mugiGlassCover(enabled: Boolean, radius: androidx.compose.ui.unit.Dp): androidx.compose.ui.Modifier {
    if (!enabled) return this
    return this.clip(androidx.compose.foundation.shape.RoundedCornerShape(radius)).drawWithCache {
        val w = size.width
        val h = size.height
        val r = radius.toPx().coerceIn(0f, minOf(w, h) / 2f)
        val outer = 0.9.dp.toPx()
        val innerW = 0.7.dp.toPx()
        val inset = outer / 2f
        val innerInset = 1.7.dp.toPx()
        val diag = androidx.compose.ui.geometry.Offset(w, h)
        val rim = androidx.compose.ui.graphics.Brush.linearGradient(*MugiGlass.CoverRim, start = androidx.compose.ui.geometry.Offset.Zero, end = diag)
        val inner = androidx.compose.ui.graphics.Brush.linearGradient(*MugiGlass.CoverInner, start = androidx.compose.ui.geometry.Offset.Zero, end = diag)
        val glintBrush = androidx.compose.ui.graphics.Brush.linearGradient(*MugiGlass.CoverGlint, start = androidx.compose.ui.geometry.Offset.Zero, end = androidx.compose.ui.geometry.Offset(w * 0.31f, h * 0.19f))
        val glint = androidx.compose.ui.graphics.Path().apply {
            moveTo(0f, h * 0.12f); lineTo(w * 0.20f, 0f); lineTo(w * 0.31f, 0f); lineTo(0f, h * 0.19f); close()
        }
        // small thumbnails (under 64dp): no corner reflection, a softer rim and no inner rim, so they stay crisp
        val small = minOf(w, h) < 64.dp.toPx()
        val rimAlpha = if (small) 0.6f else 1f
        onDrawWithContent {
            drawContent()
            if (w > innerInset * 2 && h > innerInset * 2) {
                if (!small) drawPath(glint, glintBrush)
                drawRoundRect(alpha = rimAlpha, brush = rim, topLeft = androidx.compose.ui.geometry.Offset(inset, inset), size = androidx.compose.ui.geometry.Size(w - 2 * inset, h - 2 * inset), cornerRadius = androidx.compose.ui.geometry.CornerRadius((r - inset).coerceAtLeast(0f)), style = androidx.compose.ui.graphics.drawscope.Stroke(outer))
                if (!small) drawRoundRect(inner, topLeft = androidx.compose.ui.geometry.Offset(innerInset, innerInset), size = androidx.compose.ui.geometry.Size(w - 2 * innerInset, h - 2 * innerInset), cornerRadius = androidx.compose.ui.geometry.CornerRadius((r - innerInset).coerceAtLeast(0f)), style = androidx.compose.ui.graphics.drawscope.Stroke(innerW))
            }
        }
    }
}


/**
 * The navigation island's glass (identical in Cinema and Library): soft floating shadow, opaque smoked body,
 * top reflection, inner shade for thickness, a diagonal reflective edge with a dark inner rim, and a restrained
 * ice light behind the compass. Static, cached drawing — no blur, nothing behind can show through.
 */
fun androidx.compose.ui.Modifier.mugiIslandGlass(radius: androidx.compose.ui.unit.Dp = 32.dp): androidx.compose.ui.Modifier {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(radius)
    return this
        // soft floating shadow, drawn (a few widening, fading rounded layers below the pill) rather than an
        // elevation shadow: identical on every device and GPU, and cheap
        .drawBehind {
            val r = radius.toPx()
            for (i in 1..5) {
                val spread = i * 2.4.dp.toPx()
                drawRoundRect(
                    MugiGlass.IslandShadow.copy(alpha = 0.10f - i * 0.015f),
                    topLeft = androidx.compose.ui.geometry.Offset(-spread * 0.6f, spread * 0.5f),
                    size = androidx.compose.ui.geometry.Size(size.width + spread * 1.2f, size.height + spread * 0.6f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(r + spread),
                )
            }
        }
        .clip(shape)
        .background(MugiGlass.IslandBody)
        .drawWithCache {
            val w = size.width
            val h = size.height
            val r = radius.toPx().coerceAtMost(h / 2f)
            val rim = Brush.linearGradient(*MugiGlass.IslandRim, start = androidx.compose.ui.geometry.Offset.Zero, end = androidx.compose.ui.geometry.Offset(w * 0.6f, h * 1.6f))
            val glow = Brush.radialGradient(*MugiGlass.IslandLensGlow, center = androidx.compose.ui.geometry.Offset(w / 2f, 0f), radius = (h * 1.35f).coerceAtLeast(1f))
            val outer = 1.dp.toPx()
            val innerInset = 1.6.dp.toPx()
            onDrawBehind {
                drawRect(MugiGlass.IslandSheen)
                drawRect(MugiGlass.IslandShade)
                drawRect(glow)
                drawRoundRect(
                    rim, topLeft = androidx.compose.ui.geometry.Offset(outer / 2f, outer / 2f),
                    size = androidx.compose.ui.geometry.Size(w - outer, h - outer),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(r - outer / 2f), style = androidx.compose.ui.graphics.drawscope.Stroke(outer),
                )
                drawRoundRect(
                    MugiGlass.IslandInnerRim, topLeft = androidx.compose.ui.geometry.Offset(innerInset, innerInset),
                    size = androidx.compose.ui.geometry.Size(w - 2 * innerInset, h - 2 * innerInset),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius((r - innerInset).coerceAtLeast(0f)), style = androidx.compose.ui.graphics.drawscope.Stroke(0.8.dp.toPx()),
                )
            }
        }
}
