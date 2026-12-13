package com.nuvio.app.features.trakt

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TraktAuthStoragePayloadTest {
    @Test
    fun plainJsonFromOlderBuildsIsDetected() {
        assertTrue(isPlainTraktPayload("{\"accessToken\":\"x\"}"))
        assertTrue(isPlainTraktPayload("  {}"))
    }

    @Test
    fun encryptedValueIsNotPlain() {
        assertFalse(isPlainTraktPayload("aXY=.Y2lwaGVy"))
        assertFalse(isPlainTraktPayload(""))
    }
}
