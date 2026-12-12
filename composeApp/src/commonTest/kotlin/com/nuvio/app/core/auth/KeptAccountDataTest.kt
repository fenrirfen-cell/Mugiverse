package com.nuvio.app.core.auth

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** MugiVerse: a lost sign-in keeps the phone's data; only a different account signing in clears it. */
class KeptAccountDataTest {

    @Test
    fun nothingKeptMeansNothingToClear() {
        assertFalse(shouldWipeKeptDataOnSignIn(keptFor = null, signingInUserId = "user-a"))
    }

    @Test
    fun sameAccountSigningInAgainKeepsItsData() {
        assertFalse(shouldWipeKeptDataOnSignIn(keptFor = "user-a", signingInUserId = "user-a"))
    }

    @Test
    fun differentAccountSigningInClearsTheKeptData() {
        assertTrue(shouldWipeKeptDataOnSignIn(keptFor = "user-a", signingInUserId = "user-b"))
    }

    @Test
    fun unknownOwnerIsKeptRatherThanGuessed() {
        // data kept by a build that didn't record whose it was (e.g. right after updating from r700)
        assertFalse(shouldWipeKeptDataOnSignIn(keptFor = "unknown", signingInUserId = "user-a"))
    }

    @Test
    fun blankUserIdNeverClears() {
        assertFalse(shouldWipeKeptDataOnSignIn(keptFor = "user-a", signingInUserId = ""))
    }

    @Test
    fun buildWithoutServerSettingsIsNotConfigured() {
        assertFalse(accountServerConfigured(backendUrl = "", publishableKey = ""))
        assertFalse(accountServerConfigured(backendUrl = "https://example.supabase.co", publishableKey = " "))
        assertFalse(accountServerConfigured(backendUrl = "", publishableKey = "key"))
        assertTrue(accountServerConfigured(backendUrl = "https://example.supabase.co", publishableKey = "key"))
    }
}
