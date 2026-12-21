package com.nuvio.app.mugi

/** MugiVerse: the profile-PIN rules for app starts, kept pure so they can be tested. */
object MugiProfileUnlock {
    /** How long after a PIN-verified switch the restarted app may skip "Who's exploring?". */
    const val SKIP_WINDOW_MS = 30_000L

    fun skipStillValid(markedAt: Long, now: Long): Boolean = markedAt > 0 && now - markedAt in 0..SKIP_WINDOW_MS

    /** A screen opened from outside before the chooser was passed goes to the chooser if the profile has a PIN. */
    fun mustSendToChooser(unlocked: Boolean, activeHasPin: Boolean): Boolean = !unlocked && activeHasPin

    /**
     * Does opening this profile ask for its PIN? Other profiles: whenever they have one. The owner may turn this off
     * ("Ask for my PIN when opening"): the PIN then guards only owner actions (adding, managing, deleting profiles).
     */
    fun pinToOpen(isOwner: Boolean, hasPin: Boolean, ownerAsksToOpen: Boolean): Boolean =
        hasPin && (!isOwner || ownerAsksToOpen)

    /** Owner may remove the owner PIN only while no Kids profile is on the phone (Kids must never reach grown-up profiles). */
    fun ownerMayRemovePin(isOwner: Boolean, hasPin: Boolean, kidsExist: Boolean): Boolean = isOwner && hasPin && !kidsExist

    /**
     * Adding or managing profiles: with no owner PIN, the app asks the owner to set one first, unless the owner removed
     * it on purpose (then those screens open directly; a Kids profile still can't be added while any grown-up profile,
     * the owner's included, has no PIN).
     */
    fun mustSetOwnerPinFirst(ownerHasPin: Boolean, ownerChoseNoPin: Boolean): Boolean = !ownerHasPin && !ownerChoseNoPin
}
