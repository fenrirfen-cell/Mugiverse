package com.nuvio.app.features.tracking

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TrackerKeysTest {
    @Test
    fun userKeyWinsOverBuildKey() {
        assertEquals("mine", resolveTrackerKey("mine", "build"))
    }

    @Test
    fun blankUserKeyFallsBackToBuildKey() {
        assertEquals("build", resolveTrackerKey(null, "build"))
        assertEquals("build", resolveTrackerKey("  \n ", "build"))
        assertEquals("", resolveTrackerKey(null, ""))
    }

    @Test
    fun pastedKeyLosesWhitespace() {
        assertEquals("abc123", normalizeTrackerKey("  abc\n123 \t"))
    }

    @Test
    fun traktUsesBuildPairWhenUserEnteredNothing() {
        val credentials = resolveTraktCredentials(null, "", "buildId", "buildSecret")
        assertEquals(TraktClientCredentials("buildId", "buildSecret"), credentials)
        assertTrue(credentials.isComplete)
    }

    @Test
    fun traktNeverMixesUserIdWithBuildSecret() {
        val credentials = resolveTraktCredentials("myId", null, "buildId", "buildSecret")
        assertEquals(TraktClientCredentials("myId", ""), credentials)
        assertTrue(credentials.isComplete) // PKCE: a Client ID alone signs in
    }

    @Test
    fun traktUserPairIsComplete() {
        val credentials = resolveTraktCredentials(" myId ", "mySecret\n", "", "")
        assertEquals(TraktClientCredentials("myId", "mySecret"), credentials)
        assertTrue(credentials.isComplete)
    }

    @Test
    fun publicBuildWithoutKeysIsIncomplete() {
        assertFalse(resolveTraktCredentials(null, null, "", "").isComplete)
    }

    @Test
    fun userKeysReportPresence() {
        val keys = TrackerUserKeys(mapOf(TrackerKeyField.SIMKL_CLIENT_ID to "id"))
        assertTrue(keys.has(TrackerKeyField.SIMKL_CLIENT_ID))
        assertFalse(keys.has(TrackerKeyField.MDBLIST_CLIENT_ID))
        assertEquals("", keys[TrackerKeyField.MDBLIST_CLIENT_ID])
    }

    @Test
    fun keyChangeCoversEveryProfileSlot() {
        assertEquals(
            setOf(1, 2, 3, 9, 42),
            trackerKeyProfileIds(activeProfileId = 42, knownProfileIds = listOf(2, 9), maxProfiles = 3),
        )
    }

    @Test
    fun traktPkceAppNeedsNoSecret() {
        assertTrue(resolveTraktCredentials(null, null, "buildId", "").isComplete)
    }
}
