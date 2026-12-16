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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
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
    val Cyan = Color(0xFF19F4FF)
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
        // r736 handoff glass (same as Read's ReadFoldDock): layered clear blue-violet glass with a visible rim glow
        val glow = Color(0xFF7C6CFF)
        val edge = Color(0xFF5FE8FF)
        drawRoundRect(glow.copy(alpha = 0.10f), origin, Size(w, h), radius, style = Stroke(7.dp.toPx()))
        drawRoundRect(glow.copy(alpha = 0.20f), origin, Size(w, h), radius, style = Stroke(3.5.dp.toPx()))
        drawRoundRect(
            Brush.verticalGradient(listOf(Color(0x5C262A48), Color(0x4A121628), Color(0x52101420)), origin.y, origin.y + h),
            origin, Size(w, h), radius,
        )
        drawRoundRect(
            Brush.verticalGradient(listOf(glow.copy(alpha = 0.16f), Color.Transparent, edge.copy(alpha = 0.10f)), origin.y, origin.y + h),
            origin, Size(w, h), radius,
        )
        drawRoundRect(
            Brush.verticalGradient(listOf(Color(0x33FFFFFF), Color.Transparent), origin.y, origin.y + h * 0.5f),
            origin, Size(w, h * 0.5f), radius,
        )
        drawRoundRect(
            Brush.verticalGradient(listOf(Color(0xF0F2FFFF), edge.copy(alpha = 0.65f), glow.copy(alpha = 0.75f)), origin.y, origin.y + h),
            origin, Size(w, h), radius, style = Stroke(1.3.dp.toPx()),
        )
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
            }
            Text(
                label, modifier = Modifier.graphicsLayer { alpha = 1f - progress },
                color = tint, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1,
                fontWeight = if (tint == MugiFold.Cyan) FontWeight.SemiBold else FontWeight.Normal,
            )
        }
    }
}

/** Cinema dock: [Library] circle + Home · Search · My List · Profile (no compass on Cinema, per the prototype). */
@Composable
fun MugiFoldCinemaDock(
    items: List<MugiNavItem>,
    compact: Boolean,
    switchEnabled: Boolean,
    onSwitch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val progress = MugiFold.compactProgress(compact)
    var islandWidth by androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    with(MugiFold) {
        Row(
            modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp).height(DockHeight),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        ) {
            val circleS = circleScale(progress)
            FoldDockItem(
                "Library", androidx.compose.material.icons.Icons.Rounded.AutoStories, null, Color.White, progress,
                Modifier.size(DockHeight)
                    .graphicsLayer { if (!switchEnabled) alpha = 0.5f }
                    .foldGlass(circleS),
                visual = { scaleX = circleS; scaleY = circleS },
            ) { if (switchEnabled) onSwitch() }
            val islandS = islandScale(progress)
            val shift = with(androidx.compose.ui.platform.LocalDensity.current) { islandShift(progress, DockHeight.toPx()) }
            Row(
                Modifier.weight(1f).widthIn(max = 560.dp).fillMaxHeight()
                    .onSizeChanged { islandWidth = it.width.toFloat() }
                    .foldGlass(islandS, originX = 0f, shiftPx = shift),
            ) {
                items.forEachIndexed { index, item ->
                    FoldDockItem(
                        item.label, item.icon, item.painter, if (item.selected) Cyan else Color.White, progress,
                        Modifier.weight(1f).fillMaxHeight(),
                        visual = {
                            scaleX = islandS; scaleY = islandS
                            translationX = cellTranslationX(index, items.size, islandWidth, islandS, shift)
                        },
                        onTap = item.onClick,
                    )
                }
            }
        }
    }
}
