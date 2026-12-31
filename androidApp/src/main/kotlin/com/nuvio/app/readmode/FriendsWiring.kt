package com.nuvio.app.readmode

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.os.Bundle
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import com.nuvio.app.friends.FriendsBridge
import com.nuvio.app.friends.FriendsConfig
import com.nuvio.app.friends.FriendsEntry
import com.nuvio.app.friends.FriendsLibraryLook
import eu.kanade.presentation.components.MugiFriendsBar
import eu.kanade.presentation.components.MugiFriendsLook
import eu.kanade.presentation.components.MugiReadPages
import eu.kanade.tachiyomi.EmbeddedHost
import eu.kanade.tachiyomi.animeext.AniyomiExtensions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import eu.kanade.tachiyomi.mugi.MugiFriendsLibrary

/**
 * MugiVerse Friends (private beta builds only) between Cinema and Library (owner decisions, Dec 18):
 *  - the Library's book page Friends button (Share with friends · Read together · Send my extensions) opens Friends on
 *    the Cinema side, and Back returns to the book;
 *  - a book from a chat opens your own Library search for it;
 *  - "Send my extensions": this phone's extension list, packed. Cinema: CloudStream and Aniyomi repositories with the
 *    plugins installed from them (they install inside the app, no prompts). Library: manga, novel and plugin
 *    repositories (you pick what to install, since each APK extension asks Android first). Never accounts, logins,
 *    Debrid keys or Stremio add-on links (those often hold a Debrid key).
 * Nothing here runs unless this build has a Friends server.
 */
internal object FriendsWiring {
    private const val VERSION = 1

    fun install(app: Application, modes: ReadModeController) {
        if (FriendsConfig.SERVER_URL.isBlank()) return
        // Settings › Advanced › Experimental › Friends: on by default (owner decision, Dec 21: joining still needs
        // the owner's invite). Anyone who switched it off keeps it off.
        val prefs = app.getSharedPreferences("mugi_friends", android.content.Context.MODE_PRIVATE)
        com.nuvio.app.friends.FriendsSwitch.enabled.value = prefs.getBoolean("experimental_on", true)
        com.nuvio.app.friends.FriendsSwitch.onChange = { on ->
            prefs.edit().putBoolean("experimental_on", on).apply()
            if (on) com.nuvio.app.friends.MugiFriendsAndroid.activity()?.let { runCatching { com.nuvio.app.friends.MugiFriendsAndroid.install(it) } }
        }
        // Friends works from either side: keep it installed with the activity on screen (Library included)
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityResumed(activity: Activity) {
                runCatching { com.nuvio.app.friends.MugiFriendsAndroid.install(activity) }
            }
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })

        FriendsBridge.findBook = { title ->
            modes.startFromCurrent(
                modes.readActivityIntent(app)
                    .setAction("eu.kanade.tachiyomi.SEARCH")
                    .putExtra("query", title)
                    .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
            )
        }
        FriendsBridge.returnToLibrary = { modes.openReadFromCurrentActivity() }
        // Friends is a button in the Library's bar (owner, Dec 24), so the page shows that same bar
        FriendsBridge.libraryBarOn = { EmbeddedHost.isMugiModern }
        FriendsBridge.libraryBar = { close ->
            MugiFriendsBar(
                onPage = { page ->
                    close(false)
                    modes.openReadPage(
                        // the reader's own shortcuts
                        when (page) {
                            MugiReadPages.Page.UPDATES -> "eu.kanade.tachiyomi.SHOW_RECENTLY_UPDATED"
                            MugiReadPages.Page.HOME -> "eu.kanade.tachiyomi.SHOW_CATALOGUES"
                            MugiReadPages.Page.SETTINGS -> "eu.kanade.tachiyomi.SHOW_MORE"
                            else -> "eu.kanade.tachiyomi.SHOW_LIBRARY"
                        },
                    )
                },
                onWorlds = {
                    close(true)
                    com.nuvio.app.friends.MugiFriendsAndroid.activity()?.let { if (EmbeddedHost.worldsOn) modes.openWorlds(it) else modes.openWatch(it) }
                },
            )
        }

        // and it lies on the same glass, over the same book or theme
        FriendsBridge.libraryLook = object : FriendsLibraryLook {
            @Composable
            override fun on(): Boolean = MugiFriendsLook.on()

            @Composable
            override fun page(): Modifier = MugiFriendsLook.page()
            override val light get() = MugiFriendsLook.light
            override val ink get() = MugiFriendsLook.ink
            override val soft get() = MugiFriendsLook.soft
            override val main get() = MugiFriendsLook.main
            override val onMain get() = MugiFriendsLook.onMain
            override val mark get() = MugiFriendsLook.mark
            override val line get() = MugiFriendsLook.line
            override fun glass(shape: Shape): Modifier = MugiFriendsLook.glass(shape)
            override fun key(shape: Shape): Modifier = MugiFriendsLook.key(shape)
        }

        // the book page's Friends button (never on Secret Library books; the Library checks that too)
        EmbeddedHost.friendsAvailable = { FriendsBridge.available }
        EmbeddedHost.friendsBook = { activity, action, title, author, format ->
            FriendsBridge.pendingOpen.value = when (action) {
                "share" -> FriendsEntry.ShareBook(format, title, author, readTogether = false)
                "read" -> FriendsEntry.ShareBook(format, title, author, readTogether = true)
                "home" -> FriendsEntry.Home
                else -> FriendsEntry.ShareExtensions
            }
            FriendsBridge.openedFromLibrary = true
            modes.openWatch(activity)
        }

        FriendsBridge.extensionsPack = { withContext(Dispatchers.IO) { runCatching { pack() }.getOrNull() } }
        FriendsBridge.describeExtensions = { p -> runCatching { describe(unpack(p)) }.getOrNull() }
        FriendsBridge.applyExtensions = { p -> withContext(Dispatchers.IO) { runCatching { apply(unpack(p)) }.getOrElse { "Couldn't add them: ${it.message ?: "unknown problem"}" } } }
    }

    // ---------------------------------------------------------------- the pack

    private suspend fun pack(): String? {
        val o = JSONObject().put("v", VERSION)
        val cinema = JSONObject()
        listOfNotNull(FenrirPlugins.cloudStream, FenrirPlugins.aniyomi).forEach { host ->
            val data = host.backup() ?: return@forEach
            val j = JSONObject(data)
            j.remove("showNsfw") // a personal setting, not part of the list
            cinema.put(host.id, j)
        }
        if (cinema.length() > 0) o.put("cinema", cinema)

        val r = MugiFriendsLibrary.repos()
        val lib = JSONObject()
        if (r.manga.isNotEmpty()) lib.put("manga", JSONArray(r.manga))
        if (r.novel.isNotEmpty()) lib.put("novel", JSONArray(r.novel))
        if (r.plugins.isNotEmpty()) lib.put("js", JSONArray(r.plugins))
        if (lib.length() > 0) o.put("library", lib)

        if (!o.has("cinema") && !o.has("library")) return null
        val raw = o.toString().toByteArray(Charsets.UTF_8)
        val out = java.io.ByteArrayOutputStream()
        java.util.zip.DeflaterOutputStream(out, java.util.zip.Deflater(9)).use { it.write(raw) }
        return android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING)
            .takeIf { it.length <= 12000 }
    }

    private fun unpack(p: String): JSONObject {
        val bytes = android.util.Base64.decode(p, android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING)
        val text = java.util.zip.InflaterInputStream(bytes.inputStream()).use { input ->
            // a friend's list is small; refuse anything big
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(8192)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
                require(out.size() <= 256 * 1024) { "that list is too big" }
            }
            String(out.toByteArray(), Charsets.UTF_8)
        }
        val o = JSONObject(text)
        require(o.optInt("v") in 1..VERSION) { "made by a newer MugiVerse" }
        return o
    }

    private fun JSONObject.strings(key: String): List<String> = optJSONArray(key)?.let { a ->
        (0 until a.length()).mapNotNull { a.optString(it).trim().takeIf { s -> s.startsWith("https://") || s.startsWith("http://") } }
    }.orEmpty()

    private fun describe(o: JSONObject): String {
        val cinema = o.optJSONObject("cinema")
        val cs = cinema?.optJSONObject("cloudstream")
        val ay = cinema?.optJSONObject("aniyomi")
        val watchRepos = (cs?.strings("repos").orEmpty() + ay?.strings("repos").orEmpty()).size
        val watchPlugins = (cs?.optJSONArray("installed")?.length() ?: 0) + (ay?.optJSONArray("inApp")?.length() ?: 0)
        val lib = o.optJSONObject("library")
        val readRepos = lib?.let { it.strings("manga").size + it.strings("novel").size + it.strings("js").size } ?: 0
        val parts = listOfNotNull(
            readRepos.takeIf { it > 0 }?.let { "$it reading" },
            watchRepos.takeIf { it > 0 }?.let { "$it watching" },
        )
        val repos = if (parts.isEmpty()) "No repositories" else parts.joinToString(" · ") + " repositor" + (if (readRepos + watchRepos == 1) "y" else "ies")
        return repos + (if (watchPlugins > 0) ", plus $watchPlugins Cinema extension${if (watchPlugins == 1) "" else "s"}" else "")
    }

    /** What a Cinema plugin kind has right now: its repositories and its in-app plugins (id to name). */
    private class Have(val repos: Set<String>, val plugins: Map<String, String>)

    private fun have(data: JSONObject?): Have {
        val plugins = LinkedHashMap<String, String>()
        data?.optJSONArray("installed")?.let { a ->
            (0 until a.length()).mapNotNull { a.optJSONObject(it) }.forEach { p ->
                p.optString("internalName").takeIf { it.isNotBlank() }?.let { id -> plugins[id] = p.optString("name", id) }
            }
        }
        data?.optJSONArray("inApp")?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() }.forEach { plugins[it] = it.substringAfterLast('.') } }
        return Have(data?.strings("repos").orEmpty().toSet(), plugins)
    }

    private fun have(host: FenrirPluginHost): Have = have(host.backup()?.let { JSONObject(it) })

    private suspend fun apply(o: JSONObject): String {
        var plugins = 0
        var cinemaRepos = 0
        val missing = mutableListOf<String>()
        // Cinema: the same repositories and in-app plugins (the hosts' own restore: adds what's missing, keeps yours)
        val cinema = o.optJSONObject("cinema")
        listOf("cloudstream", "aniyomi").forEach { id ->
            val data = cinema?.optJSONObject(id) ?: return@forEach
            val wanted = have(data).plugins
            val host = listOfNotNull(FenrirPlugins.cloudStream, FenrirPlugins.aniyomi).firstOrNull { it.id == id }
            if (host == null) {
                missing += wanted.values
                return@forEach
            }
            data.remove("showNsfw")
            val before = have(host)
            try {
                host.restore(data.toString())
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("MugiFriends", "Adding $id extensions stopped", e) // what's missing is counted below
            }
            val after = have(host)
            plugins += (after.plugins.keys - before.plugins.keys).size
            cinemaRepos += (after.repos - before.repos).size
            // ones installed as their own app are there too, just not "in-app"
            val apart = if (id == "aniyomi") AniyomiExtensions.state.value.installed.map { it.pkg }.toSet() else emptySet()
            missing += wanted.filterKeys { it !in after.plugins && it !in apart }.values
        }
        // Library: repositories only (each APK extension asks Android before installing, so you pick them)
        val lib = o.optJSONObject("library")
        var libRepos = 0
        if (lib != null) {
            libRepos = MugiFriendsLibrary.addMissing(MugiFriendsLibrary.Repos(lib.strings("manga"), lib.strings("novel"), lib.strings("js")))
        }
        fun ies(n: Int) = if (n == 1) "repository" else "repositories"
        val parts = listOfNotNull(
            plugins.takeIf { it > 0 }?.let { "$it Cinema extension${if (it == 1) "" else "s"}" },
            cinemaRepos.takeIf { it > 0 }?.let { "$it Cinema ${ies(it)}" },
            libRepos.takeIf { it > 0 }?.let { "$it Library ${ies(it)} (pick extensions under Browse)" },
        )
        val done = when {
            parts.isNotEmpty() -> "Added " + parts.joinToString(", ") + "."
            missing.isEmpty() -> "You already had everything in that list."
            else -> null
        }
        val failed = missing.takeIf { it.isNotEmpty() }?.let { "Couldn't add " + it.take(3).joinToString() + (if (it.size > 3) " and ${it.size - 3} more" else "") + ". Check your internet and try again." }
        return listOfNotNull(done, failed).joinToString(" ")
    }
}
