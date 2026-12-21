package com.nuvio.app.readmode

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MugiQuietStartTest {
    @Test
    fun lockedLibraryAndWatchKeepTheActiveProfile() {
        assertTrue(MugiQuietStart.skip(requested = true, activeAsksPin = false, needsWelcome = false))
    }

    @Test
    fun pinProfileOrFirstRunStillAsks() {
        assertFalse(MugiQuietStart.skip(requested = true, activeAsksPin = true, needsWelcome = false))
        assertFalse(MugiQuietStart.skip(requested = true, activeAsksPin = false, needsWelcome = true))
        assertFalse(MugiQuietStart.skip(requested = false, activeAsksPin = false, needsWelcome = false))
    }
}
