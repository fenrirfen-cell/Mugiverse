package com.nuvio.app.mugi

import com.nuvio.app.AppScreenTab
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Switching modes keeps your place: Cinema's tab is only changed when the mode really changes. */
class MugiReturnTabTest {

    @Test
    fun backFromLibraryToTheSameModeChangesNothing() {
        // Cinema stayed on My List (Watch) while the Library was in front
        assertNull(mugiReturnTab(MugiMode.WATCH, MugiMode.WATCH, AppScreenTab.Library, AppScreenTab.Library))
        // even Home is not re-selected (that would scroll it to the top)
        assertNull(mugiReturnTab(MugiMode.WATCH, MugiMode.WATCH, AppScreenTab.Home, AppScreenTab.Home))
        assertNull(mugiReturnTab(MugiMode.ANI_DRAMA, MugiMode.ANI_DRAMA, AppScreenTab.Settings, null))
    }

    @Test
    fun readNeverPicksACinemaTab() {
        assertNull(mugiReturnTab(MugiMode.READ, MugiMode.WATCH, AppScreenTab.Home, AppScreenTab.Search))
    }

    @Test
    fun anotherModeOpensItsLastTabWithoutATimeLimit() {
        assertEquals(AppScreenTab.Library, mugiReturnTab(MugiMode.ANI_DRAMA, MugiMode.WATCH, AppScreenTab.Home, AppScreenTab.Library))
        assertEquals(AppScreenTab.Settings, mugiReturnTab(MugiMode.WATCH, MugiMode.ANI_DRAMA, AppScreenTab.AniDrama, AppScreenTab.Settings))
    }

    @Test
    fun anotherModeWithoutALastTabOpensItsHome() {
        assertEquals(AppScreenTab.AniDrama, mugiReturnTab(MugiMode.ANI_DRAMA, MugiMode.WATCH, AppScreenTab.Home, null))
        assertEquals(AppScreenTab.Home, mugiReturnTab(MugiMode.WATCH, MugiMode.ANI_DRAMA, AppScreenTab.AniDrama, AppScreenTab.AniDrama))
        assertEquals(AppScreenTab.AniDrama, mugiReturnTab(MugiMode.ANI_DRAMA, MugiMode.WATCH, AppScreenTab.Library, AppScreenTab.Home))
    }

    @Test
    fun theTabAlreadyShowingIsNotReselected() {
        // Search is shared by both modes: switching mode there keeps the search and its scroll
        assertNull(mugiReturnTab(MugiMode.ANI_DRAMA, MugiMode.WATCH, AppScreenTab.Search, AppScreenTab.Search))
    }
}
