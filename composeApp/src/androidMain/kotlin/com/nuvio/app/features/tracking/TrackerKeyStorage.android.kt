package com.nuvio.app.features.tracking

import android.content.Context
import android.content.SharedPreferences
import com.nuvio.app.core.storage.AndroidKeystoreCipher

/**
 * Device-wide (not per profile) and encrypted. The app has android:allowBackup="false", and this
 * file is not in any in-app backup/export, so the keys never leave the device.
 */
internal actual object TrackerKeyStorage {
    private const val PREFERENCES_NAME = "nuvio_tracker_keys"
    private const val KEY_ALIAS = "nuvio.tracker.keys.v1"

    private val cipher = AndroidKeystoreCipher(KEY_ALIAS)

    @Volatile
    private var preferences: SharedPreferences? = null

    fun initialize(context: Context) {
        preferences = context.applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    }

    actual fun isReady(): Boolean = preferences != null

    actual fun load(key: String): String? {
        val prefs = preferences ?: return null
        val stored = prefs.getString(key, null) ?: return null
        return runCatching { cipher.decrypt(stored) }
            .onFailure { prefs.edit().remove(key).apply() }
            .getOrNull()
    }

    actual fun save(key: String, value: String?) {
        val prefs = preferences ?: return
        if (value.isNullOrBlank()) {
            prefs.edit().remove(key).apply()
        } else {
            prefs.edit().putString(key, cipher.encrypt(value)).apply()
        }
    }
}
