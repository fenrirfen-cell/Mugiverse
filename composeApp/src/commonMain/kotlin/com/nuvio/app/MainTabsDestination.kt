package com.nuvio.app

import com.nuvio.app.mugi.mugiAmethystPage
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.material.icons.rounded.Recommend
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.nuvio.app.mugi.mugi
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.core.ui.LocalNuvioBottomNavigationOverlayPadding
import com.nuvio.app.core.ui.LocalNuvioNavBarScrollState
import com.nuvio.app.core.ui.NuvioNavBarScrollState
import com.nuvio.app.core.ui.NuvioClassicNavigationBar
import com.nuvio.app.core.ui.FloatingNavigationBar
import com.nuvio.app.core.ui.FloatingNavigationItem
import com.nuvio.app.core.ui.PlatformBackHandler
import com.nuvio.app.core.ui.rememberNuvioNavBarScrollState
import com.nuvio.app.features.anidrama.AniDramaBridge
import com.nuvio.app.features.profiles.NuvioProfile
import com.nuvio.app.features.profiles.ProfileSwitcherTab
import com.nuvio.app.features.settings.NavBarStyle
import com.nuvio.app.features.settings.ThemeSettingsRepository
import com.nuvio.app.readmode.ReadModeBridge
import com.nuvio.app.readmode.ReadModeSwitch
import com.nuvio.app.readmode.FenrirMode
import com.nuvio.app.readmode.ModeBarBackground
import com.nuvio.app.readmode.ModeBarScroll
import com.nuvio.app.readmode.modeBarHeight
import com.nuvio.app.readmode.modeBarHiddenFraction
import com.nuvio.app.readmode.modeBarHideable
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.graphicsLayer
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.compose_nav_home
import nuvio.composeapp.generated.resources.compose_nav_library
import nuvio.composeapp.generated.resources.compose_nav_profile
import nuvio.composeapp.generated.resources.compose_nav_search
import nuvio.composeapp.generated.resources.sidebar_library
import nuvio.composeapp.generated.resources.sidebar_search
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun MainTabsDestination(
    selectedTab: AppScreenTab,
    initialHomeReady: Boolean,
    rootRouteActive: Boolean,
    useTabletFloatingTabBar: Boolean,
    useNativeNavigation: Boolean,
    useNativeTabBar: Boolean,
    liquidGlassNativeTabBarSupported: Boolean,
    liquidGlassNativeTabBarEnabled: Boolean,
    requests: AppTabRequests,
    state: AppTabState,
    actions: (isTabletLayout: Boolean) -> AppTabActions,
    onBack: () -> Unit,
    onTabSelected: (AppScreenTab) -> Unit,
    onProfileSelected: (NuvioProfile) -> Unit,
    onAddProfileRequested: () -> Unit,
) {
    PlatformBackHandler(enabled = rootRouteActive, onBack = onBack)

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isTabletLayout = useTabletFloatingTabBar || maxWidth >= 768.dp
        val tabActions = remember(actions, isTabletLayout) { actions(isTabletLayout) }
        val useNativeBottomTabs = if (useNativeNavigation) {
            useNativeTabBar
        } else {
            liquidGlassNativeTabBarSupported && liquidGlassNativeTabBarEnabled && initialHomeReady
        }
        val tabsRouteActive = rootRouteActive
        val navBarScrollState = rememberNuvioNavBarScrollState()
        val navBarHazeState = rememberHazeState()
        val navBarStyleSetting by remember { ThemeSettingsRepository.navBarStyle }.collectAsStateWithLifecycle()
        val navBarGlowEnabled by ThemeSettingsRepository.navBarGlowEnabled.collectAsStateWithLifecycle()
        val aniDramaAvailable by AniDramaBridge.isAvailable.collectAsStateWithLifecycle()
        val assistantOpen by com.nuvio.app.assistant.AssistantController.open.collectAsStateWithLifecycle()
        val fenrirStyleOn by com.nuvio.app.readmode.FenrirStyle.enabled.collectAsStateWithLifecycle()
        // Fenrir style replaces the bottom bars with its own island, on phones, folds and tablets alike.
        val fenrirBar = fenrirStyleOn && !useNativeBottomTabs
        val forYouOpen by com.nuvio.app.readmode.FenrirForYou.open.collectAsStateWithLifecycle()
        // MugiVerse: replaces the Fenrir top bar and island (same tabs, compass in the middle).
        val mugiStyleOn by com.nuvio.app.mugi.MugiStyle.enabled.collectAsStateWithLifecycle()
        val mugi = fenrirBar && mugiStyleOn && ReadModeBridge.isAvailable
        var mugiMode by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(com.nuvio.app.mugi.MugiMode.WATCH) }
        val mugiLastTab = androidx.compose.runtime.remember { mutableMapOf<com.nuvio.app.mugi.MugiMode, AppScreenTab>() }
        // Worlds (owner, Dec 22): Shorts takes the place of Cinema's Home while you're in it. Cinema's own page is kept underneath, exactly where it was.
        val world by com.nuvio.app.mugi.MugiWorlds.current.collectAsStateWithLifecycle()
        androidx.compose.runtime.LaunchedEffect(Unit) { com.nuvio.app.mugi.MugiWorlds.restore() }
        val shortsShown = mugi && com.nuvio.app.mugi.MugiAether.on && world == com.nuvio.app.mugi.MugiWorld.SHORTS &&
            (selectedTab == AppScreenTab.Home || selectedTab == AppScreenTab.AniDrama)
        // its bar has pages of its own too (owner, Dec 24): Home, History, Saved, Sites
        val inShorts = mugi && com.nuvio.app.mugi.MugiAether.on && world == com.nuvio.app.mugi.MugiWorld.SHORTS
        val shortsPage by com.nuvio.app.features.shorts.ShortsNav.page.collectAsStateWithLifecycle()
        // Tube (owner, Dec 23) works the same way, but Home, Search and My List in the bar are its own
        val inTube = mugi && com.nuvio.app.mugi.MugiAether.on && world == com.nuvio.app.mugi.MugiWorld.TUBE
        val tubeShown = inTube && (selectedTab == AppScreenTab.Home || selectedTab == AppScreenTab.AniDrama)
        val tubePage by com.nuvio.app.features.tube.TubeNav.page.collectAsStateWithLifecycle()
        // switching modes keeps your place (no time limit): see mugiReturnTab
        androidx.compose.runtime.LaunchedEffect(selectedTab) {
            when (selectedTab) {
                AppScreenTab.Home -> { mugiMode = com.nuvio.app.mugi.MugiMode.WATCH; com.nuvio.app.mugi.MugiAether.lastCinema = mugiMode }
                AppScreenTab.AniDrama -> { mugiMode = com.nuvio.app.mugi.MugiMode.ANI_DRAMA; com.nuvio.app.mugi.MugiAether.lastCinema = mugiMode }
                else -> Unit
            }
            // each mode remembers where you were, so rolling back lands there again
            mugiLastTab[mugiMode] = selectedTab
        }
        // read here, not only inside the effect: this part of the screen didn't redraw when the section changed, so Movies
        // still counted as Anime after a visit there and its page turned solid black (owner's screenshot, Dec 27)
        val inAniDrama = mugi && mugiMode == com.nuvio.app.mugi.MugiMode.ANI_DRAMA
        androidx.compose.runtime.SideEffect {
            com.nuvio.app.mugi.MugiAniMode.on.value = inAniDrama
            com.nuvio.app.mugi.MugiModeRequest.handledByMugi = mugi
            com.nuvio.app.readmode.SpotlightGate.homeShowing.value = !shortsShown && !tubeShown && (selectedTab == AppScreenTab.Home || selectedTab == AppScreenTab.AniDrama)
        }
        // Read handed back to Watch or Ani-Drama: show exactly that mode, on the tab it was left on
        val mugiRequest by com.nuvio.app.mugi.MugiModeRequest.pending.collectAsStateWithLifecycle()
        androidx.compose.runtime.LaunchedEffect(mugiRequest) {
            val want = mugiRequest ?: return@LaunchedEffect
            com.nuvio.app.mugi.MugiModeRequest.pending.value = null
            if (want == com.nuvio.app.mugi.MugiMode.READ) return@LaunchedEffect
            com.nuvio.app.mugi.MugiWorlds.show(com.nuvio.app.mugi.MugiWorld.WATCH)
            // back from the Library: the same mode keeps its tab and scroll untouched (re-selecting the
            // showing tab would scroll it to the top); another mode opens the tab it was last on
            val target = com.nuvio.app.mugi.mugiReturnTab(want, mugiMode, selectedTab, mugiLastTab[want])
            mugiMode = want
            if (target != null) onTabSelected(target)
        }
        var mugiMenuOpen by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
        val fenrirNavItems = listOfNotNull(
            com.nuvio.app.readmode.FenrirNavItem(
                label = stringResource(Res.string.compose_nav_home),
                selected = selectedTab == AppScreenTab.Home || selectedTab == AppScreenTab.AniDrama,
                onClick = { onTabSelected(AppScreenTab.Home) },
                icon = Icons.Filled.Home,
            ),
            // For you moved into the FENRIR WATCH ▾ menu.
            // Search moved to the round button at the top of Home (FenrirTopBar).
            if (ReadModeBridge.isAvailable) {
                com.nuvio.app.readmode.FenrirNavItem(
                    label = "Assistant",
                    selected = assistantOpen,
                    onClick = { com.nuvio.app.assistant.AssistantController.show() },
                    icon = Icons.Rounded.AutoAwesome,
                )
            } else null,
            com.nuvio.app.readmode.FenrirNavItem(
                label = "My list",
                selected = selectedTab == AppScreenTab.Library,
                onClick = { onTabSelected(AppScreenTab.Library) },
                painter = org.jetbrains.compose.resources.painterResource(Res.drawable.sidebar_library),
            ),
            com.nuvio.app.readmode.FenrirNavItem(
                label = "Settings",
                selected = selectedTab == AppScreenTab.Settings,
                onClick = { onTabSelected(AppScreenTab.Settings) },
                icon = Icons.Rounded.Settings,
            ),
        )
        // Fenrir: Home, Assistant, My list, Settings (Search lives at the top of Home).
        val fenrirFloatingItems = listOfNotNull(
            FloatingNavigationItem(
                selected = selectedTab == AppScreenTab.Home || selectedTab == AppScreenTab.AniDrama,
                onClick = { onTabSelected(AppScreenTab.Home) },
                icon = Icons.Filled.Home,
                label = stringResource(Res.string.compose_nav_home),
            ),
            if (ReadModeBridge.isAvailable) {
                FloatingNavigationItem(
                    selected = assistantOpen,
                    onClick = { com.nuvio.app.assistant.AssistantController.show() },
                    icon = Icons.Rounded.AutoAwesome,
                    label = "Assistant",
                )
            } else null,
            FloatingNavigationItem(
                selected = selectedTab == AppScreenTab.Library,
                onClick = { onTabSelected(AppScreenTab.Library) },
                drawable = Res.drawable.sidebar_library,
                label = "My list",
            ),
            FloatingNavigationItem(
                selected = selectedTab == AppScreenTab.Settings,
                onClick = { onTabSelected(AppScreenTab.Settings) },
                icon = Icons.Rounded.Settings,
                label = "Settings",
            ),
        )
        val floatingNavigationItems = listOfNotNull(
            FloatingNavigationItem(
                selected = selectedTab == AppScreenTab.Home,
                onClick = { onTabSelected(AppScreenTab.Home) },
                icon = Icons.Filled.Home,
                label = stringResource(Res.string.compose_nav_home),
            ),
            // Fenrir assistant: opens the assistant panel (Ani-drama lives in the top switch).
            if (ReadModeBridge.isAvailable) {
                FloatingNavigationItem(
                    selected = assistantOpen,
                    onClick = { com.nuvio.app.assistant.AssistantController.show() },
                    icon = Icons.Rounded.AutoAwesome,
                    label = "Assistant",
                )
            } else null,
            FloatingNavigationItem(
                selected = selectedTab == AppScreenTab.Search,
                onClick = { onTabSelected(AppScreenTab.Search) },
                drawable = Res.drawable.sidebar_search,
                label = stringResource(Res.string.compose_nav_search),
            ),
            FloatingNavigationItem(
                selected = selectedTab == AppScreenTab.Library,
                onClick = { onTabSelected(AppScreenTab.Library) },
                drawable = Res.drawable.sidebar_library,
                label = stringResource(Res.string.compose_nav_library),
            ),
            FloatingNavigationItem(
                selected = selectedTab == AppScreenTab.Settings,
                onClick = { onTabSelected(AppScreenTab.Settings) },
                label = stringResource(Res.string.compose_nav_profile),
                content = { onClick ->
                    ProfileSwitcherTab(
                        selected = selectedTab == AppScreenTab.Settings,
                        onClick = onClick,
                        onProfileSelected = onProfileSelected,
                        onAddProfileRequested = onAddProfileRequested,
                        hazeState = navBarHazeState,
                        popupBelowAnchor = isTabletLayout,
                    )
                },
            ),
        )

        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .alpha(if (initialHomeReady) 1f else 0f),
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0),
            bottomBar = {
                // Fenrir's bar floats over the content instead (drawn below).
                if (!fenrirBar && !isTabletLayout && !useNativeBottomTabs && navBarStyleSetting == NavBarStyle.CLASSIC) {
                    NuvioClassicNavigationBar {
                        NavItem(
                            selected = selectedTab == AppScreenTab.Home,
                            onClick = { onTabSelected(AppScreenTab.Home) },
                            icon = Icons.Filled.Home,
                            contentDescription = stringResource(Res.string.compose_nav_home),
                        )
                        if (ReadModeBridge.isAvailable) {
                            NavItem(
                                selected = assistantOpen,
                                onClick = { com.nuvio.app.assistant.AssistantController.show() },
                                icon = Icons.Rounded.AutoAwesome,
                                contentDescription = "Assistant",
                            )
                        }
                        NavItem(
                            selected = selectedTab == AppScreenTab.Search,
                            onClick = { onTabSelected(AppScreenTab.Search) },
                            icon = Res.drawable.sidebar_search,
                            contentDescription = stringResource(Res.string.compose_nav_search),
                        )
                        NavItem(
                            selected = selectedTab == AppScreenTab.Library,
                            onClick = { onTabSelected(AppScreenTab.Library) },
                            icon = Res.drawable.sidebar_library,
                            contentDescription = stringResource(Res.string.compose_nav_library),
                        )
                        NavItem(
                            selected = selectedTab == AppScreenTab.Settings,
                            onClick = { onTabSelected(AppScreenTab.Settings) },
                        ) {
                            ProfileSwitcherTab(
                                selected = selectedTab == AppScreenTab.Settings,
                                onClick = { onTabSelected(AppScreenTab.Settings) },
                                onProfileSelected = onProfileSelected,
                                onAddProfileRequested = onAddProfileRequested,
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            // Fenrir: the Watch / Ani-drama / Read bar sits on top of Home and Ani-drama.
            // Modern: the MugiVerse header stays on every tab (references 01-04); Voyage: Home only
            val showModeBar = ReadModeBridge.isAvailable &&
                (selectedTab == AppScreenTab.Home || selectedTab == AppScreenTab.AniDrama ||
                    (mugi && com.nuvio.app.mugi.MugiAppStyle.modern && selectedTab != AppScreenTab.Settings))
            // (Settings opens straight on its own "Settings" title, as in the approved Settings design)
            if (!mugi || (selectedTab != AppScreenTab.Home && selectedTab != AppScreenTab.AniDrama)) {
                androidx.compose.runtime.SideEffect { com.nuvio.app.mugi.MugiWatch.selectorShown.value = false }
            }
            // MugiVerse: the page slides with a mode switch (never blank), and scrolling here
            // briefly stops the island from taking swipes
            val mugiScrollGuard = androidx.compose.runtime.remember {
                object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
                    override fun onPostScroll(consumed: androidx.compose.ui.geometry.Offset, available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
                        if (consumed.y != 0f || available.y != 0f) com.nuvio.app.mugi.MugiScrollGuard.scrolled()
                        return androidx.compose.ui.geometry.Offset.Zero
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (mugi) {
                            Modifier.nestedScroll(mugiScrollGuard)
                        } else {
                            Modifier
                        },
                    ),
            ) {
                // Worlds: while the cards are open, the live page (header and bar included) is drawn inside its own card,
                // so it really shrinks into the card and grows back out of it
                val worldsPage = androidx.compose.ui.graphics.rememberGraphicsLayer()
                // (read the same way as MugiWorldsHost does, so the page is never missing for a frame)
                val worldsDeck by com.nuvio.app.mugi.MugiWorlds.deck.collectAsState()
                val worldsOpen = worldsDeck != null && mugi && com.nuvio.app.mugi.MugiAether.on
                Box(
                    Modifier.fillMaxSize().drawWithContent {
                        if (worldsOpen) worldsPage.record { this@drawWithContent.drawContent() } else drawContent()
                    },
                ) {
                // MugiVerse: pages end above the island while it shows, and get the space back smoothly
                // as it slides away (one shared hide state drives both the island and this space).
                val islandHidden by androidx.compose.animation.core.animateFloatAsState(
                    // MugiVerse: the island stays put (no automatic hiding)
                    targetValue = if (mugi || com.nuvio.app.readmode.FenrirBarScroll.visible || mugiMenuOpen) 0f else 1f,
                    animationSpec = androidx.compose.animation.core.tween(260),
                    label = "mugiBarHidden",
                )
                val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                val extraBottomSpace = if (mugi) {
                    val measuredHeight = com.nuvio.app.mugi.MugiBarSpace.height.value.takeIf { it > 0.dp }
                        ?: (126.dp + navInset)
                    val visibleFraction = (1f - islandHidden).coerceIn(0f, 1f)
                    val requiredBottomSpace = navInset +
                        ((measuredHeight - navInset + 6.dp).coerceAtLeast(0.dp) * visibleFraction)
                    (requiredBottomSpace - innerPadding.calculateBottomPadding()).coerceAtLeast(0.dp)
                } else 0.dp
                if (mugi) {
                    // one background for the whole screen (header, page and island area), so there's no
                    // second copy behind the island making a rectangle; the pages themselves are see-through
                    // every tab of a mode gets that mode's illustrated background (Search, My List, Settings too)
                    when {
                        // Modern: one calm graphite background in every world (no large artwork loaded)
                        com.nuvio.app.mugi.MugiAppStyle.modern -> {
                            Box(Modifier.fillMaxSize().mugiAmethystPage())
                            if (showModeBar && (selectedTab == AppScreenTab.Home || selectedTab == AppScreenTab.AniDrama)) com.nuvio.app.mugi.MugiHeroBackdropLayer()
                        }
                        else -> when (mugiMode) {
                        com.nuvio.app.mugi.MugiMode.ANI_DRAMA -> com.nuvio.app.mugi.AniDramaBackdrop(Modifier.fillMaxSize())
                        com.nuvio.app.mugi.MugiMode.WATCH -> com.nuvio.app.mugi.MugiWatchBackground(Modifier.fillMaxSize())
                        else -> Box(Modifier.fillMaxSize().background(com.nuvio.app.mugi.MugiPalette.background(mugiMode)))
                        }
                    }
                }
                CompositionLocalProvider(
                    LocalNuvioBottomNavigationOverlayPadding provides if (useNativeBottomTabs) 49.dp else if (mugi) (extraBottomSpace + innerPadding.calculateBottomPadding() - navInset).coerceAtLeast(0.dp) else if (fenrirBar) 88.dp else if (!isTabletLayout && navBarStyleSetting != NavBarStyle.CLASSIC) 72.dp else 0.dp,
                    // MugiVerse: pages run to the bottom of the screen, behind the island (no band or
                    // cut-off line); each page's own scroll padding keeps its last row above the island
                    com.nuvio.app.core.ui.LocalBottomInsetsConsumed provides false,
                    com.nuvio.app.mugi.LocalMugiMode provides mugiMode,
                    com.nuvio.app.core.ui.LocalHeaderCoversStatusBar provides (mugi && showModeBar && selectedTab != AppScreenTab.Home && selectedTab != AppScreenTab.AniDrama),
                    LocalNuvioNavBarScrollState provides navBarScrollState,
                ) {
                    val tabScheme = androidx.compose.material3.MaterialTheme.colorScheme
                    androidx.compose.material3.MaterialTheme(
                        colorScheme = if (mugi) tabScheme.mugi(mugiMode) else tabScheme,
                        typography = androidx.compose.material3.MaterialTheme.typography,
                        shapes = androidx.compose.material3.MaterialTheme.shapes,
                    ) {
                    AppTabHost(
                        selectedTab = selectedTab,
                        requests = requests,
                        state = state,
                        actions = tabActions,
                        modifier = Modifier
                            .fillMaxSize()
                            // MugiVerse: only the page slides with a mode switch; header and island stay put
                            .then(
                                if (mugi) {
                                    Modifier.graphicsLayer {
                                        alpha = 1f - kotlin.math.abs(com.nuvio.app.mugi.MugiPageSlide.shift.value)
                                    }
                                } else {
                                    Modifier
                                },
                            )
                            // MugiVerse's island doesn't blur what's behind it: skip copying every frame into a blur layer
                            .then(if (!mugi && (isTabletLayout || navBarStyleSetting != NavBarStyle.CLASSIC || showModeBar || fenrirBar)) Modifier.hazeSource(state = navBarHazeState) else Modifier)
                            .then(if (fenrirBar) Modifier.nestedScroll(com.nuvio.app.readmode.FenrirBarScroll.connection) else Modifier)
                            .then(if (navBarStyleSetting == NavBarStyle.ADAPTIVE) Modifier.nestedScroll(navBarScrollState.nestedScrollConnection) else Modifier)
                            .then(
                                if (mugi) {
                                    // no bottom padding: the page goes all the way down behind the island
                                    Modifier.padding(top = innerPadding.calculateTopPadding())
                                } else {
                                    Modifier.padding(innerPadding)
                                },
                            )
                            .then(
                                if (mugi) {
                                    // The page area keeps one fixed size; only its position follows the header.
                                    // (Padding by "header height + offset" re-measured the whole page every frame
                                    // while scrolling: the jumping/flicker seen in every Cinema category.)
                                    // the header's scroll range, computed here with the same formula as
                                    // MugiHeaderScroll.maxPx so padding and placement always agree (reading
                                    // the shared value before it was set put the page one range too low)
                                    val density = androidx.compose.ui.platform.LocalDensity.current
                                    val fullTop = if (showModeBar) com.nuvio.app.readmode.modeBarHeight() else 0.dp
                                    val slimReserve = if (com.nuvio.app.mugi.MugiAether.on && com.nuvio.app.mugi.MugiWatch.selectorShown.value) 56.dp else 0.dp
                                    val rangeDp = if (showModeBar) (fullTop - WindowInsets.statusBars.asPaddingValues().calculateTopPadding() - slimReserve).coerceAtLeast(0.dp) else 0.dp
                                    val rangePx = with(density) { rangeDp.toPx() }
                                    androidx.compose.runtime.SideEffect { if (com.nuvio.app.readmode.MugiHeaderScroll.listRoomPx != rangePx) com.nuvio.app.readmode.MugiHeaderScroll.listRoomPx = rangePx }
                                    Modifier
                                        .padding(top = if (showModeBar) (fullTop - rangeDp).coerceAtLeast(0.dp) else 0.dp)
                                        .layout { measurable, constraints ->
                                            val placeable = measurable.measure(constraints)
                                            layout(placeable.width, placeable.height) {
                                                val range = rangePx
                                                // list-driven pages (Home, Anime / Drama) never move: their list leaves
                                                // the header's room itself and the header follows the list
                                                val y = if (com.nuvio.app.readmode.MugiHeaderScroll.listDriven) 0f
                                                    else (range + com.nuvio.app.readmode.MugiHeaderScroll.offsetPx).coerceIn(0f, range)
                                                placeable.place(0, y.toInt())
                                            }
                                        }
                                } else Modifier,
                            )
                            // MugiVerse: the header (and the Movies / TV or Anime switch) stays on top; the
                            // page is cut off right under it with a short soft fade, so only the rows you
                            // scroll are seen (nothing shows behind or between the header parts)
                            .then(
                                if (mugi && showModeBar) {
                                    Modifier
                                        .clipToBounds()
                                        .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                                        .drawWithContent {
                                            drawContent()
                                            val fade = 14.dp.toPx()
                                            drawRect(
                                                androidx.compose.ui.graphics.Brush.verticalGradient(
                                                    listOf(androidx.compose.ui.graphics.Color.Black, androidx.compose.ui.graphics.Color.Transparent),
                                                    startY = 0f, endY = fade,
                                                ),
                                                size = androidx.compose.ui.geometry.Size(size.width, fade),
                                                blendMode = androidx.compose.ui.graphics.BlendMode.DstOut,
                                            )
                                            // and out again behind the island: the page itself fades, so the purple behind it
                                            // stays (a painted fade was a black band; owner, Dec 27)
                                            val bar = com.nuvio.app.mugi.MugiBarSpace.height.value.toPx()
                                            if (com.nuvio.app.mugi.MugiBarSpace.pageFades.value && bar > 0f) {
                                                // pages that follow the header are placed lower: measure from the screen's bottom
                                                val range = com.nuvio.app.readmode.MugiHeaderScroll.listRoomPx
                                                val down = if (com.nuvio.app.readmode.MugiHeaderScroll.listDriven) 0f
                                                    else (range + com.nuvio.app.readmode.MugiHeaderScroll.offsetPx).coerceIn(0f, range)
                                                val bottom = size.height - down
                                                val from = bottom - bar - 40.dp.toPx()
                                                val solid = androidx.compose.ui.graphics.Color.Black
                                                drawRect(
                                                    androidx.compose.ui.graphics.Brush.verticalGradient(
                                                        0f to androidx.compose.ui.graphics.Color.Transparent, 0.41f to solid.copy(alpha = 0.83f), 0.70f to solid, 1f to solid,
                                                        startY = from, endY = bottom,
                                                    ),
                                                    topLeft = androidx.compose.ui.geometry.Offset(0f, from),
                                                    size = androidx.compose.ui.geometry.Size(size.width, size.height - from),
                                                    blendMode = androidx.compose.ui.graphics.BlendMode.DstOut,
                                                )
                                            }
                                        }
                                } else Modifier,
                            )
                            // the header already covers the status bar: pages under it don't add that space again
                            .then(if (mugi && showModeBar && selectedTab != AppScreenTab.Home && selectedTab != AppScreenTab.AniDrama) Modifier.consumeWindowInsets(WindowInsets.statusBars) else Modifier)
                            .then(if (mugi && showModeBar) Modifier.nestedScroll(com.nuvio.app.readmode.MugiHeaderScroll.connection) else if (selectedTab == AppScreenTab.Home && ReadModeBridge.isAvailable) Modifier.nestedScroll(ModeBarScroll.connection) else Modifier),
                    )
                    }
                }

                // Watch / Ani-drama / Read switch (Android app with Read mode only).
                androidx.compose.runtime.SideEffect {
                    // Shorts and MugiTube draw their own page over this one and keep the bar's own fade
                    com.nuvio.app.mugi.MugiBarSpace.pageFades.value = mugi && showModeBar && com.nuvio.app.mugi.MugiAppStyle.modern && com.nuvio.app.mugi.MugiAether.on && !inShorts && !inTube
                }
                if (showModeBar) {
                    androidx.compose.runtime.SideEffect {
                        com.nuvio.app.readmode.MugiHeaderScroll.listPageShown = selectedTab == AppScreenTab.Home || selectedTab == AppScreenTab.AniDrama
                    }
                    androidx.compose.runtime.LaunchedEffect(selectedTab) { ModeBarScroll.reset(); com.nuvio.app.readmode.MugiHeaderScroll.reset() }
                    // how far the header can scroll away: its full height (status bar included)
                    // (the status bar strip stays, so the clock never sits on top of posters)
                    // Aether categories stop at the slim bar (56dp) so it never covers the page
                    val aetherSlimReserve = if (mugi && com.nuvio.app.mugi.MugiAether.on && com.nuvio.app.mugi.MugiWatch.selectorShown.value) 56.dp else 0.dp
                    com.nuvio.app.readmode.MugiHeaderScroll.maxPx = with(androidx.compose.ui.platform.LocalDensity.current) {
                        (modeBarHeight() - WindowInsets.statusBars.asPaddingValues().calculateTopPadding() - aetherSlimReserve).toPx().coerceAtLeast(0f)
                    }
                    // Soft fade behind the switch; Home content scrolls underneath it.
                    // (not in Modern: the amethyst page shows under the clock; the black fade there was the dark strip
                    // at the top in owner video 39534)
                    if (!(mugi && com.nuvio.app.mugi.MugiAppStyle.modern)) ModeBarBackground()
                    if (fenrirStyleOn && !mugi) {
                        val fenrirSourcePicked by com.nuvio.app.readmode.FenrirSourceHome.selected.collectAsStateWithLifecycle()
                        com.nuvio.app.readmode.FenrirTopBackdrop(
                            withSourceLine = selectedTab == AppScreenTab.Home && fenrirSourcePicked != null,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .mugiHeaderShift(mugi).modeBarHideable(modeBarHiddenFraction(), modeBarHeight()),
                        )
                    }
                    if (mugi) {
                        val mugiArt = com.nuvio.app.mugi.rememberMugiArt()
                        // Watch's Home (not a CloudStream source's home): Movies / TV Shows in the header
                        val mugiSource by com.nuvio.app.readmode.FenrirSourceHome.selected.collectAsStateWithLifecycle()
                        val showKind = selectedTab == AppScreenTab.Home && mugiSource == null
                        val showAniPicker = selectedTab == AppScreenTab.AniDrama
                        androidx.compose.runtime.SideEffect {
                            com.nuvio.app.mugi.MugiWatch.selectorShown.value = showKind || showAniPicker ||
                                (selectedTab == AppScreenTab.Home && mugiSource != null && com.nuvio.app.mugi.MugiAether.on)
                        }
                        // the full header comes back only at the very top (user's choice); the slim bar covers the rest
                        androidx.compose.runtime.SideEffect { com.nuvio.app.readmode.MugiHeaderScroll.quickReturn = { false } }
                        com.nuvio.app.mugi.MugiTopBar(
                            // the world on screen (Search, My List and Settings keep Ani-Drama's pill too)
                            mode = if (selectedTab == AppScreenTab.AniDrama || mugiMode == com.nuvio.app.mugi.MugiMode.ANI_DRAMA) com.nuvio.app.mugi.MugiMode.ANI_DRAMA else com.nuvio.app.mugi.MugiMode.WATCH,
                            art = mugiArt,
                            onSourcePicked = { if (selectedTab != AppScreenTab.Home) onTabSelected(AppScreenTab.Home) },
                            // the header's gear: the same Settings screen as the bottom bar's tab
                            onSettings = { onTabSelected(AppScreenTab.Settings) },
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .mugiHeaderShift(mugi).modeBarHideable(modeBarHiddenFraction(), modeBarHeight())
                                .padding(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 2.dp),
                        )
                        // MugiVerse: also on Home while a CloudStream/Aniyomi source is picked, so its Sources button (and the
                        // categories) stay reachable — before, picking a source hid them and you couldn't get back to
                        // the Stremio add-on home (owner, Dec 13)
                        val sourceOnHome = selectedTab == AppScreenTab.Home && mugiSource != null
                        if ((showKind || showAniPicker || sourceOnHome) && com.nuvio.app.mugi.MugiAether.on) {
                            // Aether (Modern): Cinema | Library, Movies · TV Shows · Anime · Asian Drama, then Calendar | Catalogs | Sources
                            val kindNow by com.nuvio.app.mugi.MugiWatch.kind.collectAsStateWithLifecycle()
                            val regionNow by com.nuvio.app.mugi.MugiAniState.region.collectAsStateWithLifecycle()
                            val sectionChoices by com.nuvio.app.readmode.FenrirSourceSections.overrides.collectAsStateWithLifecycle()
                            val sourceSection = remember(sourceOnHome, mugiSource, sectionChoices) {
                                if (sourceOnHome) com.nuvio.app.readmode.FenrirSourceSections.ofId(mugiSource) else null
                            }
                            val category = when {
                                sourceSection == com.nuvio.app.readmode.FenrirSourceSections.Section.ANIME -> com.nuvio.app.mugi.MugiAether.Category.ANIME
                                sourceSection == com.nuvio.app.readmode.FenrirSourceSections.Section.DRAMA -> com.nuvio.app.mugi.MugiAether.Category.DRAMA
                                showAniPicker && regionNow == 0 -> com.nuvio.app.mugi.MugiAether.Category.ANIME
                                showAniPicker -> com.nuvio.app.mugi.MugiAether.Category.DRAMA
                                kindNow == com.nuvio.app.mugi.WatchKind.TV_SHOWS -> com.nuvio.app.mugi.MugiAether.Category.TV
                                else -> com.nuvio.app.mugi.MugiAether.Category.MOVIES
                            }
                            // the gold-hat sheet's Browse from lists the providers for this category
                            androidx.compose.runtime.SideEffect { com.nuvio.app.mugi.MugiBrowseFrom.category.value = category }
                            var aetherNotice by remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
                            var aetherSources by remember { androidx.compose.runtime.mutableStateOf(false) }
                            var aetherCalendar by remember { androidx.compose.runtime.mutableStateOf(false) }
                            if (aetherCalendar) {
                                com.nuvio.app.features.anidrama.CinemaCalendar(
                                    startWithDrama = category == com.nuvio.app.mugi.MugiAether.Category.DRAMA,
                                    startRegion = com.nuvio.app.mugi.MugiAniState.lastDrama,
                                    startKind = when (category) {
                                        com.nuvio.app.mugi.MugiAether.Category.MOVIES -> 0
                                        com.nuvio.app.mugi.MugiAether.Category.TV -> 1
                                        else -> null
                                    },
                                    onDismiss = { aetherCalendar = false },
                                    onPosterClick = tabActions.onPosterClick,
                                    onPosterLongClick = tabActions.onPosterLongClick,
                                )
                            }
                            if (aetherSources) {
                                com.nuvio.app.readmode.FenrirSourceSheet(
                                    section = if (category == com.nuvio.app.mugi.MugiAether.Category.ANIME || category == com.nuvio.app.mugi.MugiAether.Category.DRAMA)
                                        com.nuvio.app.readmode.FenrirSourceSections.Section.ANIME else com.nuvio.app.readmode.FenrirSourceSections.Section.CINEMA,
                                    onDismiss = { aetherSources = false },
                                    onPicked = { if (selectedTab != AppScreenTab.Home) onTabSelected(AppScreenTab.Home) },
                                )
                            }
                            androidx.compose.foundation.layout.Column(
                                Modifier
                                    .align(Alignment.TopStart)
                                    .mugiHeaderShift(mugi).modeBarHideable(modeBarHiddenFraction(), modeBarHeight())
                                    .fillMaxWidth()
                                    .padding(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + com.nuvio.app.mugi.MugiAether.environmentTop + com.nuvio.app.mugi.MugiHeaderSpace.extra.value),
                            ) {
                                // (no Cinema | Library row: the island's Library button switches, design handoff p.2)
                                fun toAnime(drama: Boolean) {
                                    com.nuvio.app.mugi.MugiAniState.region.value = if (drama) com.nuvio.app.mugi.MugiAniState.lastDrama else 0
                                    if (selectedTab != AppScreenTab.AniDrama && aniDramaAvailable) onTabSelected(AppScreenTab.AniDrama)
                                }
                                val onAnime = category == com.nuvio.app.mugi.MugiAether.Category.ANIME || category == com.nuvio.app.mugi.MugiAether.Category.DRAMA
                                com.nuvio.app.mugi.MugiTabsCard(
                                    category = category,
                                    onCategory = { c ->
                                        when (c) {
                                            com.nuvio.app.mugi.MugiAether.Category.MOVIES, com.nuvio.app.mugi.MugiAether.Category.TV -> {
                                                // Movies / TV Shows always means the Stremio add-on home again
                                                if (mugiSource != null) com.nuvio.app.readmode.FenrirSourceHome.select(null)
                                                com.nuvio.app.mugi.MugiWatch.kind.value =
                                                    if (c == com.nuvio.app.mugi.MugiAether.Category.TV) com.nuvio.app.mugi.WatchKind.TV_SHOWS else com.nuvio.app.mugi.WatchKind.MOVIES
                                                if (selectedTab != AppScreenTab.Home) onTabSelected(AppScreenTab.Home)
                                            }
                                            com.nuvio.app.mugi.MugiAether.Category.ANIME -> toAnime(false)
                                            com.nuvio.app.mugi.MugiAether.Category.DRAMA -> toAnime(true)
                                        }
                                    },
                                    source = if (sourceOnHome) mugiSource else null,
                                    // the house: this tab with everything together again
                                    onHome = {
                                        com.nuvio.app.mugi.MugiStremioHome.pick(null)
                                        if (sourceOnHome) {
                                            com.nuvio.app.readmode.FenrirSourceHome.select(null)
                                            if (onAnime) toAnime(category == com.nuvio.app.mugi.MugiAether.Category.DRAMA)
                                        }
                                    },
                                    onPick = { from, id ->
                                        com.nuvio.app.mugi.MugiSourcePills.open.value = null
                                        com.nuvio.app.mugi.MugiSourceUse.used(id)
                                        if (from == com.nuvio.app.mugi.MugiSourceKind.STREMIO) {
                                            com.nuvio.app.readmode.FenrirSourceHome.select(null)
                                            com.nuvio.app.mugi.MugiStremioHome.pick(id)
                                            if (onAnime) toAnime(category == com.nuvio.app.mugi.MugiAether.Category.DRAMA)
                                        } else {
                                            com.nuvio.app.mugi.MugiStremioHome.pick(null)
                                            com.nuvio.app.readmode.FenrirSourceHome.select(id)
                                            if (selectedTab != AppScreenTab.Home) onTabSelected(AppScreenTab.Home)
                                        }
                                    },
                                    onAll = { from ->
                                        com.nuvio.app.mugi.MugiSourcePills.open.value = null
                                        if (from == com.nuvio.app.mugi.MugiSourceKind.STREMIO) com.nuvio.app.readmode.FenrirSourcesHub.go(com.nuvio.app.readmode.FenrirSourcesHub.Screen.Stremio)
                                        else { com.nuvio.app.readmode.HatPickerMemory.sourcesOpen.value = true; aetherSources = true }
                                    },
                                )
                                androidx.compose.foundation.layout.Spacer(Modifier.height(com.nuvio.app.mugi.MugiAether.tabsGap))
                                // under the hero on pages that have one, here on the others
                                val tools: @Composable (Boolean) -> Unit = { onPage ->
                                    com.nuvio.app.mugi.MugiAether.ToolsRow(
                                        onPage = onPage,
                                    // the Cinema Calendar over any category (the category stays as it is)
                                    onCalendar = { aetherCalendar = true },
                                    // Sources moved to the gold hat button in the top row (design handoff p.6)
                                    onSources = null,
                                    // Movies / TV Shows: the catalog organizer (Nuvio Home's add-on catalogs)
                                    onCatalogs = if (showKind) ({ com.nuvio.app.mugi.MugiCatalogs.sheetOpen.value = true }) else null,
                                    // Movies / TV Shows: the sliders button holds the Browse feed and Genres
                                    // Anime / Asian Drama: Calendar, the list menu, and the audio or region filter.
                                    sliders = if (showKind) ({ m ->
                                        com.nuvio.app.mugi.MugiDiscover.SlidersButton(
                                            kindNow, m, onSources = { aetherSources = true },
                                        )
                                    }) else null,
                                    genres = if (showKind) ({ m -> com.nuvio.app.mugi.MugiDiscover.GenresPart(kindNow, m) }) else null,
                                    parts = if (!showKind && showAniPicker) {
                                        val drama = category == com.nuvio.app.mugi.MugiAether.Category.DRAMA
                                        listOf<@Composable (Modifier) -> Unit>(
                                            { m -> com.nuvio.app.mugi.MugiAether.AiringListsPart(drama, m) },
                                            { m -> com.nuvio.app.mugi.MugiAether.RegionPart(drama, m) },
                                        )
                                    } else emptyList(),
                                )
                                }
                                val drawTools by androidx.compose.runtime.rememberUpdatedState(tools)
                                androidx.compose.runtime.DisposableEffect(Unit) {
                                    val mine: @Composable () -> Unit = { drawTools(true) }
                                    com.nuvio.app.mugi.MugiPageTools.content = mine
                                    onDispose { if (com.nuvio.app.mugi.MugiPageTools.content === mine) com.nuvio.app.mugi.MugiPageTools.content = null }
                                }
                                if (!com.nuvio.app.mugi.MugiPageTools.onPage) tools(false)
                            }
                            if (showKind) {
                                val catalogsOpen by com.nuvio.app.mugi.MugiCatalogs.sheetOpen.collectAsStateWithLifecycle()
                                if (catalogsOpen) {
                                    com.nuvio.app.mugi.MugiCatalogs.Sheet(kind = kindNow, onDismiss = { com.nuvio.app.mugi.MugiCatalogs.sheetOpen.value = false })
                                }
                            }
                            run {
                                // the slim bar once the header has scrolled away: category, plus Catalogs where
                                // the category has add-on catalogs (Movies / TV Shows)
                                // takes over once the header has fully tucked away (it stops 56 dp short, exactly
                                // where this bar sits), and unrolls opaque from the top: no fade, so posters never
                                // show through it (same correction as the Library's compact header)
                                // (as soon as what's left of the header is no taller than the bar: no empty gap)
                                val slimPx = with(androidx.compose.ui.platform.LocalDensity.current) { 56.dp.toPx() }
                                com.nuvio.app.readmode.MugiHeaderScroll.slimPx = slimPx
                                val collapsed = com.nuvio.app.readmode.MugiHeaderScroll.underSlim()
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = collapsed,
                                    // swap instantly at one point (owner's recording 38704 @8.3 s: a 140 ms shrink left the
                                    // slim bar over the returning header, so Catalogs showed twice)
                                    enter = androidx.compose.animation.EnterTransition.None,
                                    exit = androidx.compose.animation.ExitTransition.None,
                                    modifier = Modifier.align(Alignment.TopStart),
                                ) {
                                    com.nuvio.app.mugi.MugiCatalogs.SlimBar(
                                        label = category.label,
                                        onSourcePicked = { if (selectedTab != AppScreenTab.Home) onTabSelected(AppScreenTab.Home) },
                                        onCatalogs = if (showKind) ({ com.nuvio.app.mugi.MugiCatalogs.sheetOpen.value = true }) else null,
                                        parts = if (!showKind && showAniPicker) {
                                            val drama = category == com.nuvio.app.mugi.MugiAether.Category.DRAMA
                                            listOf<@Composable (Modifier) -> Unit>(
                                                { m -> com.nuvio.app.mugi.MugiAether.AiringListsPart(drama, m) },
                                                { m -> com.nuvio.app.mugi.MugiAether.RegionPart(drama, m) },
                                            )
                                        } else emptyList(),
                                    )
                                }
                            }
                            aetherNotice?.let { msg ->
                                androidx.compose.material3.AlertDialog(
                                    onDismissRequest = { aetherNotice = null },
                                    confirmButton = { androidx.compose.material3.TextButton(onClick = { aetherNotice = null }) { androidx.compose.material3.Text("OK") } },
                                    title = { androidx.compose.material3.Text("Calendar") },
                                    text = { androidx.compose.material3.Text(msg) },
                                )
                            }
                        } else if (showKind || showAniPicker) {
                            // Movies | TV Shows (Watch) or the category picker (Ani-Drama), on its own row under the header
                            Box(
                                Modifier
                                    .align(Alignment.TopStart)
                                    .mugiHeaderShift(mugi).modeBarHideable(modeBarHiddenFraction(), modeBarHeight())
                                    .fillMaxWidth()
                                    .padding(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 92.dp + com.nuvio.app.mugi.MugiHeaderSpace.extra.value)
                                    .height(46.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (showAniPicker) {
                                    val region by com.nuvio.app.mugi.MugiAniState.region.collectAsStateWithLifecycle()
                                    com.nuvio.app.mugi.AniDramaKindSelector(
                                        selectedIndex = region,
                                        onSelected = {
                                            if (it != 0) com.nuvio.app.mugi.MugiAniState.lastDrama = it
                                            com.nuvio.app.mugi.MugiAniState.region.value = it
                                        },
                                    )
                                } else {
                                    val kind by com.nuvio.app.mugi.MugiWatch.kind.collectAsStateWithLifecycle()
                                    com.nuvio.app.mugi.WatchKindSelector(
                                        value = kind,
                                        onChange = { com.nuvio.app.mugi.MugiWatch.kind.value = it },
                                        // Modern: across the width like the reference; Voyage: the centred capsule
                                        modifier = if (com.nuvio.app.mugi.MugiAppStyle.modern) Modifier.fillMaxWidth() else Modifier.width(260.dp),
                                    )
                                }
                            }
                        }
                        // Modern: the picked source as a big page title under the header (owner Dec 17);
                        // Voyage keeps the small line beside the logo
                        // (owner, Jan 2: in Modern the source's own pill says where you are, so no big title over the page)
                        val sourceTitle = false
                        androidx.compose.runtime.SideEffect { com.nuvio.app.readmode.MugiSourceTitleSpace.shown.value = sourceTitle }
                        if (sourceTitle) {
                            com.nuvio.app.readmode.MugiSourceTitle(
                                onPicked = { if (selectedTab != AppScreenTab.Home) onTabSelected(AppScreenTab.Home) },
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .mugiHeaderShift(mugi).modeBarHideable(modeBarHiddenFraction(), modeBarHeight())
                                    .fillMaxWidth()
                                    .padding(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 2.dp + 76.dp + com.nuvio.app.mugi.MugiHeaderSpace.extra.value),
                            )
                        } else if (selectedTab == AppScreenTab.Home && !com.nuvio.app.mugi.MugiAppStyle.modern) {
                            com.nuvio.app.readmode.FenrirSourcePillOverlay(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .mugiHeaderShift(mugi).modeBarHideable(modeBarHiddenFraction(), modeBarHeight())
                                    .padding(
                                        top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 2.dp + 62.dp,
                                        start = 150.dp,
                                        end = 100.dp,
                                    ),
                            )
                        }
                    } else if (fenrirStyleOn) {
                        com.nuvio.app.readmode.FenrirTopBar(
                            selected = if (selectedTab == AppScreenTab.AniDrama) FenrirMode.AniDrama else FenrirMode.Watch,
                            onWatch = { onTabSelected(AppScreenTab.Home) },
                            onAniDrama = if (aniDramaAvailable) {
                                { onTabSelected(AppScreenTab.AniDrama) }
                            } else null,
                            onSearch = { onTabSelected(AppScreenTab.Search) },
                            hazeState = navBarHazeState,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .mugiHeaderShift(mugi).modeBarHideable(modeBarHiddenFraction(), modeBarHeight())
                                .padding(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 14.dp),
                        )
                        // The picked CloudStream source as a subtitle under the FENRIR WATCH wordmark. Drawn
                        // separately so the top bar keeps its height and its buttons stay put.
                        if (selectedTab == AppScreenTab.Home) {
                            com.nuvio.app.readmode.FenrirSourcePillOverlay(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .mugiHeaderShift(mugi).modeBarHideable(modeBarHiddenFraction(), modeBarHeight())
                                    .padding(
                                        top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 14.dp + 38.dp,
                                        start = 18.dp,
                                        end = 140.dp,
                                    ),
                            )
                        }
                    } else ReadModeSwitch(
                        hazeState = navBarHazeState,
                        selected = if (selectedTab == AppScreenTab.AniDrama) FenrirMode.AniDrama else FenrirMode.Watch,
                        onWatch = { onTabSelected(AppScreenTab.Home) },
                        onAniDrama = if (aniDramaAvailable) {
                            { onTabSelected(AppScreenTab.AniDrama) }
                        } else null,
                        modifier = Modifier
                            .align(if (isTabletLayout) Alignment.TopStart else Alignment.TopCenter)
                            .mugiHeaderShift(mugi).modeBarHideable(modeBarHiddenFraction(), modeBarHeight())
                            .padding(
                                top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 10.dp,
                                start = if (isTabletLayout) 16.dp else 0.dp,
                            ),
                    )
                }

                if (isTabletLayout && !useNativeBottomTabs && !fenrirBar) {
                    val tabletNavBarScrollState = remember { NuvioNavBarScrollState().apply { collapse() } }
                    FloatingNavigationBar(
                        modifier = Modifier.align(Alignment.TopCenter).widthIn(max = 416.dp),
                        scrollState = tabletNavBarScrollState,
                        hazeState = navBarHazeState,
                        contentPadding = PaddingValues(
                            top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 10.dp,
                            bottom = 8.dp,
                        ),
                        compactSize = true,
                        items = floatingNavigationItems,
                        glowEnabled = navBarGlowEnabled,
                    )
                }

                if (!fenrirBar && !isTabletLayout && !useNativeBottomTabs && navBarStyleSetting != NavBarStyle.CLASSIC) {
                    when (navBarStyleSetting) {
                        NavBarStyle.EXPANDED -> navBarScrollState.expand()
                        NavBarStyle.COMPACT -> navBarScrollState.collapse()
                        else -> {}
                    }
                    FloatingNavigationBar(
                        modifier = Modifier.align(Alignment.BottomCenter),
                        scrollState = navBarScrollState,
                        hazeState = navBarHazeState,
                        items = floatingNavigationItems,
                        glowEnabled = navBarGlowEnabled,
                    )
                }

                // over the page (which fades out behind the bar) and never over Shorts or MugiTube
                if (mugi && !shortsShown && !tubeShown) com.nuvio.app.mugi.MugiToTopButton(
                    Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = (com.nuvio.app.mugi.MugiBarSpace.height.value.takeIf { it > 0.dp } ?: 100.dp) + 12.dp),
                    com.nuvio.app.mugi.MugiToTop.tabs,
                )
                if (shortsShown) com.nuvio.app.features.shorts.ShortsScreen()
                if (tubeShown) com.nuvio.app.features.tube.TubeScreen()

                if (mugi) {
                    androidx.compose.runtime.LaunchedEffect(selectedTab, shortsShown, tubeShown) { com.nuvio.app.readmode.FenrirBarScroll.reset() }
                    val mugiArt = com.nuvio.app.mugi.rememberMugiArt()
                    val inAni = mugiMode == com.nuvio.app.mugi.MugiMode.ANI_DRAMA
                    val mugiHomeLabel = stringResource(Res.string.compose_nav_home)
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .graphicsLayer {
                                translationY = islandHidden * 140.dp.toPx()
                                alpha = 1f - islandHidden
                            },
                    ) {
                        // Clear Water island + Eternal Lens; the round Library button beside it switches to the Library
                        val mugiSwitch: (com.nuvio.app.mugi.MugiMode) -> Unit = { picked ->
                            when (picked) {
                                // Cinema stays alive behind the Library (REORDER_TO_FRONT): tab and scroll are kept
                                com.nuvio.app.mugi.MugiMode.READ -> ReadModeBridge.openRead?.invoke()
                                else -> {
                                    val target = com.nuvio.app.mugi.mugiReturnTab(picked, mugiMode, selectedTab, mugiLastTab[picked])
                                    mugiMode = picked
                                    if (target != null) onTabSelected(target)
                                }
                            }
                        }
                        val mugiItemsFor: (com.nuvio.app.mugi.MugiMode) -> List<com.nuvio.app.mugi.MugiNavItem> = { m ->
                            val ani = m == com.nuvio.app.mugi.MugiMode.ANI_DRAMA
                            val here = m == mugiMode
                            val home = here && (selectedTab == AppScreenTab.Home || selectedTab == AppScreenTab.AniDrama)
                            // in Tube: one of its own pages, from any tab
                            val tube: (com.nuvio.app.features.tube.TubeNav.Page) -> Unit = { page ->
                                if (tubeShown) com.nuvio.app.features.tube.TubeNav.go(page)
                                else {
                                    com.nuvio.app.features.tube.TubeNav.page.value = page
                                    onTabSelected(if (ani && aniDramaAvailable) AppScreenTab.AniDrama else AppScreenTab.Home)
                                }
                            }
                            val shorts: (com.nuvio.app.features.shorts.ShortsNav.Page) -> Unit = { page ->
                                if (shortsShown) com.nuvio.app.features.shorts.ShortsNav.go(page)
                                else {
                                    com.nuvio.app.features.shorts.ShortsNav.page.value = page
                                    onTabSelected(if (ani && aniDramaAvailable) AppScreenTab.AniDrama else AppScreenTab.Home)
                                }
                            }
                            if (inShorts) com.nuvio.app.features.shorts.ShortsNav.Page.entries.map { page ->
                                com.nuvio.app.mugi.MugiNavItem(
                                    label = page.label,
                                    selected = home && shortsPage == page,
                                    onClick = { shorts(page) },
                                    icon = when (page) {
                                        com.nuvio.app.features.shorts.ShortsNav.Page.HOME -> Icons.Filled.Home
                                        com.nuvio.app.features.shorts.ShortsNav.Page.HISTORY -> Icons.Rounded.History
                                        com.nuvio.app.features.shorts.ShortsNav.Page.SAVED -> Icons.Rounded.Bookmark
                                        com.nuvio.app.features.shorts.ShortsNav.Page.SITES -> Icons.Rounded.Language
                                    },
                                )
                            } else listOf(
                                com.nuvio.app.mugi.MugiNavItem(
                                    label = mugiHomeLabel,
                                    selected = home && (!inTube || tubePage == com.nuvio.app.features.tube.TubeNav.Page.HOME),
                                    onClick = {
                                        if (inTube) tube(com.nuvio.app.features.tube.TubeNav.Page.HOME)
                                        else onTabSelected(if (ani && aniDramaAvailable) AppScreenTab.AniDrama else AppScreenTab.Home)
                                    },
                                    icon = Icons.Filled.Home,
                                ),
                                com.nuvio.app.mugi.MugiNavItem(
                                    label = "Search",
                                    selected = if (inTube) home && tubePage == com.nuvio.app.features.tube.TubeNav.Page.SEARCH else here && selectedTab == AppScreenTab.Search,
                                    onClick = {
                                        if (inTube) tube(com.nuvio.app.features.tube.TubeNav.Page.SEARCH)
                                        else com.nuvio.app.mugi.mugiSearch(
                                            onSearchTab = { onTabSelected(AppScreenTab.Search) },
                                            inWatch = !ani,
                                            onWatchHome = { if (selectedTab != AppScreenTab.Home) onTabSelected(AppScreenTab.Home) },
                                        )
                                    },
                                    icon = Icons.Rounded.Search,
                                ),
                            ) + if (inTube) listOf(
                                // MugiTube's own (owner, Dec 24): Profile is about the whole app and stays in the other worlds
                                com.nuvio.app.mugi.MugiNavItem(
                                    label = "History",
                                    selected = home && tubePage == com.nuvio.app.features.tube.TubeNav.Page.HISTORY,
                                    onClick = { tube(com.nuvio.app.features.tube.TubeNav.Page.HISTORY) },
                                    icon = Icons.Rounded.History,
                                ),
                                com.nuvio.app.mugi.MugiNavItem(
                                    label = "Saved",
                                    selected = home && tubePage == com.nuvio.app.features.tube.TubeNav.Page.SAVED,
                                    onClick = { tube(com.nuvio.app.features.tube.TubeNav.Page.SAVED) },
                                    icon = Icons.Rounded.Bookmark,
                                ),
                            ) else listOf(
                                com.nuvio.app.mugi.MugiNavItem(
                                    label = "My List",
                                    selected = here && selectedTab == AppScreenTab.Library,
                                    onClick = { onTabSelected(AppScreenTab.Library) },
                                    icon = Icons.Rounded.Bookmark,
                                ),
                                com.nuvio.app.mugi.MugiNavItem(
                                    label = "Profile",
                                    selected = here && selectedTab == AppScreenTab.Settings,
                                    onClick = { onTabSelected(AppScreenTab.Settings) },
                                    icon = Icons.Rounded.Person,
                                    friendsDot = true,
                                ),
                            )
                        }
                        com.nuvio.app.mugi.ClearWaterBar(
                            mode = mugiMode,
                            art = mugiArt,
                            rowFor = { com.nuvio.app.mugi.ClearWaterRow(it, mugiItemsFor(it)) },
                            canEnter = {
                                when (it) {
                                    com.nuvio.app.mugi.MugiMode.ANI_DRAMA -> aniDramaAvailable
                                    com.nuvio.app.mugi.MugiMode.READ -> ReadModeBridge.isAvailable
                                    else -> true
                                }
                            },
                            onModeSettled = mugiSwitch,
                            popoverOpen = mugiMenuOpen,
                            onPopoverChange = { mugiMenuOpen = it },
                            extras = listOf(
                                com.nuvio.app.mugi.MugiMenuAction(
                                    label = "Assistant",
                                    icon = Icons.Rounded.AutoAwesome,
                                    onClick = { com.nuvio.app.assistant.AssistantController.show() },
                                ),
                            ),
                        )
                    }
                } else if (fenrirBar) {
                    androidx.compose.runtime.LaunchedEffect(selectedTab) { com.nuvio.app.readmode.FenrirBarScroll.reset() }
                    // Slides down out of sight while scrolling down; back when scrolling up.
                    val islandHidden by androidx.compose.animation.core.animateFloatAsState(
                        targetValue = if (com.nuvio.app.readmode.FenrirBarScroll.visible) 0f else 1f,
                        animationSpec = androidx.compose.animation.core.tween(260),
                        label = "fenrirIslandHidden",
                    )
                    // Zangetsu-style liquid glass bar with Fenrir's tabs.
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .graphicsLayer {
                                translationY = islandHidden * 140.dp.toPx()
                                alpha = 1f - islandHidden
                            },
                    ) {
                        com.nuvio.app.readmode.FenrirLiquidNavBar(
                            items = fenrirNavItems,
                            hazeState = navBarHazeState,
                        )
                    }
                }

                }

                // Atlas (opened by the compass in Cinema, Modern)
                val atlasOpen by com.nuvio.app.features.atlas.AtlasNav.open.collectAsStateWithLifecycle()
                if (atlasOpen) {
                    com.nuvio.app.features.atlas.AtlasScreen(
                        onDismiss = { com.nuvio.app.features.atlas.AtlasNav.closedByUser() },
                        onOpen = tabActions.onPosterClick,
                    )
                }
                // Worlds: Watch, Read, Shorts and Tube as cards (above the page and the bottom bar)
                if (mugi && com.nuvio.app.mugi.MugiAether.on) {
                    com.nuvio.app.mugi.MugiWorldsHost(
                        page = worldsPage,
                        onContinue = tabActions.onContinueWatchingClick,
                        onShow = { picked ->
                            com.nuvio.app.mugi.MugiWorlds.show(picked)
                            if (picked == com.nuvio.app.mugi.MugiWorld.SHORTS) com.nuvio.app.features.shorts.ShortsNav.page.value = com.nuvio.app.features.shorts.ShortsNav.Page.HOME
                            if (picked == com.nuvio.app.mugi.MugiWorld.TUBE) com.nuvio.app.features.tube.TubeNav.page.value = com.nuvio.app.features.tube.TubeNav.Page.HOME
                            // from Search, My List or Profile: a picked world opens on its own home
                            if (selectedTab != AppScreenTab.Home && selectedTab != AppScreenTab.AniDrama) {
                                onTabSelected(if (mugiMode == com.nuvio.app.mugi.MugiMode.ANI_DRAMA && aniDramaAvailable) AppScreenTab.AniDrama else AppScreenTab.Home)
                            }
                        },
                    )
                }
                // MugiVerse timer: its page (from "Where to?") and the quiet "Time is up" line
                com.nuvio.app.mugi.timer.MugiTimerHost()
                // Atlas expansion: Universe Explorer, Story Bridge, Story Memory, Catch-Up Planner, Release Radar
                com.nuvio.app.features.atlas.expansion.AtlasExpansionHost(onOpen = tabActions.onPosterClick)
                // Fenrir assistant panel (drawn above everything else).
                com.nuvio.app.assistant.AssistantSheetHost()
                // Settings → Sources and the Home menu's "Manage sources" / "+".
                com.nuvio.app.readmode.FenrirSourcesHubHost()
                // ✨ For you panel.
                com.nuvio.app.readmode.FenrirForYouHost(onOpen = { meta -> tabActions.onPosterClick?.invoke(meta) })
                // Tap a ★ badge on a poster: why it's rated that way + reviews.
                com.nuvio.app.readmode.FenrirWatchRatingHost()
                // MugiVerse voyage screens (Continue, Captain's Log, Bounties, Offline Voyage, Surprise Me).
                com.nuvio.app.voyage.VoyageHost(
                    com.nuvio.app.voyage.VoyageActions(
                        onPosterClick = tabActions.onPosterClick,
                        onContinueWatchingClick = tabActions.onContinueWatchingClick,
                        onDownloadsClick = tabActions.onDownloadsClick,
                    ),
                )
            }
        }
    }
}


/** MugiVerse: moves a header piece up with the page as it scrolls away (see MugiHeaderScroll). */
@androidx.compose.runtime.Composable
private fun Modifier.mugiHeaderShift(mugi: Boolean): Modifier {
    if (!mugi) return this
    if (!com.nuvio.app.mugi.MugiAether.on) return this.graphicsLayer {
        val off = com.nuvio.app.readmode.MugiHeaderScroll.offsetPx
        val max = com.nuvio.app.readmode.MugiHeaderScroll.maxPx
        translationY = off
        // Voyage: fades as it goes, so nothing of it is left behind the clock
        alpha = if (max > 0f) (1f + off / max).coerceIn(0f, 1f) else 1f
    }
    // Modern: stays fully opaque (no ghosted half-faded header over the page) and is cut off at the
    // status bar, so its icons never pass under the clock; the compact bar takes over at the top
    val statusPx = with(androidx.compose.ui.platform.LocalDensity.current) {
        WindowInsets.statusBars.asPaddingValues().calculateTopPadding().toPx()
    }
    return this
        .graphicsLayer { translationY = com.nuvio.app.readmode.MugiHeaderScroll.offsetPx }
        .drawWithContent {
            // the slim bar is see-through and stands in for the header: nothing of the header may show behind it
            if (com.nuvio.app.mugi.MugiWatch.selectorShown.value && com.nuvio.app.readmode.MugiHeaderScroll.underSlim()) return@drawWithContent
            val off = com.nuvio.app.readmode.MugiHeaderScroll.offsetPx
            val top = (statusPx - off).coerceAtLeast(0f)
            if (off >= 0f) drawContent() else clipRect(top = top) { this@drawWithContent.drawContent() }
        }
}
