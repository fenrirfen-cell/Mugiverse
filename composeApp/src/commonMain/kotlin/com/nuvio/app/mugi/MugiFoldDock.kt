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
 * circle and a 56 dp glass island. While scrolling down it compacts by drawing smaller *inside* its own bounds
 * (height −23 %, width −4 %), icons settle 7 dp and labels fade, over 210 ms — layout and touch areas never change.
 */
object MugiFold {
    val Cyan = Color(0xFF19F4FF)
    val Night = Color(0xFF010F19)
    val Secondary = Color(0xFFB5C5D4)
    val SecretAccent = Color(0xFFFF797D)
    val DockHeight = 56.dp

    /** Clear glass painted inside the original bounds (reference `Modifier.glass`). */
    fun Modifier.foldGlass(progress: Float, circle: Boolean): Modifier = drawBehind {
        val h = size.height * (1f - .23f * progress)
        val w = if (circle) h else size.width * (1f - .04f * progress)
        val origin = Offset((size.width - w) / 2, (size.height - h) / 2)
        val radius = CornerRadius(h / 2)
        drawRoundRect(
            Brush.verticalGradient(listOf(Color(0x20B7FAFF), Color(0x130284AE), Color(0x1258DCFF))),
            origin, Size(w, h), radius,
        )
        drawRoundRect(
            Brush.verticalGradient(listOf(Color(0xBDE7FFFF), Color(0x60B6EDFF))),
            origin, Size(w, h), radius, style = Stroke(1.dp.toPx()),
        )
    }

    /**
     * Compact geometry from the handoff's compact frames (p.3 / p.12): the side circle shrinks to 68 % around its own
     * centre (it stays anchored), the island shrinks uniformly to 73 % (glass, icons and rim together, so nothing
     * spills outside the glass) and is pulled toward the circle so the gap between them stays the same. Touch areas
     * follow what's visible (a layer transform), the layout of the page never moves.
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
    onTap: () -> Unit,
) {
    Column(
        modifier
            .clickable(role = Role.Button, onClickLabel = label, onClick = onTap)
            .semantics { contentDescription = label },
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
    with(MugiFold) {
        Row(
            modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp).height(DockHeight),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        ) {
            FoldDockItem(
                "Library", androidx.compose.material.icons.Icons.Rounded.AutoStories, null, Color.White, progress,
                Modifier.size(DockHeight)
                    .graphicsLayer {
                        val s = circleScale(progress)
                        scaleX = s; scaleY = s
                        if (!switchEnabled) alpha = 0.5f
                    }
                    .foldGlass(0f, circle = true),
            ) { if (switchEnabled) onSwitch() }
            Row(
                Modifier.weight(1f).widthIn(max = 560.dp).fillMaxHeight()
                    .graphicsLayer {
                        val s = islandScale(progress)
                        scaleX = s; scaleY = s
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                        translationX = islandShift(progress, DockHeight.toPx())
                    }
                    .foldGlass(0f, circle = false),
            ) {
                items.forEach { item ->
                    FoldDockItem(
                        item.label, item.icon, item.painter, if (item.selected) Cyan else Color.White, progress,
                        Modifier.weight(1f).fillMaxHeight(), item.onClick,
                    )
                }
            }
        }
    }
}
