package com.nuvio.app.mugi

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.core.build.AppFeaturePolicy
import com.nuvio.app.features.details.selectHeroTrailer
import com.nuvio.app.features.details.youtubePlaybackUrl
import com.nuvio.app.features.tmdb.TmdbMetadataService
import com.nuvio.app.features.trailer.TrailerPlaybackResolver
import com.nuvio.app.features.trailer.TrailerPlaybackSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/**
 * The trailer on the big Home card: two quiet seconds on a title, then it fades in without sound. Wi-Fi only unless you
 * allow mobile data (Profile, Appearance & Motion). A title without a trailer keeps its posters.
 */
object MugiTrailerPreview {
    /** Set by the Android app: true on mobile data or a hotspot that counts what you use. */
    var metered: () -> Boolean = { true }

    const val WAIT_MS = 2_000L

    /** Unit-tested. */
    internal fun allowed(on: Boolean, onMobileData: Boolean, metered: Boolean, reduceMotion: Boolean, supported: Boolean): Boolean =
        on && supported && !reduceMotion && (onMobileData || !metered)

    /** Old uploads in a small size only when there's nothing better (unit-tested). */
    internal fun sharp(all: List<com.nuvio.app.features.details.MetaTrailer>) = all.filter { (it.size ?: 0) >= 720 }.ifEmpty { all }

    /** Smaller than this it's a blur on the big card: the picture of the show stays instead. 0 is unknown (unit-tested). */
    internal fun tooSmall(height: Int): Boolean = height in 1 until 480

    /** Titles looked up since the app started that had no trailer (or whose trailer didn't play). */
    internal val none = HashSet<String>()
}

internal class MugiTrailerState(private val key: String?) {
    var source by mutableStateOf<TrailerPlaybackSource?>(null)
    var playing by mutableStateOf(false)
    var at by mutableFloatStateOf(0f)
    var muted by mutableStateOf(true)
        private set
    private var started by mutableStateOf(false)
    internal var looking by mutableStateOf(false)
    internal var done by mutableStateOf(false)

    val showing: Boolean get() = source != null && started && playing
    /** Looking for it or playing it: the card stays on this title. */
    val busy: Boolean get() = looking || (source != null && playing)

    fun ready() { started = true }
    fun progress(v: Float) { at = v.coerceIn(0f, 1f) }
    fun sound() { muted = !muted }
    fun over() {
        // it never started: don't look for it again
        if (!started && key != null) MugiTrailerPreview.none += key
        done = true; clear()
    }
    internal fun clear() { source = null; started = false; playing = false; at = 0f; muted = true; looking = false }
}

/** [key] is "type:id"; null for a title that can't have one. Stops as soon as [play] is false. */
@Composable
internal fun rememberMugiTrailer(key: String?, play: Boolean): MugiTrailerState {
    val state = remember(key) { MugiTrailerState(key) }
    val s by MugiMotion.settings.collectAsStateWithLifecycle()
    LaunchedEffect(state, play, s.trailerPreview, s.trailerOnMobileData) {
        if (!play) { state.clear(); return@LaunchedEffect }
        if (key == null || state.done || key in MugiTrailerPreview.none) return@LaunchedEffect
        if (!MugiTrailerPreview.allowed(s.trailerPreview, s.trailerOnMobileData, MugiTrailerPreview.metered(), MugiMotion.reduceMotion(), AppFeaturePolicy.heroTrailerPlaybackSupported)) {
            return@LaunchedEffect
        }
        delay(MugiTrailerPreview.WAIT_MS)
        state.looking = true
        try {
            val trailer = selectHeroTrailer(MugiTrailerPreview.sharp(TmdbMetadataService.trailersFor(key.substringAfter(':'), key.substringBefore(':'))))
            val found = trailer?.let { TrailerPlaybackResolver.resolveFromYouTubeUrl(it.youtubePlaybackUrl()) }
            if (found == null || found.videoUrl.isBlank() || MugiTrailerPreview.tooSmall(found.height)) { MugiTrailerPreview.none += key; state.done = true }
            else { state.source = found; state.playing = true }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            state.done = true
        } finally {
            state.looking = false
        }
    }
    return state
}
