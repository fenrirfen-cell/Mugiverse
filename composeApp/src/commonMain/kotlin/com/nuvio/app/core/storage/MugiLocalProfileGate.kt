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

    /**
     * Safe Browse, set once at start from the active profile (a switch restarts the app).
     * Kids: no add-ons, plugins or scrapers at all (their content can't be age-checked, so it's
     * blocked rather than guessed). Others: adult-only add-ons and plugins stay hidden until the
     * owner turns adult content on for that profile.
     */
    @kotlin.concurrent.Volatile var isKids: Boolean = false
    @kotlin.concurrent.Volatile var adultAllowed: Boolean = false

    val pluginsAllowed: Boolean get() = !isKids

    /** Whether something flagged adult-only (Stremio `behaviorHints.adult`, CloudStream NSFW) may show. */
    fun allowsAdult(isAdult: Boolean): Boolean = !isAdult || (adultAllowed && !isKids)

    const val KIDS_BLOCKED = "Not available in Kids profiles"
    const val ADULT_HIDDEN = "Hidden by Safe Browse (adult only). The owner can allow it in Profile → Privacy & Safety."

    /** A stable number for a local profile id (kept clear of Nuvio's own profile numbers 1–6). */
    fun slotFor(id: String): Int = 1000 + (id.hashCode() and 0x7FFF)

    /** Account data endpoints (REST/RPC, storage, edge functions); sign-in itself stays allowed. */
    fun isAccountDataPath(encodedPath: String): Boolean =
        encodedPath.contains("/rest/v1/") || encodedPath.contains("/storage/v1/") || encodedPath.contains("/functions/v1/")
}
