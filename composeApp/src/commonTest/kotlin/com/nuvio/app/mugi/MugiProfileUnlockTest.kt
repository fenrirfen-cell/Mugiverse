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

    @Test
    fun ownerCanSkipThePinWhenOpening() {
        assertTrue(MugiProfileUnlock.pinToOpen(isOwner = true, hasPin = true, ownerAsksToOpen = true))
        assertFalse(MugiProfileUnlock.pinToOpen(isOwner = true, hasPin = true, ownerAsksToOpen = false))
        // the owner's choice never unlocks other profiles
        assertTrue(MugiProfileUnlock.pinToOpen(isOwner = false, hasPin = true, ownerAsksToOpen = false))
        assertFalse(MugiProfileUnlock.pinToOpen(isOwner = false, hasPin = false, ownerAsksToOpen = true))
    }

    @Test
    fun ownerPinRemovalOnlyWithoutKids() {
        assertTrue(MugiProfileUnlock.ownerMayRemovePin(isOwner = true, hasPin = true, kidsExist = false))
        assertFalse(MugiProfileUnlock.ownerMayRemovePin(isOwner = true, hasPin = true, kidsExist = true))
        assertFalse(MugiProfileUnlock.ownerMayRemovePin(isOwner = false, hasPin = true, kidsExist = false))
    }

    @Test
    fun removedOnPurposeSkipsTheSetPinStep() {
        assertTrue(MugiProfileUnlock.mustSetOwnerPinFirst(ownerHasPin = false, ownerChoseNoPin = false))
        assertFalse(MugiProfileUnlock.mustSetOwnerPinFirst(ownerHasPin = false, ownerChoseNoPin = true))
        assertFalse(MugiProfileUnlock.mustSetOwnerPinFirst(ownerHasPin = true, ownerChoseNoPin = false))
    }
}
