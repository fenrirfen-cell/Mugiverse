package com.nuvio.app.features.trakt

internal expect object TraktAuthStorage {
    fun loadPayload(profileId: Int): String?
    fun savePayload(profileId: Int, payload: String)
    fun removeProfile(profileId: Int)
}

/** Older builds stored the Trakt sign-in as plain JSON; encrypted values never start with '{'. */
internal fun isPlainTraktPayload(value: String): Boolean = value.trimStart().startsWith("{")
