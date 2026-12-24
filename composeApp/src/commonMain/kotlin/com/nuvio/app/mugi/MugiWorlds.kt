package com.nuvio.app.mugi

import com.nuvio.app.features.shorts.ShortsBridge
import com.nuvio.app.features.tube.TubeBridge
import com.nuvio.app.voyage.VoyageBridge
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.round

/**
 * MugiVerse's worlds (owner, Dec 22). The round button in the bottom bar opens them as cards; Home stays the home of
 * the world you're in. A new world is one more entry here plus its card in [MugiWorldsHost]: nothing else moves.
 */
enum class MugiWorld(val title: String) { WATCH("Watch"), READ("Read"), SHORTS("Shorts"), TUBE("MugiTube") }

object MugiWorlds {
    private const val KEY = "mugi_world"

    /** The world Cinema's screen shows: Watch, Shorts or Tube. (Read has its own screen, with its own lock.) */
    private val _current = MutableStateFlow(MugiWorld.WATCH)
    val current: StateFlow<MugiWorld> = _current.asStateFlow()

    /** The cards, opened from [front]. Each opening is its own [id], so nothing is left over from the one before. */
    data class Deck(val id: Int, val front: MugiWorld)

    /** null = closed. */
    private val _deck = MutableStateFlow<Deck?>(null)
    val deck: StateFlow<Deck?> = _deck.asStateFlow()
    private var opened = 0

    private var restored = false

    /** Once per start: back in Shorts or Tube if that's where you were (only when the app opens on "Last used"). */
    fun restore() {
        if (restored) return
        restored = true
        val saved = runCatching { VoyageBridge.load(KEY) }.getOrNull()
        if (MugiStartup.value != MugiStartup.Start.LAST) return
        if (saved == MugiWorld.SHORTS.name && ShortsBridge.available) _current.value = MugiWorld.SHORTS
        if (saved == MugiWorld.TUBE.name && TubeBridge.available) _current.value = MugiWorld.TUBE
    }

    fun show(world: MugiWorld) {
        restored = true
        if (world == MugiWorld.READ || _current.value == world) return
        _current.value = world
        runCatching { VoyageBridge.save(KEY, world.name) }
    }

    fun openDeck(front: MugiWorld) { _deck.value = Deck(++opened, front) }
    fun closeDeck() { _deck.value = null }

    /** 0..1 of the way from [from] to [to], eased at both ends (for cross-fades during the card's growth). */
    fun between(value: Float, from: Float, to: Float): Float {
        val t = ((value - from) / (to - from)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    fun available(readAvailable: Boolean): List<MugiWorld> = MugiWorld.entries.filter {
        when (it) {
            MugiWorld.WATCH -> true
            MugiWorld.READ -> readAvailable
            MugiWorld.SHORTS -> ShortsBridge.available
            MugiWorld.TUBE -> TubeBridge.available
        }
    }

    /**
     * How far card [index] is from the front (0 = in front, -1 = one to the left). With three or more cards they go
     * round in a ring; with two they sit side by side.
     */
    fun offset(index: Int, position: Float, count: Int): Float {
        val d = index - position
        return if (count < 3) d else d - count * round(d / count)
    }

    /** The card in front at [position], also after going round the ring. */
    fun front(position: Float, count: Int): Int = if (count <= 0) 0 else ((round(position).toInt() % count) + count) % count

    /** In a ring, a card fades out as it passes behind the others to the opposite side. */
    fun visibility(offset: Float, count: Int): Float =
        if (count < 3) 1f else ((count / 2f - abs(offset)) / 0.25f).coerceIn(0f, 1f)
}
