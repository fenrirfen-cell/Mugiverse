package com.nuvio.app.features.tracking

import com.nuvio.app.features.mdblist.MdbListConfig
import com.nuvio.app.features.simkl.SimklConfig
import com.nuvio.app.features.trakt.TraktConfig
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * "Use your own tracker key". Public builds ship without Trakt / Simkl / MDBList keys, so the
 * user can paste their own. A key the user entered wins; otherwise the build constant is used.
 * Keys are per device (not per profile), stored encrypted on Android, and never part of any
 * backup or export.
 */
enum class TrackerKeyField(internal val storageKey: String) {
    TRAKT_CLIENT_ID("trakt_client_id"),
    TRAKT_CLIENT_SECRET("trakt_client_secret"),
    SIMKL_CLIENT_ID("simkl_client_id"),
    MDBLIST_CLIENT_ID("mdblist_client_id"),
}

data class TrackerUserKeys(
    val values: Map<TrackerKeyField, String> = emptyMap(),
) {
    operator fun get(field: TrackerKeyField): String = values[field].orEmpty()

    fun has(field: TrackerKeyField): Boolean = get(field).isNotEmpty()
}

internal data class TraktClientCredentials(
    val clientId: String,
    val clientSecret: String,
) {
    /** Trakt apps made for PKCE have no secret, so the Client ID alone is enough; a secret is sent only if one exists. */
    val isComplete: Boolean get() = clientId.isNotEmpty()
}

/** Pasted keys often carry spaces or line breaks; client ids and secrets never contain whitespace. */
internal fun normalizeTrackerKey(value: String?): String =
    value.orEmpty().filterNot(Char::isWhitespace)

internal fun resolveTrackerKey(userValue: String?, buildValue: String): String =
    normalizeTrackerKey(userValue).ifEmpty { buildValue.trim() }

/**
 * Trakt needs a matching id + secret pair. As soon as the user entered either one, their pair is
 * used as a whole (never the user's id with the build's secret).
 */
internal fun resolveTraktCredentials(
    userClientId: String?,
    userClientSecret: String?,
    buildClientId: String,
    buildClientSecret: String,
): TraktClientCredentials {
    val userId = normalizeTrackerKey(userClientId)
    val userSecret = normalizeTrackerKey(userClientSecret)
    return if (userId.isNotEmpty() || userSecret.isNotEmpty()) {
        TraktClientCredentials(userId, userSecret)
    } else {
        TraktClientCredentials(buildClientId.trim(), buildClientSecret.trim())
    }
}

/** Platform storage for the user's own keys (encrypted on Android, device-wide). */
internal expect object TrackerKeyStorage {
    fun isReady(): Boolean
    fun load(key: String): String?
    fun save(key: String, value: String?)
}

object TrackerKeys {
    const val TRAKT_REDIRECT_URI: String = TraktConfig.REDIRECT_URI
    const val SIMKL_REDIRECT_URI: String = SimklConfig.REDIRECT_URI
    const val SIMKL_APP_NAME: String = SimklConfig.APP_NAME

    private val lock = SynchronizedObject()

    @kotlin.concurrent.Volatile
    private var loaded = false

    private val _userKeys = MutableStateFlow(TrackerUserKeys())

    /** The user's own keys; collect it to recompose when a key is saved or removed. */
    val userKeys: StateFlow<TrackerUserKeys>
        get() {
            ensureLoaded()
            return _userKeys.asStateFlow()
        }

    fun userKey(field: TrackerKeyField): String {
        ensureLoaded()
        return _userKeys.value[field]
    }

    fun hasUserKey(field: TrackerKeyField): Boolean = userKey(field).isNotEmpty()

    internal fun traktCredentials(): TraktClientCredentials = resolveTraktCredentials(
        userClientId = userKey(TrackerKeyField.TRAKT_CLIENT_ID),
        userClientSecret = userKey(TrackerKeyField.TRAKT_CLIENT_SECRET),
        buildClientId = TraktConfig.CLIENT_ID,
        buildClientSecret = TraktConfig.CLIENT_SECRET,
    )

    val traktClientId: String get() = traktCredentials().clientId

    val traktClientSecret: String get() = traktCredentials().clientSecret

    val simklClientId: String
        get() = resolveTrackerKey(userKey(TrackerKeyField.SIMKL_CLIENT_ID), SimklConfig.CLIENT_ID)

    val mdbListClientId: String
        get() = resolveTrackerKey(userKey(TrackerKeyField.MDBLIST_CLIENT_ID), MdbListConfig.CLIENT_ID)

    /**
     * Saves (or with a blank value removes) the user's keys. Returns true when anything changed, in
     * which case the caller must sign that tracker out.
     */
    internal fun setUserKeys(changes: Map<TrackerKeyField, String?>): Boolean {
        ensureLoaded()
        return synchronized(lock) {
            val current = _userKeys.value.values
            val next = current.toMutableMap()
            var changed = false
            changes.forEach { (field, raw) ->
                val value = normalizeTrackerKey(raw)
                if (value == current[field].orEmpty()) return@forEach
                changed = true
                if (value.isEmpty()) {
                    next.remove(field)
                    TrackerKeyStorage.save(field.storageKey, null)
                } else {
                    next[field] = value
                    TrackerKeyStorage.save(field.storageKey, value)
                }
            }
            if (changed) _userKeys.value = TrackerUserKeys(next.toMap())
            changed
        }
    }

    private fun ensureLoaded() {
        if (loaded) return
        // Before the platform storage is ready (very early start), fall back to the build keys and
        // try again on the next read instead of caching an empty result.
        if (!TrackerKeyStorage.isReady()) return
        synchronized(lock) {
            if (loaded) return@synchronized
            val values = TrackerKeyField.entries.mapNotNull { field ->
                val value = runCatching { TrackerKeyStorage.load(field.storageKey) }.getOrNull()
                    .let(::normalizeTrackerKey)
                value.takeIf(String::isNotEmpty)?.let { field to it }
            }.toMap()
            _userKeys.value = TrackerUserKeys(values)
            loaded = true
        }
    }
}
