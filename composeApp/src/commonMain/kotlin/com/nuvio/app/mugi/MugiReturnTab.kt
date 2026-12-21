package com.nuvio.app.mugi

import com.nuvio.app.AppScreenTab

/**
 * Which Cinema tab to open when a mode switch lands on [want] (from the Library's Watch button, or
 * between Cinema's own modes). Returns null when the tab must not change: Cinema is already in
 * [want] (it stayed alive while the Library was in front), or the target is the tab already showing.
 * Selecting the tab that is already showing would scroll it to the top (or reset Settings), so
 * skipping it keeps the place, scroll and any open page exactly as they were.
 *
 * Otherwise: the tab last used in [want], or that mode's home when there is none. There is no
 * time limit any more (it used to fall back to home after a minute away).
 */
fun mugiReturnTab(
    want: MugiMode,
    currentMode: MugiMode,
    selectedTab: AppScreenTab,
    lastTab: AppScreenTab?,
): AppScreenTab? {
    if (want == MugiMode.READ || want == currentMode) return null
    val home = if (want == MugiMode.ANI_DRAMA) AppScreenTab.AniDrama else AppScreenTab.Home
    val target = if (lastTab == null || lastTab == AppScreenTab.Home || lastTab == AppScreenTab.AniDrama) home else lastTab
    return target.takeIf { it != selectedTab }
}
