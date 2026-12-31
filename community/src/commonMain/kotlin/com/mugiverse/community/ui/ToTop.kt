package com.mugiverse.community.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * "Return to top" in Friends: the same button, in the same corner, as the rest of the app (owner, Dec 27). This module
 * can't use the app's own (`MugiToTop`), so the rule is kept the same here: past a screen and a half, never while
 * scrolling down.
 */
private class Way(val go: suspend () -> Unit)

private val LocalWayUp = staticCompositionLocalOf<MutableList<Way>?> { null }

/** Draws the button over [content], [bottom] above its lower edge. */
@Composable
internal fun ToTopHost(modifier: Modifier, bottom: Dp, content: @Composable BoxScope.() -> Unit) {
    val shown = remember { mutableStateListOf<Way>() }
    val scope = rememberCoroutineScope()
    CompositionLocalProvider(LocalWayUp provides shown) {
        Box(modifier) {
            content()
            val way = shown.lastOrNull()
            AnimatedVisibility(
                way != null, modifier = Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = bottom),
                enter = fadeIn() + scaleIn(initialScale = 0.8f), exit = fadeOut() + scaleOut(targetScale = 0.8f),
            ) {
                val skin = LocalFriendsSkin.current
                Box(
                    Modifier.shadow(10.dp, CircleShape).size(48.dp).clip(CircleShape).background(if (skin == null) Color(0xFF1A2742) else if (skin.light) Color(0xFFFFFBF6) else Color(0xFF242427))
                        .border(1.dp, skin?.line ?: FriendsLook.TileRim, CircleShape)
                        .clickable(role = Role.Button, onClickLabel = "Return to top") { way?.let { w -> scope.launch { w.go() } } },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.ArrowUpward, contentDescription = "Return to top", tint = skin?.ink ?: FriendsLook.Accent, modifier = Modifier.size(24.dp)) }
            }
        }
    }
}

@Composable
internal fun LazyListState.withToTop(): LazyListState {
    WayUp(this, careful = false, far = {
        val info = layoutInfo
        val screen = info.viewportSize.height
        val rows = info.visibleItemsInfo
        val usual = if (rows.isEmpty()) 0f else rows.map { it.size }.average().toFloat().coerceAtMost(screen.toFloat())
        screen > 0 && firstVisibleItemIndex * usual + firstVisibleItemScrollOffset > screen * 1.5f
    }) {
        if (firstVisibleItemIndex > 10) scrollToItem(5)
        animateScrollToItem(0)
    }
    return this
}

/** [careful]: switches or buttons sit where the button goes, so it only shows after scrolling up. */
@Composable
internal fun ScrollState.withToTop(careful: Boolean = false): ScrollState {
    WayUp(this, careful, far = { viewportSize > 0 && value > viewportSize * 1.5f }) {
        if (value > viewportSize * 4) scrollTo(viewportSize * 2)
        animateScrollTo(0)
    }
    return this
}

@Composable
private fun WayUp(state: ScrollableState, careful: Boolean, far: () -> Boolean, go: suspend () -> Unit) {
    val shown = LocalWayUp.current ?: return
    val way = remember(state) { Way(go) }
    LaunchedEffect(way, shown) {
        snapshotFlow { far() && if (careful) state.lastScrolledBackward else !(state.isScrollInProgress && state.lastScrolledForward) }
            .distinctUntilChanged().collectLatest { show ->
                if (show) { delay(250); if (way !in shown) shown.add(way) } else shown.remove(way)
            }
    }
    DisposableEffect(way, shown) { onDispose { shown.remove(way) } }
}
