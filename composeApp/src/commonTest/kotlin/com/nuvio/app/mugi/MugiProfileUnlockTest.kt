package com.nuvio.app.mugi

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MugiProfileUnlockTest {
    @Test
    fun aSwitchOnlySkipsTheChooserRightAfterwards() {
        assertTrue(MugiProfileUnlock.skipStillValid(markedAt = 1_000, now = 5_000))
        assertFalse(MugiProfileUnlock.skipStillValid(markedAt = 1_000, now = 1_000 + MugiProfileUnlock.SKIP_WINDOW_MS + 1))
        assertFalse(MugiProfileUnlock.skipStillValid(markedAt = 0, now = 5_000)) // never marked
        assertFalse(MugiProfileUnlock.skipStillValid(markedAt = 9_000, now = 5_000)) // clock moved back
    }

    @Test
    fun outsideEntryPointsWaitForThePin() {
        assertTrue(MugiProfileUnlock.mustSendToChooser(unlocked = false, activeHasPin = true))
        assertFalse(MugiProfileUnlock.mustSendToChooser(unlocked = true, activeHasPin = true))
        assertFalse(MugiProfileUnlock.mustSendToChooser(unlocked = false, activeHasPin = false))
    }
}
