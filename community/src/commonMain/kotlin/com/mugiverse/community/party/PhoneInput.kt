package com.mugiverse.community.party

import androidx.compose.runtime.Composable

/** Turns speech into text on the device itself (never a server). */
interface PhoneEars {
    fun start()
    /** Let go: the last words still arrive. */
    fun stop()
    fun cancel()
}

/**
 * Null when this device can't do it on its own: the mic button isn't shown then. [onWords] gets the words so far and
 * whether they're final; [onProblem] a short sentence for the person.
 */
@Composable
expect fun rememberPhoneEars(onWords: (text: String, done: Boolean) -> Unit, onProblem: (String) -> Unit): PhoneEars?

/** Better spellings from the device's own spelling checker for [word]; empty when it's fine or there is no checker. */
@Composable
expect fun rememberSpellings(word: String?): List<String>

/** The phone's back button or gesture, while this is on the screen. */
@Composable
expect fun OnBack(onBack: () -> Unit)
