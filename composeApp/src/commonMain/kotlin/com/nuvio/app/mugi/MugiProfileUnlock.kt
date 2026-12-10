package com.nuvio.app.mugi

/** MugiVerse: the profile-PIN rules for app starts, kept pure so they can be tested. */
object MugiProfileUnlock {
    /** How long after a PIN-verified switch the restarted app may skip "Who's exploring?". */
    const val SKIP_WINDOW_MS = 30_000L

    fun skipStillValid(markedAt: Long, now: Long): Boolean = markedAt > 0 && now - markedAt in 0..SKIP_WINDOW_MS

    /** A screen opened from outside before the chooser was passed goes to the chooser if the profile has a PIN. */
    fun mustSendToChooser(unlocked: Boolean, activeHasPin: Boolean): Boolean = !unlocked && activeHasPin
}
