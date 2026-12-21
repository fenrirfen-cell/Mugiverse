package com.nuvio.app.features.party

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

/** The legacy Nuvio Watch Party stays off in every build and sends no request. */
class LegacyWatchPartyOffTest {
    @Test
    fun switchIsOff() = assertFalse(LEGACY_WATCH_PARTY_ENABLED)

    @Test
    fun enabledCheckMakesNoRequest() = runTest { assertFalse(PartyApi.enabled()) }

    @Test
    fun previewRefusedBeforeAnyRequest() = runTest {
        assertFailsWith<IllegalStateException> { PartyApi.preview("ABCDEF") }
    }
}
