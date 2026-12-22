package com.nuvio.app.mugi

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.material.icons.rounded.Close
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The Fold dock from the owner's design handoff (FoldVisuals.kt reference, design.css): a 56 dp clear-glass side
 * circle and a 56 dp glass island. While scrolling down only the drawing compacts (glass, icons, labels), over
 * 210 ms — layout and every tap target stay at their full-size positions.
 */
object MugiFold {
    val Cyan = Color(0xFFC9A7FF)
    val Night = Color(0xFF010F19)
    val Secondary = Color(0xFFB5C5D4)
    val SecretAccent = Color(0xFFFF797D)
    val DockHeight = 56.dp

    /**
     * Clear glass drawn at the *visible* (compact) rect inside unchanged bounds (reference `Modifier.glass`).
     * [scale] shrinks it around the vertical centre; [originX] = 0.5 shrinks around the centre (circle),
     * 0 from the left edge (island); [shiftPx] moves it sideways. The element's layout and touch area never change.
     */
    fun Modifier.foldGlass(scale: Float = 1f, originX: Float = 0.5f, shiftPx: Float = 0f): Modifier = drawBehind {
        val h = size.height * scale
        val w = size.width * scale
        val origin = Offset(size.width * originX * (1f - scale) + shiftPx, (size.height - h) / 2)
        val radius = CornerRadius(h / 2)
        if (w <= 0f || h <= 0f) return@drawBehind
        val glassSize = Size(w, h)
        // owner (39050): the Cinema island takes the reading island's look — dense navy glass, a quiet light outline with
        // small violet / cyan reflections, soft light pooled under it (same values as Read's dock)
        val violet = Color(0xFFA293FF)
        val cyan = Color(0xFFD9B8FF)
        drawRoundRect(violet.copy(alpha = 0.07f), origin, glassSize, radius, style = Stroke(10.dp.toPx()))
        fun bloom(p: Offset, r: Float, c: Color) = drawCircle(Brush.radialGradient(listOf(c, Color.Transparent), p, r), r, p)
        val br = h * 0.52f
        bloom(Offset(origin.x + w * 0.48f, origin.y), br, cyan.copy(alpha = 0.20f))
        bloom(Offset(origin.x + w * 0.30f, origin.y + h), br, violet.copy(alpha = 0.22f))
        bloom(Offset(origin.x + w * 0.76f, origin.y + h), br, cyan.copy(alpha = 0.16f))
        drawRoundRect(Color(0xF5101828), origin, glassSize, radius)
        drawRoundRect(
            Brush.verticalGradient(
                0f to cyan.copy(alpha = 0.09f), 0.36f to Color.Transparent, 0.72f to Color.Transparent, 1f to violet.copy(alpha = 0.10f),
                startY = origin.y, endY = origin.y + h,
            ),
            origin, glassSize, radius,
        )
        val stroke = 1.dp.toPx()
        val rimOrigin = origin + Offset(stroke / 2, stroke / 2)
        val rimSize = Size(w - stroke, h - stroke)
        val rimRadius = CornerRadius((h - stroke) / 2)
        drawRoundRect(
            Brush.verticalGradient(
                0f to Color(0xFFCCD8F4).copy(alpha = 0.48f), 0.5f to violet.copy(alpha = 0.30f), 1f to Color(0xFFCCD8F4).copy(alpha = 0.28f),
                startY = origin.y, endY = origin.y + h,
            ),
            rimOrigin, rimSize, rimRadius, style = Stroke(stroke),
        )
        val rr = rimSize.height * 0.58f
        listOf(
            Offset(rimOrigin.x + rimSize.width * 0.34f, rimOrigin.y) to violet.copy(alpha = 0.62f),
            Offset(rimOrigin.x + rimSize.width * 0.49f, rimOrigin.y) to cyan.copy(alpha = 0.88f),
            Offset(rimOrigin.x + rimSize.width * 0.30f, rimOrigin.y + rimSize.height) to violet.copy(alpha = 0.75f),
            Offset(rimOrigin.x + rimSize.width * 0.75f, rimOrigin.y + rimSize.height) to cyan.copy(alpha = 0.72f),
        ).forEach { (pt, tint) ->
            drawRoundRect(Brush.radialGradient(listOf(tint, Color.Transparent), pt, rr), rimOrigin, rimSize, rimRadius, style = Stroke(stroke))
        }
    }

    /**
     * Visual-only transform for the content of cell [index] of [count] equal cells in an island [islandWidthPx] wide:
     * it lands exactly where the uniformly shrunk, shifted island draws it. The cell itself (its clickable area)
     * stays at its full-size position.
     */
    fun cellTranslationX(index: Int, count: Int, islandWidthPx: Float, scale: Float, shiftPx: Float): Float {
        val cx = (index + 0.5f) * islandWidthPx / count
        return shiftPx - cx * (1f - scale)
    }

    /**
     * Compact geometry from the handoff's compact frames (p.3 / p.12): the side circle shrinks to 68 % around its own
     * centre (it stays anchored), the island shrinks uniformly to 73 % (glass, icons and rim together, so nothing
     * spills outside the glass) and is pulled toward the circle so the gap between them stays the same. Owner decision
     * (Dec 14 17:56 ET): only what is drawn moves — every tap target keeps its full-size position in both states.
     */
    const val CircleCompact = 0.68f
    const val IslandCompact = 0.73f

    fun circleScale(progress: Float) = 1f - (1f - CircleCompact) * progress
    fun islandScale(progress: Float) = 1f - (1f - IslandCompact) * progress

    /** How far the island moves left so it stays [gap] from the shrinking circle (px, ≤ 0). */
    fun islandShift(progress: Float, circlePx: Float) = -circlePx * (1f - circleScale(progress)) / 2f

    /** 0 = full, 1 = compact (scrolling down), animated 210 ms. */
    @Composable
    fun compactProgress(compact: Boolean): Float =
        animateFloatAsState(if (compact) 1f else 0f, tween(210), label = "foldDock").value
}

@Composable
private fun FoldDockItem(
    label: String,
    icon: ImageVector?,
    painter: androidx.compose.ui.graphics.painter.Painter?,
    tint: Color,
    progress: Float,
    modifier: Modifier,
    visual: androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit,
    /** Something new in Friends (Profile tab only, private beta builds). Before [onTap] so a trailing lambda stays the tap. */
    dot: Boolean = false,
    onTap: () -> Unit,
) {
    // the cell (tap target) never moves or scales; only the column drawn inside it does
    Box(
        modifier
            .clickable(role = Role.Button, onClickLabel = label, onClick = onTap)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.graphicsLayer(visual),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.graphicsLayer { translationY = 6.dp.toPx() * progress }) {
                when {
                    icon != null -> Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
                    painter != null -> Icon(painter, null, tint = tint, modifier = Modifier.size(22.dp))
                }
                if (dot) Box(
                    Modifier.align(Alignment.TopEnd).graphicsLayer { translationX = 3.dp.toPx(); translationY = -2.dp.toPx() }
                        .size(9.dp).clip(androidx.compose.foundation.shape.CircleShape).background(MugiFold.Cyan)
                        .border(1.5.dp, Color(0xFF06101C), androidx.compose.foundation.shape.CircleShape),
                )
            }
            Text(
                label, modifier = Modifier.graphicsLayer { alpha = 1f - progress },
                color = tint, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1,
                fontWeight = if (tint != Color.White) FontWeight.SemiBold else FontWeight.Normal,
            )
        }
    }
}

/** Cinema dock: [Worlds] circle (owner, Dec 22; was Library) + Home · Search · My List · Profile (no compass on Cinema, per the prototype). */
@Composable
fun MugiFoldCinemaDock(
    items: List<MugiNavItem>,
    compact: Boolean,
    switchEnabled: Boolean,
    onSwitch: () -> Unit,
    modifier: Modifier = Modifier,
    /** The round button: "Worlds" (opens the cards), or "Library" when there's only the Library to switch to. */
    switchLabel: String = "Library",
    switchIcon: ImageVector = androidx.compose.material.icons.Icons.Rounded.AutoStories,
    /** The colour of the tab you're on (each world has its own). */
    accent: Color = MugiFold.Cyan,
) {
    // MugiVerse Friends (private beta only): a new party invitation takes over the island for 8 s, full size
    val invite by com.nuvio.app.friends.FriendsBridge.islandInvite.collectAsState()
    androidx.compose.runtime.LaunchedEffect(invite) {
        val shown = invite ?: return@LaunchedEffect
        kotlinx.coroutines.delay(8_000)
        if (com.nuvio.app.friends.FriendsBridge.islandInvite.value == shown) com.nuvio.app.friends.FriendsBridge.islandInvite.value = null
    }
    val friendsBadge by com.nuvio.app.friends.FriendsBridge.badge.collectAsState()
    val progress = MugiFold.compactProgress(compact && invite == null)
    var islandWidth by androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    with(MugiFold) {
        Row(
            modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp).height(DockHeight),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        ) {
            val circleS = circleScale(progress)
            FoldDockItem(
                switchLabel, switchIcon, null, Color.White, progress,
                Modifier.size(DockHeight)
                    .graphicsLayer { if (!switchEnabled) alpha = 0.5f }
                    .foldGlass(circleS)
                    .clip(CircleShape),
                visual = { scaleX = circleS; scaleY = circleS },
            ) { if (switchEnabled) onSwitch() }
            val islandS = islandScale(progress)
            val shift = with(androidx.compose.ui.platform.LocalDensity.current) { islandShift(progress, DockHeight.toPx()) }
            Row(
                Modifier.weight(1f).widthIn(max = 560.dp).fillMaxHeight()
                    .onSizeChanged { islandWidth = it.width.toFloat() }
                    .foldGlass(islandS, originX = 0f, shiftPx = shift),
            ) {
                val inv = invite
                if (inv != null) {
                    FoldIslandInvite(inv)
                } else items.forEachIndexed { index, item ->
                    FoldDockItem(
                        item.label, item.icon, item.painter, if (item.selected) accent else Color.White, progress,
                        Modifier.weight(1f).fillMaxHeight(),
                        visual = {
                            scaleX = islandS; scaleY = islandS
                            translationX = cellTranslationX(index, items.size, islandWidth, islandS, shift)
                        },
                        onTap = item.onClick,
                        dot = item.friendsDot && friendsBadge.total > 0,
                    )
                }
            }
        }
    }
}

/** The island while a friend's invitation shows: their initial, "Ana invited you", the title, and Join. */
@Composable
private fun RowScope.FoldIslandInvite(invite: com.nuvio.app.friends.FriendsInvite) {
    Row(
        Modifier.weight(1f).fillMaxHeight()
            .padding(start = 8.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.size(36.dp).clip(androidx.compose.foundation.shape.CircleShape)
                .background(Color(0xFF7A2E4A)),
            contentAlignment = Alignment.Center,
        ) {
            Text(invite.hostName.trim().take(1).uppercase().ifEmpty { "?" }, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
        Column(Modifier.weight(1f)) {
            Text(
                "${invite.hostName} invited you", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            Text(
                invite.title, color = Color(0xFFA9E9EE), fontSize = 12.sp,
                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
        Box(
            Modifier.height(44.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(22.dp))
                .background(MugiFold.Cyan)
                .clickable(role = Role.Button, onClickLabel = "Join ${invite.hostName}'s party") { com.nuvio.app.friends.FriendsBridge.join?.invoke(invite) }
                .padding(horizontal = 18.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("Join", color = Color(0xFF04121A), fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
        Box(
            Modifier.size(44.dp).clip(androidx.compose.foundation.shape.CircleShape)
                .clickable(role = Role.Button, onClickLabel = "Not now") { com.nuvio.app.friends.FriendsBridge.islandInvite.value = null },
            contentAlignment = Alignment.Center,
        ) {
            Icon(androidx.compose.material.icons.Icons.Rounded.Close, contentDescription = "Not now", tint = Color.White.copy(alpha = 0.75f), modifier = Modifier.size(20.dp))
        }
    }
}
