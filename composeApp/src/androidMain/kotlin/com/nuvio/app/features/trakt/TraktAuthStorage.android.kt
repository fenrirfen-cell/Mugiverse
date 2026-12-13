package com.nuvio.app.features.trakt

import android.content.Context
import android.content.SharedPreferences
import co.touchlab.kermit.Logger
import com.nuvio.app.core.storage.AndroidKeystoreCipher
import com.nuvio.app.core.storage.ProfileScopedKey

/**
 * Trakt sign-in (tokens) per profile, encrypted with an Android Keystore AES-GCM key.
 * Older builds stored the JSON in plain text; such a value is read as-is once and rewritten
 * encrypted.
 */
internal actual object TraktAuthStorage {
    private const val preferencesName = "nuvio_trakt_auth"
    private const val payloadKey = "trakt_auth_payload"
    private const val keyAlias = "nuvio.trakt.credentials.v1"

    private val log = Logger.withTag("TraktAuthStorage")
    private val cipher = AndroidKeystoreCipher(keyAlias)

    private var preferences: SharedPreferences? = null

    fun initialize(context: Context) {
        preferences = context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)
    }

    actual fun loadPayload(profileId: Int): String? {
        val prefs = preferences ?: return null
        val key = ProfileScopedKey.of(payloadKey, profileId)
        val stored = prefs.getString(key, null) ?: return null
        if (isPlainTraktPayload(stored)) {
            // Migrate the plain JSON written by older builds.
            savePayload(profileId, stored)
            return stored
        }
        return runCatching { cipher.decrypt(stored) }
            .onFailure { error ->
                log.w { "Dropping unreadable Trakt sign-in: ${error.message}" }
                prefs.edit().remove(key).apply()
            }
            .getOrNull()
    }

    actual fun savePayload(profileId: Int, payload: String) {
        val prefs = preferences ?: return
        val value = runCatching { cipher.encrypt(payload) }
            .onFailure { error -> log.w { "Trakt sign-in kept unencrypted, Keystore failed: ${error.message}" } }
            .getOrDefault(payload)
        prefs.edit()
            .putString(ProfileScopedKey.of(payloadKey, profileId), value)
            .apply()
    }

    actual fun removeProfile(profileId: Int) {
        preferences
            ?.edit()
            ?.remove(ProfileScopedKey.of(payloadKey, profileId))
            ?.apply()
    }
}
