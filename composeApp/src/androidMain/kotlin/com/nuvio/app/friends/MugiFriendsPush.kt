package com.nuvio.app.friends

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Base64
import android.util.Log
import com.mugiverse.community.push.PushMail
import com.mugiverse.community.state.CommunityController
import com.mugiverse.community.state.CommunityState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Friends notifications while the app is closed, at once (owner's request, Dec 25). The Friends server encrypts each one
 * for this phone and hands it to Google's delivery service, which wakes the app; Google can't read it. This talks to the
 * phone's own Google service directly (standard Web Push), so the app needs no Google library, project or account.
 * Phones without Google keep the small check in [MugiFriendsNews].
 *
 * The exchange with Google's service follows UnifiedPush's embedded FCM distributor (Apache-2.0).
 */
internal object MugiFriendsPush {
    private const val TAG = "MugiFriendsPush"
    private const val GOOGLE = "com.google.android.gms"
    private const val DAY = 24 * 3_600_000L

    private fun prefs(context: Context) = context.getSharedPreferences("mugi_friends_push", Context.MODE_PRIVATE)
    private fun b64(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    private fun bytes(text: String) = Base64.decode(text, Base64.URL_SAFE)

    /** A notification really arrived on this phone this way, not long ago, and the server still knows it. */
    fun works(context: Context): Boolean = prefs(context).let { it.getString("sent", null) != null && System.currentTimeMillis() - it.getLong("heard", 0L) < 14 * DAY }

    private fun keys(context: Context): PushMail.Keys? = prefs(context).let { p ->
        val private = p.getString("private", null) ?: return null
        PushMail.Keys(bytes(private), bytes(p.getString("public", null) ?: return null), bytes(p.getString("auth", null) ?: return null))
    }

    private var nextTry = 0L

    /** Called every few seconds while the app is open and signed in; does something only when there's something to do. */
    suspend fun keepUp(context: Context, profile: String, controller: CommunityController) {
        val now = System.currentTimeMillis()
        if (now < nextTry) return
        nextTry = now + 20_000
        val me = (controller.state.value as? CommunityState.Ready)?.me?.id ?: return
        val p = prefs(context)
        if (runCatching { context.packageManager.getPackageInfo(GOOGLE, 0) }.isFailure) {
            nextTry = now + DAY
            return
        }
        try {
            val address = p.getString("address", null)
            val sent = "$profile:$me:$address"
            // everything is in order: look again tomorrow, or in a while when nothing has arrived yet
            if (address != null && p.getString("sent", null) == sent && now - p.getLong("sentAt", 0L) < if (works(context)) DAY else 3_600_000L) return
            if (address == null && now - p.getLong("asked", 0L) < 10 * 60_000) return // Google is still answering
            val server = controller.call { it.pushKey() }
            if (address == null || p.getString("server", null) != server || now - p.getLong("asked", 0L) > 7 * DAY) {
                askGoogle(context, server)
                nextTry = now + 5_000 // the answer comes in a moment
                return
            }
            val k = keys(context) ?: return askGoogle(context, server)
            controller.call { it.savePush(address, b64(k.public), b64(k.auth)) }
            p.edit().putString("sent", sent).putLong("sentAt", now).putString("me", me).apply()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // an older server (404), or no connection
            Log.i(TAG, "Not set up yet: ${e.message}")
            nextTry = now + 10 * 60_000
        }
    }

    /** Asks the phone's Google service for an address only our server may send to. The answer comes to [MugiPushReceiver]. */
    private fun askGoogle(context: Context, server: String) {
        val p = prefs(context)
        if (keys(context) == null) {
            val k = PushMail.newKeys()
            p.edit().putString("private", b64(k.private)).putString("public", b64(k.public)).putString("auth", b64(k.auth)).apply()
        }
        // another server key needs another name, or Google returns the address made for the old one
        val name = if (p.getString("server", null) == server) p.getString("name", null) ?: "mugi" else "mugi" + b64(java.security.MessageDigest.getInstance("SHA-256").digest(server.toByteArray())).take(10)
        p.edit().putString("server", server).putString("name", name).putLong("asked", System.currentTimeMillis()).remove("address").apply()
        context.sendBroadcast(
            Intent("com.google.iid.TOKEN_REQUEST").setPackage(GOOGLE)
                .putExtra("scope", "GCM").putExtra("sender", server).putExtra("subscription", server).putExtra("X-subscription", server)
                .putExtra("subtype", "wp:$name").putExtra("X-subtype", "wp:$name").putExtra("kid", "0:$name")
                .putExtra("app", PendingIntent.getBroadcast(context, 0, Intent(), PendingIntent.FLAG_IMMUTABLE)),
        )
    }

    /** Google's answer: "0:name:address". */
    fun onAddress(context: Context, intent: Intent) {
        val parts = intent.getStringExtra("registration_id")?.split(":", limit = 3)
        if (parts?.size != 3 || parts[1] != prefs(context).getString("name", null)) {
            Log.i(TAG, "No address: ${intent.getStringExtra("error")}")
            nextTry = System.currentTimeMillis() + 10 * 60_000
            return
        }
        prefs(context).edit().putString("address", "https://fcm.googleapis.com/fcm/send/${parts[2]}").apply()
        nextTry = 0L // tell the server at the next look
    }

    fun onMail(context: Context, intent: Intent) {
        val p = prefs(context)
        if (intent.getStringExtra("subtype") != "wp:${p.getString("name", null)}") return
        val k = keys(context) ?: return
        val text = PushMail.open(intent.getByteArrayExtra("rawData") ?: return, k) ?: return
        val m = runCatching { JSONObject(text) }.getOrNull() ?: return
        // signed out, switched off, or another person now uses this phone's Friends
        if (!FriendsSwitch.enabled.value || p.getString("sent", null) == null || m.optString("to") != p.getString("me", null)) return
        p.edit().putLong("heard", System.currentTimeMillis()).apply()
        // someone else in the house has the app open with their own profile: your messages aren't for them
        if (!MugiFriendsNews.closed() && MugiFriendsNews.profile(context) != "p${com.nuvio.app.features.profiles.ProfileRepository.activeProfileId}") return
        val at = m.optLong("at").takeIf { it > 0 } ?: System.currentTimeMillis()
        val from = m.optString("n").ifBlank { "A friend" }
        fun word(key: String): String? = if (m.isNull(key)) null else m.optString(key).ifBlank { null }
        when (m.optString("k")) {
            "chat" -> {
                val chat = word("c") ?: return
                if (MugiFriendsAndroid.reading(chat)) return // it's on the screen already
                val kind = word("s")
                val words = MugiFriendsNotes.words(word("b"), kind?.takeIf { it != "sticker" && it != "spoiler" }, word("m"), kind == "sticker", kind == "spoiler")
                if (MugiFriendsNotes.message(context, chat, word("i"), from, word("g"), words, at)) MugiFriendsNews.onPushed(context, "chat:$chat", at)
            }
            "party" -> {
                val party = word("p") ?: return
                if (MugiFriendsNotes.party(context, party, from, word("t") ?: "something", m.optLong("when").takeIf { it > 0 })) MugiFriendsNews.onPushed(context, "party:$party", at)
            }
            "request" -> if (MugiFriendsNotes.request(context, from)) MugiFriendsNews.onPushed(context, "request:$from", at)
            "friends" -> MugiFriendsNotes.friends(context, from)
        }
        MugiFriendsAndroid.lookSoon()
    }

    /** Signed out, or Friends switched off: the server forgets this phone. */
    fun forget(context: Context, profile: String) {
        val p = prefs(context)
        val address = p.getString("address", null)
        val known = p.getString("sent", null) != null
        p.edit().remove("sent").remove("sentAt").remove("me").remove("heard").apply()
        nextTry = 0L
        if (!known || address == null) return
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching { MugiFriendsNews.withServer(context, profile) { it.dropPush(address); it.logout() } }
        }
    }
}

/** Called by the phone's Google service only (see the manifest). */
internal class MugiPushReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (isOrderedBroadcast) resultCode = android.app.Activity.RESULT_OK
        runCatching {
            when (intent.action) {
                "com.google.android.c2dm.intent.REGISTRATION" -> MugiFriendsPush.onAddress(context.applicationContext, intent)
                "com.google.android.c2dm.intent.RECEIVE" -> MugiFriendsPush.onMail(context.applicationContext, intent)
            }
        }.onFailure { Log.w("MugiFriendsPush", "Notification couldn't be shown", it) }
    }
}
