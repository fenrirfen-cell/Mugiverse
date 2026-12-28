package com.nuvio.app.mugi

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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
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
import com.nuvio.app.core.ui.LocalScreenActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * "Return to top" (owner picked the round button above the bar, Dec 27; every long page in the app gets it). A page says
 * how far it's scrolled with [ReturnToTop] (or [withToTop]); the button is drawn once, by the [ToTopHost] around the page.
 * It stays away while you scroll down, so it's not in the way, and on short pages it never shows.
 */
object MugiToTop {
    class Source internal constructor(internal val go: suspend () -> Unit)

    /** Where the page's button is drawn: a full-screen page, a dialog and the tabs each have their own. */
    class Host {
        /** Pages scrolled far down; the newest one has the button. */
        internal val sources = mutableStateListOf<Source>()
    }

    /** The tabs (drawn above the bar) and the pages opened over them. */
    val tabs = Host()
    val pages = Host()

    internal val homeTaps = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Home was tapped while already there (Anime / Asian Drama did nothing). */
    fun homeAgain() { homeTaps.tryEmit(Unit) }

    /** Far enough down to be worth a button: more than a screen and a half. */
    internal fun far(scrolled: Float, screen: Int): Boolean = screen > 0 && scrolled > screen * 1.5f

    /** About how far down a list is; one very tall row (a season's episodes) counts as one screen at most. */
    internal fun scrolled(line: Int, offset: Int, lineSizes: List<Int>, screen: Int): Float {
        val usual = if (lineSizes.isEmpty()) 0f else lineSizes.average().toFloat().coerceAtMost(screen.toFloat())
        return line * usual + offset
    }
}

val LocalToTopHost = staticCompositionLocalOf { MugiToTop.pages }

/** A page of its own (dialog, sheet, MugiTube, Shorts): draws the button over [content], [bottom] above its lower edge. */
@Composable
fun ToTopHost(modifier: Modifier = Modifier, bottom: Dp? = null, fill: Color = MugiModern.SurfaceHigh, arrow: Color = MugiModern.Text, content: @Composable BoxScope.() -> Unit) {
    val host = remember { MugiToTop.Host() }
    CompositionLocalProvider(LocalToTopHost provides host) {
        Box(modifier) {
            content()
            MugiToTopButton(
                Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = bottom ?: (WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 16.dp)),
                host, fill, arrow,
            )
        }
    }
}

/**
 * [homeTap]: a tap on Home in the bar goes to the top too. [careful]: the page has switches or Install buttons where the
 * button sits, so it only shows after scrolling up.
 */
@Composable
fun ReturnToTop(state: LazyListState, homeTap: Boolean = false, careful: Boolean = false) = ReturnToTop(
    state, homeTap, careful,
    far = {
        val info = state.layoutInfo
        val screen = info.viewportSize.height
        MugiToTop.far(MugiToTop.scrolled(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset, info.visibleItemsInfo.map { it.size }, screen), screen)
    },
) {
    // from far down: jump close first, so it doesn't race past (and load) every row
    if (state.firstVisibleItemIndex > 10) state.scrollToItem(5)
    state.animateScrollToItem(0)
}

@Composable
fun ReturnToTop(state: LazyGridState, homeTap: Boolean = false, careful: Boolean = false) = ReturnToTop(
    state, homeTap, careful,
    far = {
        val info = state.layoutInfo
        val screen = info.viewportSize.height
        val across = (info.visibleItemsInfo.maxOfOrNull { it.column } ?: 0) + 1
        MugiToTop.far(MugiToTop.scrolled(state.firstVisibleItemIndex / across, state.firstVisibleItemScrollOffset, info.visibleItemsInfo.map { it.size.height }, screen), screen)
    },
) {
    if (state.firstVisibleItemIndex > 30) state.scrollToItem(15)
    state.animateScrollToItem(0)
}

@Composable
fun ReturnToTop(state: ScrollState, careful: Boolean = false) = ReturnToTop(
    state, homeTap = false, careful = careful,
    far = { MugiToTop.far(state.value.toFloat(), state.viewportSize) },
) {
    if (state.value > state.viewportSize * 4) state.scrollTo(state.viewportSize * 2)
    state.animateScrollTo(0)
}

/** The same, right where the list gets its state. */
@Composable
fun LazyListState.withToTop(careful: Boolean = false): LazyListState { ReturnToTop(this, careful = careful); return this }

@Composable
fun LazyGridState.withToTop(careful: Boolean = false): LazyGridState { ReturnToTop(this, careful = careful); return this }

@Composable
fun ScrollState.withToTop(careful: Boolean = false): ScrollState { ReturnToTop(this, careful = careful); return this }

@Composable
fun rememberToTopList(careful: Boolean = false): LazyListState = rememberLazyListState().withToTop(careful)

@Composable
fun rememberToTopScroll(careful: Boolean = false): ScrollState = rememberScrollState().withToTop(careful)

@Composable
private fun ReturnToTop(state: ScrollableState, homeTap: Boolean, careful: Boolean, far: () -> Boolean, go: suspend () -> Unit) {
    if (!mugiOn()) return
    val active = LocalScreenActive.current
    val shown = LocalToTopHost.current.sources
    val source = remember(state) { MugiToTop.Source(go) }
    LaunchedEffect(active, source, shown) {
        if (!active) { shown.remove(source); return@LaunchedEffect }
        snapshotFlow { far() && if (careful) state.lastScrolledBackward else !(state.isScrollInProgress && state.lastScrolledForward) }
            .distinctUntilChanged().collectLatest { show ->
                if (show) { delay(250); if (source !in shown) shown.add(source) } else shown.remove(source)
            }
    }
    if (homeTap) LaunchedEffect(active, source) { if (active) MugiToTop.homeTaps.collect { source.go() } }
    DisposableEffect(source, shown) { onDispose { shown.remove(source) } }
}

@Composable
fun MugiToTopButton(modifier: Modifier = Modifier, host: MugiToTop.Host, fill: Color = MugiModern.SurfaceHigh, arrow: Color = MugiModern.Text) {
    val source = host.sources.lastOrNull()
    val scope = rememberCoroutineScope()
    AnimatedVisibility(source != null, modifier = modifier, enter = fadeIn() + scaleIn(initialScale = 0.8f), exit = fadeOut() + scaleOut(targetScale = 0.8f)) {
        Box(
            Modifier.shadow(10.dp, CircleShape).size(48.dp).clip(CircleShape).background(fill).border(1.dp, MugiGlass.Edge, CircleShape)
                .clickable(role = Role.Button, onClickLabel = "Return to top") { source?.let { s -> scope.launch { s.go() } } },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.ArrowUpward, contentDescription = "Return to top", tint = arrow, modifier = Modifier.size(24.dp)) }
    }
}
