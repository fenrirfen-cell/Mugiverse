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
 * Friends notifications (owner's request, Dec 21; also while the app is open, Dec 25). Open: [whileOpen], a few seconds
 * after the app counted. Closed: Google brings it at once, with the friend's name and the words ([MugiFriendsPush]). Where
 * that doesn't work, Android runs a small check, a minute after you leave and then about every 5 minutes (later while the
 * phone sleeps); a 15 minute one always stays as a safety net. That check asks for counts only, so it never shows you as
 * active, and its notification carries no name, title or message.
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

    private const val SOON = "mugi_friends_soon"

    private fun newIn(context: Context, waiting: List<FriendsWaiting>): List<FriendsWaiting> {
        val p = prefs(context)
        return FriendsWaiting.news(waiting, p.getStringSet("told", null).orEmpty(), p.getLong("toldAt", 0))
            .filter { it.at > p.getLong("pushed:${it.key}", 0) } // Google already brought it
    }

    fun hasNews(context: Context, profile: String, counts: FriendsBadge, waiting: List<FriendsWaiting>): Boolean =
        prefs(context).getString("profile", null) == profile && (newIn(context, waiting).isNotEmpty() || counts.requests > seen(context).requests)

    /**
     * The app is open and just asked the server what's waiting. Returns what you haven't been told about, to become normal
     * notifications wherever you are in the app. The chat on the screen is not in [waiting].
     */
    @Synchronized
    fun whileOpen(context: Context, profile: String, counts: FriendsBadge, waiting: List<FriendsWaiting>): List<FriendsWaiting> {
        val p = prefs(context)
        if (p.getString("profile", null) != profile) {
            p.edit().apply { p.all.keys.filter { it.startsWith("pushed:") }.forEach { remove(it) } }
                .putString("profile", profile).remove("told").remove("toldAt").putInt("requests", 0).putInt("chats", 0).putInt("invites", 0).apply()
        }
        val news = newIn(context, waiting)
        val asked = counts.requests - seen(context).requests
        waiting.filter { it.key.startsWith("chat:") }.maxOfOrNull { it.at }?.let { knowUpTo(context, it) }
        p.edit().apply {
            putStringSet("told", waiting.map { it.mark }.toSet())
            // only what still waits needs remembering
            val keys = waiting.map { "pushed:${it.key}" }.toSet()
            p.all.keys.filter { it.startsWith("pushed:") && it !in keys && System.currentTimeMillis() - p.getLong(it, 0) > 60_000 }.forEach { remove(it) }
        }.apply()
        setSeen(context, counts)
        MugiFriendsNotes.keepOnly(context, waiting.map { it.key }.toSet())
        keepChecking(context)
        if (NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            if (asked > 0) MugiFriendsNotes.request(context, null)
            return news
        }
        // switched off for MugiVerse in Android: say it on the screen at least
        if (news.isNotEmpty() || asked > 0) com.nuvio.app.core.ui.NuvioToastController.show(counts.notificationText + ". It's in Friends.")
        return emptyList()
    }

    /** Google brought this one, and it's on the screen: neither the open app nor the small check says it again. */
    @Synchronized
    fun onPushed(context: Context, key: String, at: Long) {
        val p = prefs(context)
        val s = seen(context)
        // a chat that already waits isn't counted twice by the server either
        val again = p.getLong("pushed:$key", 0) > 0
        p.edit().putLong("pushed:$key", at).apply()
        if (key.startsWith("chat:")) knowUpTo(context, at)
        if (!again) setSeen(context, when {
            key.startsWith("chat:") -> s.copy(chats = s.chats + 1)
            key.startsWith("party:") -> s.copy(invites = s.invites + 1)
            else -> s.copy(requests = s.requests + 1)
        })
    }

    /** The profile whose Friends this phone hears about. */
    fun profile(context: Context): String? = prefs(context).getString("profile", null)

    /** You left the app: look again soon, not only in 15 minutes. Two names in turn, because a check can't replace itself. */
    fun soon(context: Context, minutes: Long = 1, after: String? = null) {
        if (!FriendsSwitch.enabled.value || prefs(context).getString("profile", null) == null || MugiFriendsPush.works(context)) return
        val name = if (after == "a") "b" else "a"
        val request = androidx.work.OneTimeWorkRequestBuilder<MugiFriendsNewsWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInitialDelay(minutes, TimeUnit.MINUTES).setInputData(androidx.work.workDataOf("soon" to name)).build()
        runCatching {
            val work = WorkManager.getInstance(context)
            if (after == null) work.cancelUniqueWork(SOON + "b")
            work.enqueueUniqueWork(SOON + name, androidx.work.ExistingWorkPolicy.REPLACE, request)
        }
    }

    fun closed(): Boolean = !onScreen()

    /** You read something in Friends on [profile]. Counting alone never makes a message known (owner's report, Dec 25). */
    @Synchronized
    fun onCounted(context: Context, profile: String, counts: FriendsBadge) {
        if (prefs(context).getString("profile", null) != profile) return
        setSeen(context, seen(context).atMost(counts))
        if (counts.total == 0) clear(context)
    }

    private fun keepChecking(context: Context) {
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
        MugiFriendsPush.forget(context, current)
        p.edit().clear().putBoolean("asked", p.getBoolean("asked", false)).apply()
        session = null
        clear(context)
        MugiFriendsNotes.cancelAll(context)
        runCatching { WorkManager.getInstance(context).run { cancelUniqueWork(WORK); cancelUniqueWork(SOON + "a"); cancelUniqueWork(SOON + "b") } }
    }

    fun clear(context: Context) = NotificationManagerCompat.from(context).cancel(NOTIF_ID)

    /** True once per phone: the first time Friends opens, Android's own question about notifications is shown. */
    fun shouldAsk(context: Context): Boolean {
        if (prefs(context).getBoolean("asked", false)) return false
        prefs(context).edit().putBoolean("asked", true).apply()
        return true
    }

    /** One thing with the server while the app is closed: answering from a notification, or signing this phone off. */
    suspend fun <T> withServer(context: Context, profile: String, block: suspend (CommunityApi) -> T): T {
        val open = session?.takeIf { it.first == profile }?.second
        return try {
            block(open ?: signIn(context, profile))
        } catch (e: CommunityException) {
            if (e.status != 401 || open == null) throw e
            block(signIn(context, profile)) // the 12-hour session ended
        }
    }

    private suspend fun signIn(context: Context, profile: String): CommunityApi {
        val api = CommunityApi(FriendsConfig.SERVER_URL, http)
        val keys = AndroidCommunityKeysFactory { null }.forProfile(profile)
        val challenge = api.challenge("login")
        api.token = api.login(challenge.id, keys.publicKey(), keys.sign(challenge.message)).token
        session = profile to api
        return api
    }

    private suspend fun count(api: CommunityApi): Pair<FriendsBadge, Long> {
        val unread = api.unread()
        return FriendsBadge(requests = unread.requests, chats = unread.chats, invites = api.partyInvitations().size) to unread.latest
    }

    /** You know about messages up to here. */
    private fun knowUpTo(context: Context, at: Long) = prefs(context).let { if (at > it.getLong("latest", 0L)) it.edit().putLong("latest", at).apply() }

    suspend fun check(context: Context) {
        if (FriendsConfig.SERVER_URL.isBlank()) return
        if (!FriendsSwitch.enabled.value) return stop(context, null)
        val profile = prefs(context).getString("profile", null) ?: return
        // on screen: the app shows its own dot and counts
        if (onScreen() || !NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        val (counts, latest) = try {
            withServer(context, profile) { count(it) }
        } catch (e: CommunityException) {
            if (e.code == "no_account") stop(context, profile)
            return // offline or resting: the next check tries again
        }
        if (onScreen() || prefs(context).getString("profile", null) != profile) return
        val news = counts.newSince(seen(context))
        // one more message in a chat that already waited
        val another = counts.chats > 0 && latest > prefs(context).getLong("latest", 0L)
        knowUpTo(context, latest)
        setSeen(context, counts)
        // all read on your other screen: the next message in the same chat counts as new again
        if (counts.total == 0) prefs(context).let { p -> p.edit().apply { p.all.keys.filter { it.startsWith("pushed:") }.forEach { remove(it) } }.apply() }
        if (counts.total == 0) clear(context) else if (news.total > 0 || another) {
            show(context, counts)
            prefs(context).edit().putLong("toldAt", System.currentTimeMillis()).apply()
        }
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

    fun channel(context: Context): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, "Friends", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "New messages, friend requests and Watch Party invitations"
                },
            )
        }
        return CHANNEL
    }

    fun notify(context: Context, notificationId: Int, text: String) {
        channel(context)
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
        // while the app stays closed
        inputData.getString("soon")?.let { if (MugiFriendsNews.closed()) MugiFriendsNews.soon(applicationContext, 5, it) }
        return Result.success()
    }
}
