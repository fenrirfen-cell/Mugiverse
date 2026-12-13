package com.nuvio.app.features.tracking

import com.nuvio.app.features.mdblist.MdbListTracker
import com.nuvio.app.features.profiles.MAX_PROFILES
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.simkl.SimklAuthRepository
import com.nuvio.app.features.trakt.TraktAuthRepository

/** Saving or removing a user key signs that tracker out (its tokens belong to the old key). */
object TrackerKeyActions {
    fun saveTrakt(clientId: String?, clientSecret: String?): Boolean {
        val changed = TrackerKeys.setUserKeys(
            mapOf(
                TrackerKeyField.TRAKT_CLIENT_ID to clientId,
                TrackerKeyField.TRAKT_CLIENT_SECRET to clientSecret,
            ),
        )
        if (changed) TraktAuthRepository.onClientKeysChanged(deviceProfileIds())
        return changed
    }

    fun saveSimkl(clientId: String?): Boolean {
        val changed = TrackerKeys.setUserKeys(mapOf(TrackerKeyField.SIMKL_CLIENT_ID to clientId))
        if (changed) {
            SimklAuthRepository.onClientKeysChanged(deviceProfileIds(), ProfileRepository.activeProfileId)
        }
        return changed
    }

    fun saveMdbList(clientId: String?): Boolean {
        val changed = TrackerKeys.setUserKeys(mapOf(TrackerKeyField.MDBLIST_CLIENT_ID to clientId))
        if (changed) MdbListTracker.onClientKeysChanged()
        return changed
    }

    private fun deviceProfileIds(): Set<Int> = trackerKeyProfileIds(
        activeProfileId = ProfileRepository.activeProfileId,
        knownProfileIds = ProfileRepository.state.value.profiles.map { it.profileIndex },
        maxProfiles = MAX_PROFILES,
    )
}

/** Every profile slot whose stored tracker sign-in must be dropped when a device-wide key changes. */
internal fun trackerKeyProfileIds(
    activeProfileId: Int,
    knownProfileIds: Iterable<Int>,
    maxProfiles: Int,
): Set<Int> = buildSet {
    addAll(1..maxProfiles)
    addAll(knownProfileIds)
    add(activeProfileId)
}
