package com.nuvio.app.readmode

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FenrirUpdatesTest {
    @Test
    fun onlyChannelReleasesAreUpdates() {
        assertTrue(FenrirUpdates.isChannelRelease("fenrir-1.1.0-beta.3-r649"))
        assertFalse(FenrirUpdates.isChannelRelease("test-atlas3-r701"))
        assertFalse(FenrirUpdates.isChannelRelease(null))
        assertFalse(FenrirUpdates.isChannelRelease(""))
    }

    @Test
    fun buildNumberStillReadFromBothKinds() {
        assertEquals(649, FenrirUpdates.buildOf("fenrir-1.1.0-beta.3-r649"))
        assertEquals(701, FenrirUpdates.buildOf("test-atlas3-r701"))
    }
}
