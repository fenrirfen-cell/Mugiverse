package com.nuvio.app.friends

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import com.nuvio.app.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/**
 * Friends notifications with a name, the words and buttons (owner-approved mockup, Dec 25): answer a message right there,
 * or Join / Not now on an invitation. What the lock screen shows follows Android's own setting; hidden means hidden.
 */
internal object MugiFriendsNotes {
    private const val ID = 47_210
    private const val GROUP_ID = 47_211
    private const val GROUP = "mugi_friends_group"
    const val EXTRA_CHAT = "mugi_friends_chat"
    const val EXTRA_JOIN = "mugi_friends_join"
    const val EXTRA_HOST = "mugi_friends_host"
    const val EXTRA_TITLE = "mugi_friends_title"
    const val EXTRA_TEXT = "mugi_friends_text"
    const val EXTRA_PROFILE = "mugi_friends_profile"
    private const val EXTRA_ONCE = "mugi_friends_once"
    const val ACTION_ANSWER = "com.nuvio.app.friends.ANSWER"
    const val ACTION_NOT_NOW = "com.nuvio.app.friends.NOT_NOW"

    /** What a message says in one line. Spoilers stay covered; stickers and cards get words. */
    fun words(body: String?, card: String?, title: String?, sticker: Boolean, spoiler: Boolean): String = when {
        spoiler -> "Sent a message with a spoiler"
        card == "screen" -> if (title != null) "Is playing $title for you. Tap to watch" else "Wants to show you something. Tap to watch"
        card == "extensions" -> "Sent you their extensions"
        card == "recommend" -> if (title != null) "Recommends $title" else "Recommends something to you"
        card != null -> if (title != null) "Shared $title" else "Shared something with you"
        sticker -> "Sent a sticker"
        body.isNullOrBlank() -> "Sent you a message"
        else -> body
    }

    private fun open(context: Context, tag: String, extras: Intent.() -> Unit): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).putExtra(MugiFriendsNews.EXTRA_OPEN, true).putExtra(EXTRA_ONCE, System.nanoTime())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP).apply(extras)
        return PendingIntent.getActivity(context, tag.hashCode(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun button(context: Context, tag: String, action: String, changes: Boolean, extras: Intent.() -> Unit): PendingIntent {
        val intent = Intent(context, MugiFriendsButtons::class.java).setAction(action).apply(extras)
        // Android writes your answer into it, so that one has to stay changeable
        val flag = if (changes && Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else if (changes) 0 else PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(context, tag.hashCode(), intent, PendingIntent.FLAG_UPDATE_CURRENT or flag)
    }

    private fun base(context: Context, hidden: String): NotificationCompat.Builder {
        val channel = MugiFriendsNews.channel(context)
        fun plain() = NotificationCompat.Builder(context, channel).setSmallIcon(com.nuvio.app.R.drawable.ic_notification_small).setColor(0xFF5CC4F5.toInt())
        return plain().setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true).setGroup(GROUP)
            // the locked phone, when Android is set to hide private things
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(plain().setContentTitle("MugiVerse Friends").setContentText(hidden).build())
    }

    private fun post(context: Context, tag: String, notification: Notification): Boolean {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        return runCatching {
            NotificationManagerCompat.from(context).notify(tag, ID, notification)
            // two or more together: Android folds them under this one
            if (showing(context).size > 1) NotificationManagerCompat.from(context).notify(
                GROUP_ID,
                NotificationCompat.Builder(context, MugiFriendsNews.channel(context)).setSmallIcon(com.nuvio.app.R.drawable.ic_notification_small).setColor(0xFF5CC4F5.toInt())
                    .setContentTitle("MugiVerse Friends").setGroup(GROUP).setGroupSummary(true).setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
                    .setAutoCancel(true).setContentIntent(open(context, "home") {}).build(),
            )
            MugiFriendsNews.clear(context) // the one without names says the same
        }.isSuccess
    }

    private fun showing(context: Context) = runCatching {
        context.getSystemService(NotificationManager::class.java).activeNotifications.filter { it.id == ID }
    }.getOrDefault(emptyList())

    private fun me() = Person.Builder().setName("You").setKey("me").build()

    /** A chat's own notification keeps its last messages, like any chat app. */
    fun message(context: Context, chatId: String, messageId: String?, from: String, group: String?, text: String, at: Long): Boolean {
        val tag = "chat:$chatId"
        val old = showing(context).firstOrNull { it.tag == tag }?.notification
        // Google and the open app can bring the same one
        if (old != null && messageId != null && old.extras.getString("mugi_message") == messageId) return true
        val style = old?.let { NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(it) } ?: NotificationCompat.MessagingStyle(me())
        style.addMessage(text, at, Person.Builder().setName(from).setKey(from).build())
        if (group != null) style.setConversationTitle(group).setGroupConversation(true)
        return post(context, tag, chat(context, chatId, style, messageId, quiet = false))
    }

    private fun chat(context: Context, chatId: String, style: NotificationCompat.MessagingStyle, messageId: String?, quiet: Boolean): Notification {
        val answer = NotificationCompat.Action.Builder(
            0, "Answer",
            button(context, "answer:$chatId", ACTION_ANSWER, changes = true) { putExtra(EXTRA_CHAT, chatId).putExtra(EXTRA_PROFILE, MugiFriendsNews.profile(context)) },
        ).addRemoteInput(RemoteInput.Builder(EXTRA_TEXT).setLabel("Answer").build())
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY).setShowsUserInterface(false).setAllowGeneratedReplies(true).build()
        return base(context, "New message").setStyle(style).setCategory(NotificationCompat.CATEGORY_MESSAGE).setOnlyAlertOnce(quiet)
            .setContentIntent(open(context, "chat:$chatId") { putExtra(EXTRA_CHAT, chatId) }).addAction(answer)
            .apply { extras.putString("mugi_message", messageId) }.build()
    }

    /** After you answered: your own words in it (this also ends Android's "sending"), or that it didn't go out. */
    fun answered(context: Context, chatId: String, text: String, sent: Boolean) {
        val tag = "chat:$chatId"
        val old = showing(context).firstOrNull { it.tag == tag }?.notification ?: return
        val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(old) ?: return
        style.addMessage(if (sent) text else "Not sent: $text\nTap to open the chat.", System.currentTimeMillis(), null as Person?)
        post(context, tag, chat(context, chatId, style, old.extras.getString("mugi_message"), quiet = sent))
    }

    fun party(context: Context, partyId: String, host: String, title: String, at: Long?): Boolean {
        val tag = "party:$partyId"
        val later = at != null && at > System.currentTimeMillis() + 60_000
        val text = "Wants to watch $title with you" + if (later) ", " + android.text.format.DateUtils.formatDateTime(
            context, at!!, android.text.format.DateUtils.FORMAT_SHOW_TIME or android.text.format.DateUtils.FORMAT_SHOW_WEEKDAY,
        ) else ""
        val join = open(context, "join:$partyId") { putExtra(EXTRA_JOIN, partyId).putExtra(EXTRA_HOST, host).putExtra(EXTRA_TITLE, title) }
        return post(
            context, tag,
            base(context, "Watch Party invitation").setContentTitle(host).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setCategory(NotificationCompat.CATEGORY_SOCIAL)
                // the notification itself opens Friends; only the button joins
                .setContentIntent(open(context, tag) { })
                .addAction(0, "Join", join)
                .addAction(0, "Not now", button(context, "not:$partyId", ACTION_NOT_NOW, changes = false) { putExtra(EXTRA_JOIN, partyId) })
                .apply { if (!later) setTimeoutAfter(3 * 3_600_000L) }.build(),
        )
    }

    fun request(context: Context, from: String?): Boolean = person(context, "request", from ?: "MugiVerse Friends", if (from != null) "Wants to be your friend" else "New friend request")
    fun friends(context: Context, from: String): Boolean = person(context, "friends:$from", from, "Is now your friend")

    private fun person(context: Context, tag: String, title: String, text: String): Boolean = post(
        context, tag, base(context, "News from Friends").setContentTitle(title).setContentText(text).setCategory(NotificationCompat.CATEGORY_SOCIAL).setContentIntent(open(context, tag) { }).build(),
    )

    fun cancel(context: Context, tag: String) {
        NotificationManagerCompat.from(context).cancel(tag, ID)
        if (showing(context).none { it.tag != tag }) NotificationManagerCompat.from(context).cancel(GROUP_ID)
    }

    /** Chats and invitations that don't wait anymore (read, or answered elsewhere) go away; news about people stays until seen. */
    fun keepOnly(context: Context, keys: Set<String>) {
        // just brought, and not in the server's list yet when the app asked
        val fresh = System.currentTimeMillis() - 30_000
        showing(context).forEach { n ->
            val tag = n.tag ?: return@forEach
            if ((tag.startsWith("chat:") || tag.startsWith("party:")) && tag !in keys && n.postTime < fresh) cancel(context, tag)
        }
    }

    fun cancelAll(context: Context) = showing(context).forEach { n -> n.tag?.let { cancel(context, it) } }

    /** One was tapped: that chat, the party (Join), or Friends. */
    fun opened(context: Context, intent: Intent) {
        // Android can hand the same tap over again when it brings the app back later: that must not join a party again
        val once = intent.getLongExtra(EXTRA_ONCE, 0L)
        val prefs = context.getSharedPreferences("mugi_friends_seen", Context.MODE_PRIVATE)
        if (once != 0L && prefs.getLong("tapped", 0L) == once) return
        prefs.edit().putLong("tapped", once).apply()
        val chat = intent.getStringExtra(EXTRA_CHAT)
        val join = intent.getStringExtra(EXTRA_JOIN)
        listOf(EXTRA_CHAT, EXTRA_JOIN).forEach { intent.removeExtra(it) }
        when {
            join != null -> {
                cancel(context, "party:$join") // Android closes it for a tap on the notification, not for a button
                FriendsBridge.pendingJoin.value = FriendsInvite(join, intent.getStringExtra(EXTRA_HOST) ?: "Your friend", intent.getStringExtra(EXTRA_TITLE) ?: "")
            }
            chat != null -> FriendsBridge.pendingOpen.value = FriendsEntry.Chat(chat, System.currentTimeMillis())
            else -> FriendsBridge.pendingOpen.value = FriendsEntry.Home
        }
    }
}

/** "Answer" and "Not now", without opening the app. */
internal class MugiFriendsButtons : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        when (intent.action) {
            // the invitation stays in Friends, for later
            MugiFriendsNotes.ACTION_NOT_NOW -> intent.getStringExtra(MugiFriendsNotes.EXTRA_JOIN)?.let { MugiFriendsNotes.cancel(app, "party:$it") }
            MugiFriendsNotes.ACTION_ANSWER -> {
                val chat = intent.getStringExtra(MugiFriendsNotes.EXTRA_CHAT) ?: return
                val profile = intent.getStringExtra(MugiFriendsNotes.EXTRA_PROFILE) ?: return
                val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(MugiFriendsNotes.EXTRA_TEXT)?.toString()?.trim().orEmpty()
                val wait = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        val sent = text.isNotEmpty() && runCatching {
                            withTimeout(8_500) { MugiFriendsNews.withServer(app, profile) { it.post(chat, com.mugiverse.community.model.NewPost(body = text, spoiler = com.mugiverse.community.model.SpoilerScope.None)) } }
                        }.isSuccess
                        if (text.isNotEmpty()) MugiFriendsNotes.answered(app, chat, text, sent)
                    } finally {
                        wait.finish()
                    }
                }
            }
        }
    }
}
