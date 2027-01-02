package com.nuvio.app.mugi

import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import com.nuvio.app.voyage.VoyageBridge
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** MugiVerse Appearance & Motion choices (kept on this phone). Sound effects start off. */
@Serializable
data class MugiMotionSettings(
    val animations: Boolean = true,
    val haptics: Boolean = true,
    val sounds: Boolean = false,
    val reduceDecorations: Boolean = false,
    /** Swipe the bottom bar to switch modes (off: tap the lens to switch). */
    /** Swipe the bottom bar to switch worlds. Off by default: the compass switches. */
    val swipeModes: Boolean = true,
    /** The one-time move to swipe-off-by-default was applied to these saved settings. */
    val swipeOffByDefaultApplied: Boolean = false,
    /** Modern Aether (owner, Dec 8): island swipe Cinema ↔ Library is part of the approved design — turned
     *  back on once for everyone (the earlier swipe-off default had hidden it). The setting still works after. */
    val aetherSwipeOnApplied: Boolean = false,
    val lowPower: Boolean = false,
    /** Calendars (Read and Ani-Drama) start the week on Sunday instead of Monday. */
    val weekStartsSunday: Boolean = false,
    /** Spotlight moves to the next title every 8 seconds (paused while you scroll or touch it). */
    val spotlightAutoplay: Boolean = true,
    /** MugiVerse style: Modern (smooth gold hat, matte compass) instead of Voyage (woven hat, brass). */
    val modernLook: Boolean = false,
    /** Custom functional accent (#RRGGBB); null = the theme's default light blue. */
    val accentHex: String? = null,
    /** The one-time "Swipe the navigation bar to switch worlds." tip was seen (Got it or a real switch). */
    val swipeHintSeen: Boolean = false,
    /** How many times the tip was actually shown on its own (it shows at most twice). */
    val swipeHintShown: Int = 0,
    /** Settings → "Show the swipe tip": one explicit replay (doesn't touch the automatic budget). */
    val swipeHintReplay: Boolean = false,
    /** The trailer plays on the big Home card after two seconds (Wi-Fi only unless the next one is on). */
    val trailerPreview: Boolean = true,
    val trailerOnMobileData: Boolean = false,
)

object MugiMotion {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val _settings = MutableStateFlow(MugiMotionSettings())
    val settings: StateFlow<MugiMotionSettings> = _settings.asStateFlow()

    /** Set by the Android app: a short system click sound (only used when sound effects are on). */
    var playClick: (() -> Unit)? = null

    /** Reads the saved choices (called once the app's storage is wired up). */
    fun load() {
        MugiStremioHome.load()
        MugiSourceUse.load()
        VoyageBridge.load(KEY)?.let { raw ->
            runCatching { json.decodeFromString(MugiMotionSettings.serializer(), raw) }.getOrNull()?.let { _settings.value = it }
        }
        // Swiping between worlds is now off by default, for people updating too (once; turning it
        // back on in Appearance & Layout sticks)
        if (!_settings.value.swipeOffByDefaultApplied) {
            update(_settings.value.copy(swipeModes = false, swipeOffByDefaultApplied = true))
        }
        // the approved Modern island swipes between Cinema and Library: on by default from now (once)
        if (!_settings.value.aetherSwipeOnApplied) {
            update(_settings.value.copy(swipeModes = true, aetherSwipeOnApplied = true))
        }
    }

    private var hintCountedThisRun = false

    /** True when the swipe tip may show: an explicit replay, or not dismissed and shown fewer than twice. */
    fun swipeHintEligible(s: MugiMotionSettings = settings.value): Boolean =
        // no swipe tip while swiping is off (the compass is how you switch then)
        s.swipeModes && s.swipeHintReplay ||
            s.swipeModes && (!s.swipeHintSeen && (s.swipeHintShown < 2 || hintCountedThisRun))

    /** Counts one real (visible) impression per app run; a replay never counts. */
    fun countSwipeHintImpression() {
        val s = settings.value
        if (s.swipeHintReplay || hintCountedThisRun || s.swipeHintSeen) return
        hintCountedThisRun = true
        update(s.copy(swipeHintShown = s.swipeHintShown + 1))
    }

    /** Got it or a real swipe: never shown automatically again. */
    fun dismissSwipeHint() {
        val s = settings.value
        if (!s.swipeHintSeen || s.swipeHintReplay) update(s.copy(swipeHintSeen = true, swipeHintReplay = false))
    }

    fun update(next: MugiMotionSettings) {
        _settings.value = next
        VoyageBridge.save(KEY, json.encodeToString(MugiMotionSettings.serializer(), next))
    }

    /** True when motion should be skipped: animations off, low-power mode, or Android's "Remove animations". */
    fun reduceMotion(): Boolean {
        val s = _settings.value
        return !s.animations || s.lowPower || MugiStyle.systemReduceMotion()
    }

    /** False when the extra background details (sails, maps, ship's wheel...) should be left out. */
    fun showDecorations(): Boolean {
        val s = _settings.value
        return !s.reduceDecorations && !s.lowPower
    }

    /** A tap's feedback: a light vibration and/or a click, each only if switched on. */
    fun tap(haptic: HapticFeedback?) {
        val s = _settings.value
        if (s.haptics) runCatching { haptic?.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
        if (s.sounds) runCatching { playClick?.invoke() }
    }

    /** 0 = weeks start on Monday (default), 1 = on Sunday. */
    fun weekShift(): Int = if (_settings.value.weekStartsSunday) 1 else 0

    private const val KEY = "mugi_motion"
}
