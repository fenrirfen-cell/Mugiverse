package com.nuvio.app.features.settings

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

class SettingsBottomPaddingTest {
    @Test
    fun measuredIslandMinusNavigationInsetPlusGap() {
        assertEquals(100.dp, settingsIslandOverlayPadding(measuredBar = 142.dp, navInset = 48.dp))
    }

    @Test
    fun unmeasuredIslandUsesFallback() {
        assertEquals(132.dp, settingsIslandOverlayPadding(measuredBar = 0.dp, navInset = 24.dp))
    }

    @Test
    fun neverNegative() {
        assertEquals(0.dp, settingsIslandOverlayPadding(measuredBar = 10.dp, navInset = 40.dp))
    }
}
