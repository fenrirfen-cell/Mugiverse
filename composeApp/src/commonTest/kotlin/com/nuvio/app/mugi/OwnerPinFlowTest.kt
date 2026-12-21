package com.nuvio.app.mugi

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Owner PIN creation as the dialogs drive it (rules + MugiLocalProfiles hooks), with an in-memory store. */
class OwnerPinFlowTest {
    private val pins = HashMap<String, String?>()
    private val created = ArrayList<String>()

    private fun install() {
        pins["owner"] = null
        MugiLocalProfiles.setPin = { id, pin -> pins[id] = pin }
        MugiLocalProfiles.createRecoveryCode = { "ABCD-EFGH-JKLM" }
        MugiLocalProfiles.list = {
            listOf(MugiLocalProfiles.Profile("owner", "You", "#7DD3FC", "OWNER", pins["owner"] != null)) +
                created.map { MugiLocalProfiles.Profile(it, it, "#FFFFFF", "ADULT", pins[it] != null) }
        }
        MugiLocalProfiles.create = { name, _, _ -> created += name; name }
    }

    @AfterTest
    fun reset() {
        MugiLocalProfiles.setPin = null
        MugiLocalProfiles.createRecoveryCode = null
        MugiLocalProfiles.list = null
        MugiLocalProfiles.create = null
        MugiLocalProfiles.pendingRecoveryCode.value = null
    }

    @Test
    fun fieldsKeepFourToEightDigitsOnly() {
        assertEquals("1234", MugiPinRules.clean("12a3 4"))
        assertEquals("12345678", MugiPinRules.clean("123456789"))
        assertTrue(MugiPinRules.valid("1234"))
        assertTrue(MugiPinRules.valid("12345678"))
        assertFalse(MugiPinRules.valid("123"))
    }

    @Test
    fun setPinEnabledOnlyForMatchingValidPins() {
        assertFalse(MugiPinRules.canSet("", ""))
        assertFalse(MugiPinRules.canSet("123", "123"))
        assertFalse(MugiPinRules.canSet("1234", "1235"))
        assertFalse(MugiPinRules.canSet("1234", ""))
        assertTrue(MugiPinRules.canSet("1234", "1234"))
        assertTrue(MugiPinRules.canSet("87654321", "87654321"))
    }

    @Test
    fun errorsNameTheirField() {
        assertEquals("New PIN: use 4–8 digits", MugiPinRules.newPinError("12"))
        assertNull(MugiPinRules.newPinError(""))
        assertNull(MugiPinRules.repeatError("1234", "12")) // still typing
        assertEquals("Repeat PIN doesn't match the new PIN", MugiPinRules.repeatError("1234", "1243"))
        assertNull(MugiPinRules.repeatError("1234", "1234"))
    }

    @Test
    fun ownerPinIsSavedWithRecoveryCodeAndAProfileCanBeAddedAfter() {
        install()
        assertFalse(MugiLocalProfiles.list!!.invoke().first { it.isOwner }.hasPin)
        MugiLocalProfiles.setOwnerPin("owner", "2468")
        assertEquals("2468", pins["owner"])
        assertTrue(MugiLocalProfiles.list!!.invoke().first { it.isOwner }.hasPin) // a fresh read sees the PIN
        assertNotNull(MugiLocalProfiles.pendingRecoveryCode.value)
        val id = MugiLocalProfiles.create!!.invoke("Sam", "#FFFFFF", false)
        assertEquals(2, MugiLocalProfiles.list!!.invoke().size)
        assertEquals("Sam", id)
    }
}
