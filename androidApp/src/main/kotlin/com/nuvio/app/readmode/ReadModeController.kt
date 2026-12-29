package com.nuvio.app.readmode

import android.app.Activity
import android.app.ActivityOptions
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import java.lang.ref.WeakReference
import com.nuvio.app.MainActivity as WatchActivity
import eu.kanade.tachiyomi.ui.main.MainActivity as ReadActivity

/**
 * Switches between Watch (Nuvio's MainActivity) and Read (Tsundoku's MainActivity).
 *
 * Both main screens stay alive in the same task once opened, so switching is instant and each
 * side keeps its place. The last side used is remembered, and a launch from the home screen icon
 * reopens it.
 */
internal class ReadModeController(
    private val app: Application,
) : Application.ActivityLifecycleCallbacks {

    private val prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private var currentActivity: WeakReference<Activity>? = null

    private var lastMode: String
        get() = prefs.getString(KEY_LAST_MODE, MODE_WATCH) ?: MODE_WATCH
        set(value) = prefs.edit().putString(KEY_LAST_MODE, value).apply()

    /** From the Watch side (called by Nuvio's switch). */
    fun current(): Activity? = currentActivity?.get()

    /** Starts [intent] from whatever screen is showing (or as a new task if none). */
    fun startFromCurrent(intent: Intent) {
        val activity = currentActivity?.get()
        if (activity != null) activity.startActivity(intent, if (fromWorlds) fadeOver(activity) else fade(activity)) else app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun readActivityIntent(context: Context): Intent = Intent(context, ReadActivity::class.java)

    fun openReadFromCurrentActivity() {
        val activity = currentActivity?.get() ?: return
        val intent = Intent(activity, ReadActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        // the page slides the way you swiped the island (Read can be reached either way round)
        activity.startActivity(intent, if (fromWorlds) fadeOver(activity) else if (com.nuvio.app.mugi.MugiPageSlide.lastDir == -1) slideFromRead(activity) else slideToRead(activity))
    }

    /** The Library on one of its pages ([action] = the reader's own shortcut for it). */
    fun openReadPage(action: String) {
        val activity = currentActivity?.get() ?: return
        activity.startActivity(readActivityIntent(activity).setAction(action).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT), fadeOver(activity))
    }

    /** From Settings → Sources on the Watch side: open the Read side on its extension list. */
    fun openReadExtensions() {
        val activity = currentActivity?.get() ?: return
        val intent = Intent(activity, ReadActivity::class.java)
            .setAction("eu.kanade.tachiyomi.EXTENSIONS")
            .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        activity.startActivity(intent, fade(activity))
    }

    /** Shared Trackers from the Library: back to Cinema (the caller then opens its Trackers page). */
    fun openWatchFromCurrent() {
        val activity = currentActivity?.get() ?: return
        openWatch(activity)
    }

    /** From the Read side (called by Tsundoku's switch). */
    fun openWatch(activity: Activity) {
        // Watch from the Library (locked or not): straight to Cinema as the active profile, no intro / chooser (r736)
        com.nuvio.app.readmode.MugiQuietStart.requested = true
        // tell the Watch side to show Watch (not whatever mode it was last on)
        com.nuvio.app.mugi.MugiModeRequest.request(com.nuvio.app.mugi.MugiMode.WATCH)
        bringWatchToFront(activity)
    }

    /** From the Library's round button: the worlds as cards, with Read in front (drawn by Cinema's screen). */
    fun openWorlds(activity: Activity) {
        com.nuvio.app.readmode.MugiQuietStart.requested = true
        com.nuvio.app.mugi.MugiWorlds.openDeck(com.nuvio.app.mugi.MugiWorld.READ)
        val intent = Intent()
            .setComponent(watchComponent())
            .putExtra(EXTRA_OPEN_WATCH, true)
            .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        activity.startActivity(intent, fadeOver(activity))
    }

    private fun bringWatchToFront(activity: Activity) {
        // every way back: when Android closed the app meanwhile, that side starts from zero and must not play the opening
        com.nuvio.app.readmode.MugiQuietStart.requested = true
        val intent = Intent()
            .setComponent(watchComponent())
            .putExtra(EXTRA_OPEN_WATCH, true)
            .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        activity.startActivity(intent, if (eu.kanade.tachiyomi.EmbeddedHost.lastSwitchDir == 1) slideToRead(activity) else slideFromRead(activity))
    }

    /** From the Read side's switch: go to the Watch side and open the Ani-drama tab. */
    fun openAniDrama(activity: Activity) {
        if (com.nuvio.app.mugi.MugiModeRequest.handledByMugi) {
            com.nuvio.app.mugi.MugiModeRequest.request(com.nuvio.app.mugi.MugiMode.ANI_DRAMA)
        } else {
            com.nuvio.app.features.anidrama.AniDramaBridge.requestOpen()
        }
        bringWatchToFront(activity)
    }

    /**
     * Called at the start of Nuvio's MainActivity. On a launch from the home screen icon, when Read
     * was the last mode used, opens Read instead and returns true (MainActivity then finishes).
     */
    fun redirectLaunchIfNeeded(activity: Activity): Boolean {
        val intent = activity.intent ?: return false
        val isIconLaunch = intent.action == Intent.ACTION_MAIN &&
            intent.hasCategory(Intent.CATEGORY_LAUNCHER)
        if (!isIconLaunch || intent.getBooleanExtra(EXTRA_OPEN_WATCH, false)) return false
        if (!activity.isTaskRoot) return false
        // "Open on start": last used (default), Cinema, or Library. Library opens Read, which shows its
        // own lock first when it's on; the Secret Library is never opened here.
        val openRead = when (prefs.getString(KEY_STARTUP, "last")) {
            "cinema" -> false
            "library" -> true
            else -> lastMode == MODE_READ
        }
        if (!openRead) return false

        activity.startActivity(
            Intent(activity, ReadActivity::class.java),
            ActivityOptions.makeCustomAnimation(activity, 0, 0).toBundle(),
        )
        return true
    }

    /**
     * The Nuvio activity that is currently the launcher entry (Nuvio swaps between several to
     * change the app icon), so an already-open one is reused.
     */
    private fun watchComponent(): ComponentName =
        app.packageManager.getLaunchIntentForPackage(app.packageName)?.component
            ?: ComponentName(app, WatchActivity::class.java)

    /** Going from one world to another isn't opening the app: no logo in between (owner, Dec 29). Only the icon shows it. */
    private fun ActivityOptions.withoutLogo(): Bundle {
        if (android.os.Build.VERSION.SDK_INT >= 33) setSplashScreenStyle(android.window.SplashScreen.SPLASH_SCREEN_STYLE_SOLID_COLOR)
        val all = toBundle()
        // Android 12 has it too, without a way to set it
        if (android.os.Build.VERSION.SDK_INT in 31..32) all.putInt("android.activity.splashScreenStyle", 0)
        return all
    }

    private fun fade(activity: Activity): Bundle =
        ActivityOptions.makeCustomAnimation(activity, android.R.anim.fade_in, android.R.anim.fade_out).withoutLogo()

    /** A world's card is opening: the next screen fades in over it (no slide on top of the card's own movement). */
    private val fromWorlds: Boolean get() = com.nuvio.app.mugi.MugiWorlds.deck.value != null

    private fun fadeOver(activity: Activity): Bundle =
        ActivityOptions.makeCustomAnimation(activity, com.nuvio.android.R.anim.mugi_fade_in, com.nuvio.android.R.anim.mugi_hold).withoutLogo()

    /** MugiVerse: Read sits to the right of Watch / Ani-Drama, so going there slides left, and back. */
    private fun slideToRead(activity: Activity): Bundle =
        ActivityOptions.makeCustomAnimation(activity, com.nuvio.android.R.anim.mugi_slide_in_right, com.nuvio.android.R.anim.mugi_slide_out_left).withoutLogo()

    private fun slideFromRead(activity: Activity): Bundle =
        ActivityOptions.makeCustomAnimation(activity, com.nuvio.android.R.anim.mugi_slide_in_left, com.nuvio.android.R.anim.mugi_slide_out_right).withoutLogo()

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
        // Back on the root of either main screen leaves the app (like pressing Home) instead of
        // closing that screen and revealing the other side underneath. Added before the screens
        // add their own back handling, so it only runs when nothing else handles back.
        if (activity is ReadActivity || activity is WatchActivity) {
            (activity as ComponentActivity).onBackPressedDispatcher.addCallback(
                activity,
                object : OnBackPressedCallback(true) {
                    override fun handleOnBackPressed() {
                        activity.moveTaskToBack(true)
                    }
                },
            )
        }
    }

    override fun onActivityResumed(activity: Activity) {
        currentActivity = WeakReference(activity)
        when (activity) {
            is ReadActivity -> lastMode = MODE_READ
            is WatchActivity -> lastMode = MODE_WATCH
        }
    }

    override fun onActivityPaused(activity: Activity) {
        if (currentActivity?.get() === activity) currentActivity = null
    }

    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit

    private companion object {
        const val PREFS_NAME = "nuvio_read_mode"
        const val KEY_LAST_MODE = "last_mode"
        const val KEY_STARTUP = "startup"
        const val MODE_WATCH = "watch"
        const val MODE_READ = "read"
        const val EXTRA_OPEN_WATCH = "com.nuvio.app.readmode.OPEN_WATCH"
    }
}
