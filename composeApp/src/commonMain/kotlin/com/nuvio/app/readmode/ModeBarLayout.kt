package com.nuvio.app.readmode

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Height of the Watch / Read bar below the status bar. */
private val ModeBarContentHeight = 70.dp

/** Extra fade below the bar so posters blend away instead of being cut off. */
private val ModeBarFadeHeight = 28.dp

/** Hides the Watch / Read bar while Home scrolls down and shows it again on scroll up. */
object ModeBarScroll {
    var visible by mutableStateOf(true)
        private set
    private var pendingDown = 0f

    fun reset() {
        visible = true
        pendingDown = 0f
        scrolledPx = 0f
        scrolled = false
    }

    /** True once the page has moved away from the very top (content is under the top bar). */
    var scrolled by mutableStateOf(false)
        private set
    private var scrolledPx = 0f

    val connection: NestedScrollConnection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            val dy = available.y
            if (dy < -0.5f) {
                pendingDown += dy
                if (pendingDown < -24f) {
                    visible = false
                    pendingDown = 0f
                }
            } else if (dy > 0.5f) {
                pendingDown = 0f
                visible = true
            }
            return Offset.Zero
        }

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            // How far the list has scrolled (consumed is negative going down); back at the top
            // the list stops consuming and an upward pull (available > 0) means we're at 0.
            scrolledPx = (scrolledPx + consumed.y).coerceAtMost(0f)
            if (available.y > 0.5f) scrolledPx = 0f
            scrolled = scrolledPx < -4f
            return Offset.Zero
        }
    }
}

/**
 * MugiVerse header: it scrolls away with the page as soon as you scroll down, and only comes back
 * once the page is back at the very top (like the original Nuvio). The header takes the scroll
 * first going down; going up, the list scrolls to its top first and only then the header returns.
 */
object MugiHeaderScroll {
    /** 0 = fully shown, down to -maxPx = fully hidden. */
    var offsetPx by mutableStateOf(0f)
        private set
    var maxPx = 0f

    /** How far the page itself has scrolled (0 = at its very top). */
    private var pagePx = 0f

    fun reset() {
        pagePx = 0f; upPending = 0f
        // a list-driven page (Cinema Home) owns the header's position: coming back from a title page re-ran this
        // reset after Home had already reported its scrolled list, so the full header (tabs, Calendar · Catalogs)
        // was drawn open over "For You" until the next scroll (owner video 39334, Dec 18). Put it back where the
        // list says instead of fully open.
        val last = lastListPos
        if (listDriven && last != null) { follow(last.first, last.second); return }
        offsetPx = 0f; pageScrolled = false
    }

    /** The list-driven page's last reported position (first visible item, offset). */
    private var lastListPos: Pair<Int, Int>? = null

    /**
     * List-driven mode (Cinema Home, Anime / Drama): the header follows the list's real position and the page never
     * moves (design handoff p.4: "without changing layout", "no per-frame layout jump"). The list starts with
     * [listRoomPx] of empty room for the full header, so the header simply scrolls away with the content and comes back
     * with it, 1:1, at exactly the same speed — nothing is consumed, animated or guessed. This replaces the old
     * nested-scroll model on those pages (page re-placed every frame + fling animation at the top: checklist 3b).
     */
    private var claimed by mutableStateOf(false)

    /**
     * Whether the tab on screen is one that can be list-driven (Home, Anime / Drama). Those tabs stay composed in the
     * background, so their claim outlived them: My List was then placed as if it owned the header's room and drew
     * straight under the header (owner screenshot 39547, Dec 19). Set by the tabs layout.
     */
    var listPageShown by mutableStateOf(true)

    val listDriven: Boolean get() = claimed && listPageShown

    /**
     * Pages that are list-driven right now. A boolean set/cleared by each page's DisposableEffect went false while
     * Home or a Drama page was showing whenever the previous page left a frame later (emulator, r719: the
     * return-to-top fling stopped inside the header room and the slim bar covered a half-open header — the
     * 38704 @ 8.3 s symptom). With owners, a late dispose only removes its own claim.
     */
    private val listOwners = mutableSetOf<Any>()

    fun claimListDriven(owner: Any) {
        listOwners += owner
        claimed = true
    }

    fun releaseListDriven(owner: Any) {
        listOwners -= owner
        claimed = listOwners.isNotEmpty()
        if (!claimed) lastListPos = null
    }

    /** Room the list leaves at its top for the full header (set by the layout from the same range as [maxPx]). */
    var listRoomPx by mutableStateOf(0f)

    /** The list's first visible item and its offset: the header's position, straight from the list. */
    /** Height of the Aether slim bar (px), set by the layout; 0 = no slim bar. */
    var slimPx = 0f

    /** The slim bar has taken the header's place. */
    fun underSlim(): Boolean { val off = offsetPx; return maxPx > 0f && maxPx + off <= slimPx }

    fun follow(index: Int, offset: Int) {
        if (!listDriven) return
        lastListPos = index to offset
        offsetPx = collapseUnderSlim(headerOffsetFor(index, offset, maxPx), maxPx, slimPx)
        pageScrolled = index > 0 || offset > 0
        listAtTop = index == 0 && offset == 0
    }

    /**
     * Pure: where a list that stopped inside the header's room should settle — fully open (0) or fully away ([room]) —
     * or null when it's already at rest outside the room. Nearer side wins; a header is never left half-open under
     * the slim bar (r719/r720 emulator + 38713: return-to-top stuck 56–70 dp inside the room).
     */
    fun snapTarget(index: Int, offset: Int, room: Float, towardTop: Boolean? = null): Int? {
        if (index != 0 || room <= 0f || offset <= 0 || offset >= room) return null
        // the direction the list was moving wins (a fast return to the top always ends fully open, never half-open
        // under the slim bar — emulator r722 Movies / TV); without one, the nearer side
        return when (towardTop) {
            true -> 0
            false -> room.toInt()
            null -> if (offset < room / 2f) 0 else room.toInt()
        }
    }

    /**
     * Pure: once no more than the slim bar's height of the header is left, the header is fully away — the slim bar
     * and the full header swap at one point and are never on screen together (emulator r725 Fold cover: slim bar over
     * a half-open header after a fast return, = owner's 38704 @8.3 s).
     */
    fun collapseUnderSlim(offset: Float, max: Float, slim: Float): Float =
        if (slim > 0f && max > 0f && max + offset <= slim) -max else offset

    /** Pure: a comparable list position (index 0 = its pixel offset; later items lie far below). */
    fun listPosition(index: Int, offset: Int): Long = if (index <= 0) offset.toLong() else 1_000_000L * index + offset

    /**
     * Pure: which way a whole gesture went (true = toward the top), from where it started to where it rests; null for
     * a net move under [deadPx] (then the nearer side wins). Finger-lift jitter can't flip it.
     */
    fun netDirection(start: Long?, now: Long, deadPx: Long = 12L): Boolean? = when {
        start == null -> null
        now < start - deadPx -> true
        now > start + deadPx -> false
        else -> null
    }

    /** Pure: 0 at the top, minus the scrolled distance, fully away (-max) once past the first item. */
    fun headerOffsetFor(index: Int, offset: Int, max: Float): Float =
        if (max <= 0f || (index <= 0 && offset <= 0)) 0f else if (index > 0) -max else -offset.toFloat().coerceIn(0f, max)

    /** True once the page has moved off its very top (the header then needs its own backdrop). */
    var pageScrolled by mutableStateOf(false)
        private set

    /** Aether: upward scroll gathered before the header comes back mid-page (hysteresis). */
    private var upPending = 0f

    /**
     * A page reports that its list is really at its very top (from its own list state, so it can't
     * drift like summed scroll deltas): the header slides back in.
     */
    suspend fun settleAtTop() {
        listAtTop = true
        pagePx = 0f
        pageScrolled = false
        upPending = 0f
        // no automatic animation here: an animated return pushed the whole page down by the header's
        // height in a few frames (the jump in the recording). The header now opens with the
        // finger / fling itself (onPreScroll below), so the page moves at the speed you scroll.
    }

    /** Set by the page from its real list position. */
    var listAtTop = true

    /**
     * Put on the page's own list, inside pull-to-refresh: upward scroll the list can't use (it's at
     * the top) opens the header first, 1:1, so pull-to-refresh only gets the pull once the header is
     * fully open. Works without knowing the list's position.
     */
    val innerConnection = object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
        override fun onPostScroll(consumed: Offset, available: Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): Offset {
            if (listDriven) return Offset.Zero
            val dy = available.y
            if (dy <= 0f || offsetPx >= 0f || maxPx <= 0f) return Offset.Zero
            val next = (offsetPx + dy).coerceAtMost(0f)
            val used = next - offsetPx
            offsetPx = next
            pagePx = 0f
            return Offset(0f, used)
        }
    }

    /** Fully collapsed (the Aether slim bar takes over); used before a catalog jump. */
    fun collapse() {
        if (maxPx <= 0f || listDriven) return // list-driven: the jump's own scroll moves the header
        offsetPx = -maxPx
        // a jump lands mid-page without scroll events: count the page as scrolled until it's back at the top
        pagePx = -1_000_000f
        pageScrolled = true
        upPending = 0f
    }

    /** Aether brings the full header back on an intentional upward scroll; other styles only at the top. */
    var quickReturn: () -> Boolean = { false }
    private const val QUICK_RETURN_PX = 140f

    val connection: NestedScrollConnection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (listDriven) return Offset.Zero
            val dy = available.y
            // vertical only: a sideways poster swipe never moves the header
            if (kotlin.math.abs(available.x) > kotlin.math.abs(dy)) return Offset.Zero
            // At the very top, scrolling further up opens the header first, 1:1 with the finger or
            // fling (before pull-to-refresh sees it), so nothing jumps and a hard swipe to the top
            // doesn't reload Home by accident.
            if (dy > 0f && listAtTop && offsetPx < 0f && maxPx > 0f) {
                val next = (offsetPx + dy).coerceAtMost(0f)
                val used = next - offsetPx
                offsetPx = next
                return Offset(0f, used)
            }
            if (dy > 0f && maxPx > 0f && offsetPx < 0f && pageScrolled && quickReturn()) {
                upPending += dy
                if (upPending > QUICK_RETURN_PX) {
                    // slides back in with the page (nothing consumed, so the content doesn't jump)
                    offsetPx = (offsetPx + dy).coerceAtMost(0f)
                }
                return Offset.Zero
            }
            if (dy < 0f) upPending = 0f
            if (dy >= 0f || maxPx <= 0f) return Offset.Zero
            val next = (offsetPx + dy).coerceAtLeast(-maxPx)
            val used = next - offsetPx
            offsetPx = next
            return Offset(0f, used)
        }

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (listDriven) return Offset.Zero
            // keep track of the page's own position; back at its very top, the header returns
            // (even when pull-to-refresh or a flick used up the rest of the gesture)
            pagePx = (pagePx + consumed.y).coerceAtMost(0f)
            if (available.y > 0f) pagePx = 0f
            pageScrolled = pagePx < -1f
            // (no instant snap back at the top: the header follows the leftover pull / fling below,
            // so the page never jumps by the header's height)
            val dy = available.y
            if (dy <= 0f) return Offset.Zero
            // the list is at its very top: the rest of the pull brings the header back
            val next = (offsetPx + dy).coerceAtMost(0f)
            val used = next - offsetPx
            offsetPx = next
            return Offset(0f, used)
        }

        override suspend fun onPostFling(consumed: androidx.compose.ui.unit.Velocity, available: androidx.compose.ui.unit.Velocity): androidx.compose.ui.unit.Velocity {
            if (listDriven) return androidx.compose.ui.unit.Velocity.Zero
            // at the top with the header part-way open: finish the short remaining distance to the
            // nearer side (only what's left moves, so nothing jumps)
            if (listAtTop && offsetPx < 0f && offsetPx > -maxPx) {
                val target = if (available.y > 0f || offsetPx > -maxPx * 0.5f) 0f else -maxPx
                androidx.compose.animation.core.animate(offsetPx, target, animationSpec = androidx.compose.animation.core.tween(160)) { v, _ -> offsetPx = v }
            } else if (!listAtTop && available.y > 0f && offsetPx < 0f) {
                // pages that don't report their position: a flick that hit the top brings it back
                androidx.compose.animation.core.animate(offsetPx, 0f, animationSpec = androidx.compose.animation.core.tween(220)) { v, _ -> offsetPx = v }
            }
            return androidx.compose.ui.unit.Velocity.Zero
        }
    }
}

/**
 * The floating bottom island: slides away while scrolling down, comes back when scrolling up
 * (and on every tab change).
 */
object FenrirBarScroll {
    var visible by mutableStateOf(true)
        private set
    private var pendingDown = 0f

    fun reset() {
        visible = true
        pendingDown = 0f
    }

    val connection: NestedScrollConnection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            val dy = available.y
            if (dy < -0.5f) {
                pendingDown += dy
                if (pendingDown < -24f) {
                    visible = false
                    pendingDown = 0f
                }
            } else if (dy > 0.5f) {
                pendingDown = 0f
                visible = true
            }
            return Offset.Zero
        }
    }
}

@Composable
fun modeBarHeight(): Dp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + ModeBarContentHeight +
    // MugiVerse: the taller walnut header
    // (Modern Cinema: the Aether layout's own share, kept equal to what MainTabsDestination draws)
    (if (com.nuvio.app.mugi.mugiOn()) (if (com.nuvio.app.mugi.MugiWatch.selectorShown.value && com.nuvio.app.mugi.MugiAether.on) com.nuvio.app.mugi.MugiAether.logoExtra else if (com.nuvio.app.mugi.MugiAether.on) 0.dp else 20.dp) + com.nuvio.app.mugi.MugiHeaderSpace.extra.value else 0.dp) +
    // MugiVerse: the Movies / TV Shows switch under the header on Watch's Home
    (if (com.nuvio.app.mugi.MugiWatch.selectorShown.value) 50.dp else 0.dp) +
    // MugiVerse Modern: the picked source's big title under the header (owner Dec 17)
    (if (MugiSourceTitleSpace.shown.value) MugiSourceTitleHeight else 0.dp) +
    // Aether (Modern): Cinema | Library and Calendar | Sources above the categories
    (if (com.nuvio.app.mugi.MugiWatch.selectorShown.value && com.nuvio.app.mugi.mugiOn() && com.nuvio.app.mugi.MugiAether.on) com.nuvio.app.mugi.MugiAether.extraHeight + 0.dp else 0.dp)

@Composable
fun modeBarHiddenFraction(): Float {
    // MugiVerse: the header has its own fixed area and never hides
    val target = if (ModeBarScroll.visible || com.nuvio.app.mugi.mugiOn()) 0f else 1f
    val value by animateFloatAsState(targetValue = target, animationSpec = tween(260), label = "modeBarHidden")
    return value
}

/** Slides the element up by [distance] and fades it as the bar hides. */
fun Modifier.modeBarHideable(fraction: Float, distance: Dp): Modifier = graphicsLayer {
    translationY = -fraction * distance.toPx()
    alpha = 1f - fraction
}

/** Faint shade behind the status bar only, so the clock stays readable over bright posters. */
@Composable
fun ModeBarBackground(modifier: Modifier = Modifier) {
    val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(statusBar + 14.dp)
            .background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.55f),
                    0.6f to Color.Black.copy(alpha = 0.35f),
                    1f to Color.Transparent,
                ),
            ),
    )
}

/**
 * Fenrir: a dark backdrop behind the whole top area (wordmark, buttons and the source line) that
 * fades into the content, shown only once the page is scrolled so posters don't show through
 * the wordmark. At the very top Home's banner still shows behind the bar.
 */
@Composable
fun FenrirTopBackdrop(
    withSourceLine: Boolean,
    modifier: Modifier = Modifier,
    solidHeight: androidx.compose.ui.unit.Dp? = null,
    color: Color = Color(0xFF0B0B0F),
) {
    val shown by animateFloatAsState(
        targetValue = if (ModeBarScroll.scrolled) 1f else 0f,
        animationSpec = tween(200),
        label = "fenrirTopBackdrop",
    )
    if (shown <= 0f) return
    val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val solid = solidHeight ?: (statusBar + 14.dp + 46.dp + (if (withSourceLine) 24.dp else 6.dp))
    val fade = 28.dp
    val bg = color
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(solid + fade)
            .graphicsLayer { alpha = shown }
            .background(
                Brush.verticalGradient(
                    0f to bg,
                    (solid / (solid + fade)) to bg.copy(alpha = 0.96f),
                    1f to Color.Transparent,
                ),
            ),
    )
}

/** List-driven pages: empty room at the top of the list for the full header (see MugiHeaderScroll.listDriven). */
@Composable
fun MugiListHeaderRoom() {
    val px = MugiHeaderScroll.listRoomPx
    if (!MugiHeaderScroll.listDriven || px <= 0f) return
    Spacer(Modifier.fillMaxWidth().height(with(androidx.compose.ui.platform.LocalDensity.current) { px.toDp() }))
}

/** The space Home leaves above its banner for the switch (part of the scrolling list). */
@Composable
fun ModeBarSpacer() {
    Spacer(Modifier.fillMaxWidth().height(modeBarContentRoom()))
}

/**
 * Room a page leaves at its top for the header. MugiVerse gives the header its own area above
 * the page (the page starts below it), so the page leaves none.
 */
@Composable
fun modeBarContentRoom(): Dp = if (com.nuvio.app.mugi.mugiOn()) 0.dp else modeBarHeight()

/**
 * List-driven pages (Cinema Home, Anime / Drama): when scrolling stops with the header part-way open, finish the
 * short remaining distance to the nearer side (open or fully away). Runs only after the list is at rest, so it never
 * fights a finger or a fling.
 */
@androidx.compose.runtime.Composable
fun MugiHeaderSnap(state: androidx.compose.foundation.lazy.LazyListState) {
    // owner video 39534 (Dec 19): swiping the hero sideways drifts the finger a few px up or down, and a 12 px dead
    // zone turned that into a full collapse / expand, so the header flickered between full and the slim bar. A drift
    // has to be a real vertical move (~40 dp) before it decides the direction.
    val deadPx = with(androidx.compose.ui.platform.LocalDensity.current) { 40.dp.toPx() }.toLong()
    androidx.compose.runtime.LaunchedEffect(state) {
        // r736 (owner 38790 @0:13–0:16): a slow return stopped inside the header room and was pushed DOWN to "fully
        // away" — the finger-lift jitter (1–2 px the other way) had flipped the last-delta direction. The direction is
        // now the net movement of the whole gesture (start → rest), with a dead zone, never the last frame's delta.
        var gestureStart: Long? = null
        var wasScrolling = false
        var towardTop: Boolean? = null
        androidx.compose.runtime.snapshotFlow {
            Triple(state.isScrollInProgress, state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset)
        }.collect { (scrolling, index, offset) ->
            val pos = MugiHeaderScroll.listPosition(index, offset)
            if (scrolling && !wasScrolling) gestureStart = pos
            wasScrolling = scrolling
            if (!scrolling) towardTop = MugiHeaderScroll.netDirection(gestureStart, pos, deadPx)
            if (scrolling || !MugiHeaderScroll.listDriven) return@collect
            // the header hides over maxPx (headerOffsetFor): settling at the smaller list room left it half-open
            val room = maxOf(MugiHeaderScroll.listRoomPx, MugiHeaderScroll.maxPx)
            val target = MugiHeaderScroll.snapTarget(index, offset, room, towardTop) ?: return@collect
            println("MugiSnap index=$index offset=$offset room=$room up=$towardTop -> $target")
            runCatching {
                state.animateScrollBy((target - offset).toFloat(), androidx.compose.animation.core.tween(180))
            }
            // r726 emulator (Fold cover, Asian Drama): the animation was cut off and the list stayed 37 px short —
            // finish it directly when nothing else is scrolling the list
            if (!state.isScrollInProgress && state.firstVisibleItemIndex == 0) {
                val now = state.firstVisibleItemScrollOffset
                if (now != target && now > 0 && now < room) runCatching {
                    if (target == 0) state.scrollToItem(0, 0) else state.scrollBy((target - now).toFloat())
                }
            }
            towardTop = null
            gestureStart = null
        }
    }
}
