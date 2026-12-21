package com.nuvio.app.features.tracking

import platform.Foundation.NSUserDefaults

/** Device-wide, same platform storage as the other iOS tracker settings. */
internal actual object TrackerKeyStorage {
    private const val PREFIX = "nuvio_tracker_key_"

    actual fun isReady(): Boolean = true

    actual fun load(key: String): String? =
        NSUserDefaults.standardUserDefaults.stringForKey(PREFIX + key)

    actual fun save(key: String, value: String?) {
        if (value.isNullOrBlank()) {
            NSUserDefaults.standardUserDefaults.removeObjectForKey(PREFIX + key)
        } else {
            NSUserDefaults.standardUserDefaults.setObject(value, forKey = PREFIX + key)
        }
    }
}
