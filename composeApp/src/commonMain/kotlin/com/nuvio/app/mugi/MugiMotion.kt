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
    val lowPower: Boolean = false,
    /** Calendars (Read and Ani-Drama) start the week on Sunday instead of Monday. */
    val weekStartsSunday: Boolean = false,
    /** Spotlight moves to the next title every 8 seconds (paused while you scroll or touch it). */
    val spotlightAutoplay: Boolean = true,
    /** MugiVerse style: Modern (smooth gold hat, matte compass) instead of Voyage (woven hat, brass). */
    val modernLook: Boolean = false,
    /** Custom functional accent (#RRGGBB); null = the theme's default light blue. */
    val accentHex: String? = null,
)

object MugiMotion {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val _settings = MutableStateFlow(MugiMotionSettings())
    val settings: StateFlow<MugiMotionSettings> = _settings.asStateFlow()

    /** Modern look on/off as Compose state, so every screen restyles straight away when it changes. */
    val modernLookState = androidx.compose.runtime.mutableStateOf(false)

    /** Set by the Android app: a short system click sound (only used when sound effects are on). */
    var playClick: (() -> Unit)? = null

    /** Reads the saved choices (called once the app's storage is wired up). */
    fun load() {
        VoyageBridge.load(KEY)?.let { raw ->
            runCatching { json.decodeFromString(MugiMotionSettings.serializer(), raw) }.getOrNull()?.let {
                _settings.value = it
                modernLookState.value = it.modernLook
            }
        }
    }

    fun update(next: MugiMotionSettings) {
        _settings.value = next
        modernLookState.value = next.modernLook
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
        // Modern look has no sails, maps or ship's wheel
        return !s.reduceDecorations && !s.lowPower && !modernLookState.value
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
