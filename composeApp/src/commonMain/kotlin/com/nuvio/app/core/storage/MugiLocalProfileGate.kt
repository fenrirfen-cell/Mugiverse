package com.nuvio.app.core.storage

/**
 * MugiVerse local profiles on the Watch side. When the app runs as a local profile other than the
 * owner (decided when the app starts; switching restarts the app), [localSlot] is that profile's
 * own number: every Watch store keyed by the active profile (library, Continue Watching, history,
 * collections, settings…) then uses its own keys, and requests to the Nuvio account's synced data
 * are blocked so nothing is read from or written into the owner's account.
 */
object MugiLocalProfileGate {
    @kotlin.concurrent.Volatile
    var localSlot: Int? = null

    val isLocalOnly: Boolean get() = localSlot != null

    /** A stable number for a local profile id (kept clear of Nuvio's own profile numbers 1–6). */
    fun slotFor(id: String): Int = 1000 + (id.hashCode() and 0x7FFF)

    /** Account data endpoints (REST/RPC, storage, edge functions); sign-in itself stays allowed. */
    fun isAccountDataPath(encodedPath: String): Boolean =
        encodedPath.contains("/rest/v1/") || encodedPath.contains("/storage/v1/") || encodedPath.contains("/functions/v1/")
}
