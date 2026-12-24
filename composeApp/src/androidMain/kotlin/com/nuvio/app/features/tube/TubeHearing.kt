package com.nuvio.app.features.tube

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * "Right away" (owner-approved mockup, Dec 24): hears that the YouTube app got a notification. Switched off in the app's
 * manifest until you turn it on, and Android then still asks you. Notifications of every other app are passed over by
 * name, before anything in them is read; nothing is kept or sent.
 */
class TubeHearing : NotificationListenerService() {
    private var scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    /** What was heard last: an app posts the same one again when it changes a detail. */
    private val lately = ArrayDeque<String>()

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null || sbn.packageName != YOUTUBE) return
        val n = sbn.notification ?: return
        // the player's own controls, downloads, and the line that only holds others together
        if (sbn.isOngoing || n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        if (n.category == Notification.CATEGORY_TRANSPORT || n.category == Notification.CATEGORY_PROGRESS || n.extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) return
        val words = listOf(Notification.EXTRA_TITLE, Notification.EXTRA_TITLE_BIG, Notification.EXTRA_TEXT, Notification.EXTRA_BIG_TEXT, Notification.EXTRA_SUMMARY_TEXT)
            .mapNotNull { runCatching { n.extras.getCharSequence(it)?.toString()?.trim() }.getOrNull() }.filter { it.isNotEmpty() }.distinct()
        if (words.isEmpty()) return
        val same = words.joinToString("\n")
        if (same in lately) return
        lately.addLast(same)
        if (lately.size > 30) lately.removeFirst()
        val key = sbn.key
        scope.launch {
            try {
                if (TubeNotices.heard(words) && TubeStore.state.value.alertsHide) cancelNotification(key)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // YouTube's own notification is still there
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private companion object { const val YOUTUBE = "com.google.android.youtube" }
}
