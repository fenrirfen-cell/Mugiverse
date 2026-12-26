package com.nuvio.app.mugi

import com.nuvio.app.voyage.VoyageBridge

/** Where the floating worlds bubble is, and where its worlds go when it opens. All sizes in one unit (pixels). */
object MugiBubble {
    private const val KEY = "mugi_bubble"

    data class Spot(val x: Float, val y: Float)

    /** Low on the right, by your thumb, until you drag it somewhere. */
    val first = Spot(1f, 0.86f)

    fun load(): Spot = read(runCatching { VoyageBridge.load(KEY) }.getOrNull())
    fun save(at: Spot) { runCatching { VoyageBridge.save(KEY, "${at.x} ${at.y}") } }

    fun read(text: String?): Spot {
        val (x, y) = text?.split(' ')?.mapNotNull { it.toFloatOrNull()?.takeIf { f -> f in 0f..1f } }?.takeIf { it.size == 2 } ?: return first
        return Spot(x, y)
    }

    /** The world you're in is nearest to the bubble; the others keep their order from the far end. */
    fun order(worlds: List<MugiWorld>, current: MugiWorld): List<MugiWorld> = worlds.filter { it == current } + worlds.filter { it != current }.reversed()

    /** The worlds go up from a bubble in the lower half and down from one in the upper half; the names are on the inner side. */
    class Plan(val up: Boolean, val left: Boolean, val rows: Int, private val x: Float, private val y: Float, private val size: Float, private val step: Float, private val column: Float) {
        fun iconX(i: Int): Float = x + (if (left) -1 else 1) * (i / rows) * column
        fun iconY(i: Int): Float = y + (if (up) -1 else 1) * (i % rows + 1) * step

        /** Which of [count] worlds is under the finger; null = none. The name counts too. */
        fun at(px: Float, py: Float, count: Int): Int? = (0 until count).firstOrNull { i ->
            val from = if (left) iconX(i) + size - column else iconX(i)
            px >= from && px < from + column && py >= iconY(i) - (step - size) / 2 && py < iconY(i) + size + (step - size) / 2
        }
    }

    fun plan(x: Float, y: Float, width: Float, height: Float, size: Float, step: Float, column: Float): Plan {
        val up = y + size / 2 > height / 2
        val room = if (up) y else height - y - size
        return Plan(up, x + size / 2 > width / 2, (room / step).toInt().coerceAtLeast(1), x, y, size, step, column)
    }
}
