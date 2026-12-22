package com.nuvio.app.friends

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.mugiverse.community.api.CommunityApi
import com.mugiverse.community.api.CommunityException
import com.mugiverse.community.keys.AndroidCommunityKeysFactory
import com.nuvio.app.MainActivity
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

/**
 * Friends notifications while the app is closed (owner's request, Dec 21). No push service: Android runs a small check
 * about every 15 minutes (its shortest interval; later while the phone sleeps). It asks for counts only, so it never
 * shows you as active, and the notification never carries a name, a title or a message.
 * Runs only after you signed in to Friends on this phone, and stops when you sign out or switch Friends off.
 */
internal object MugiFriendsNews {
    private const val PREFS = "mugi_friends_news"
    private const val WORK = "mugi_friends_news"
    private const val CHANNEL = "mugi_friends"
    private const val NOTIF_ID = 47_201
    const val EXTRA_OPEN = "mugi_open_friends"

    private val http by lazy { HttpClient(OkHttp) }
    // kept while the process lives, so most checks don't need a new sign-in; never written to storage
    private var session: Pair<String, CommunityApi>? = null

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** What you already know about (seen in the app, or already announced). */
    private fun seen(context: Context) = prefs(context).let { FriendsBadge(it.getInt("requests", 0), it.getInt("chats", 0), it.getInt("invites", 0)) }

    private fun setSeen(context: Context, b: FriendsBadge) =
        prefs(context).edit().putInt("requests", b.requests).putInt("chats", b.chats).putInt("invites", b.invites).apply()

    /** The app itself just counted while signed in on [profile]: remember that, and keep the background check on. */
    fun onCounted(context: Context, profile: String, counts: FriendsBadge) {
        if (prefs(context).getString("profile", null) != profile) prefs(context).edit().putString("profile", profile).apply()
        setSeen(context, counts)
        if (counts.total == 0) clear(context)
        val request = PeriodicWorkRequestBuilder<MugiFriendsNewsWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInitialDelay(15, TimeUnit.MINUTES)
            .build()
        runCatching { WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request) }
    }

    /** Signed out on [profile] (null: Friends switched off): no more checks for it. */
    fun stop(context: Context, profile: String?) {
        val p = prefs(context)
        val current = p.getString("profile", null) ?: return
        if (profile != null && profile != current) return
        p.edit().remove("profile").remove("requests").remove("chats").remove("invites").apply()
        session = null
        clear(context)
        runCatching { WorkManager.getInstance(context).cancelUniqueWork(WORK) }
    }

    fun clear(context: Context) = NotificationManagerCompat.from(context).cancel(NOTIF_ID)

    /** True once per phone: the first time Friends opens, Android's own question about notifications is shown. */
    fun shouldAsk(context: Context): Boolean {
        if (prefs(context).getBoolean("asked", false)) return false
        prefs(context).edit().putBoolean("asked", true).apply()
        return true
    }

    private suspend fun signIn(context: Context, profile: String): CommunityApi {
        val api = CommunityApi(FriendsConfig.SERVER_URL, http)
        val keys = AndroidCommunityKeysFactory { null }.forProfile(profile)
        val challenge = api.challenge("login")
        api.token = api.login(challenge.id, keys.publicKey(), keys.sign(challenge.message)).token
        session = profile to api
        return api
    }

    private suspend fun count(api: CommunityApi): FriendsBadge {
        val unread = api.unread()
        return FriendsBadge(requests = unread.requests, chats = unread.chats, invites = api.partyInvitations().size)
    }

    suspend fun check(context: Context) {
        if (FriendsConfig.SERVER_URL.isBlank()) return
        if (!FriendsSwitch.enabled.value) return stop(context, null)
        val profile = prefs(context).getString("profile", null) ?: return
        // on screen: the app shows its own dot and counts
        if (onScreen() || !NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        val counts = try {
            val open = session?.takeIf { it.first == profile }?.second
            try {
                count(open ?: signIn(context, profile))
            } catch (e: CommunityException) {
                if (e.status != 401 || open == null) throw e
                count(signIn(context, profile)) // the 12-hour session ended
            }
        } catch (e: CommunityException) {
            if (e.code == "no_account") stop(context, profile)
            return // offline or resting: the next check tries again
        }
        if (onScreen() || prefs(context).getString("profile", null) != profile) return
        val news = counts.newSince(seen(context))
        setSeen(context, counts)
        if (counts.total == 0) clear(context) else if (news.total > 0) show(context, counts)
    }

    private fun onScreen() = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)

    /** A planned Watch Party is about to start. Android may show it a few minutes late while the phone sleeps. */
    fun remind(context: Context, id: String, atMs: Long, text: String) {
        val wait = (atMs - System.currentTimeMillis()).coerceAtLeast(0)
        val request = androidx.work.OneTimeWorkRequestBuilder<MugiFriendsReminderWorker>()
            .setInitialDelay(wait, TimeUnit.MILLISECONDS).setInputData(androidx.work.workDataOf("text" to text)).build()
        runCatching { WorkManager.getInstance(context).enqueueUniqueWork("mugi_friends_$id", androidx.work.ExistingWorkPolicy.REPLACE, request) }
    }

    private fun show(context: Context, counts: FriendsBadge) = notify(context, NOTIF_ID, counts.notificationText)

    fun notify(context: Context, notificationId: Int, text: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, "Friends", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "New messages, friend requests and Watch Party invitations"
                },
            )
        }
        val open = Intent(context, MainActivity::class.java).putExtra(EXTRA_OPEN, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(com.nuvio.app.R.drawable.ic_notification_small)
            .setColor(0xFF5CC4F5.toInt())
            .setContentTitle("MugiVerse Friends")
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(context, notificationId, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(notificationId, notification) }
    }
}

internal class MugiFriendsReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val text = inputData.getString("text")
        if (text != null && FriendsSwitch.enabled.value && NotificationManagerCompat.from(applicationContext).areNotificationsEnabled()) {
            MugiFriendsNews.notify(applicationContext, 47_202, text)
        }
        return Result.success()
    }
}

internal class MugiFriendsNewsWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        try {
            MugiFriendsNews.check(applicationContext)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("MugiFriendsNews", "Check failed; trying again next time", e)
        }
        return Result.success()
    }
}
