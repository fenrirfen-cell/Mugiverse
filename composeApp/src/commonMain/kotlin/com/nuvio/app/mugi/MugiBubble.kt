package com.nuvio.app.mugi

import com.nuvio.app.voyage.VoyageBridge

/** Where the floating worlds bubble is, and where its worlds go when it opens. All sizes in one unit (pixels). */
object MugiBubble {
    private const val KEY = "mugi_bubble"

    data class Spot(val x: Float, val y: Float)

    /** On the right, a third of the way down (owner's pick, Dec 26), until you drag it somewhere. */
    val first = Spot(1f, 0.334f)

    fun load(): Spot = read(runCatching { VoyageBridge.load(KEY) }.getOrNull())
    fun save(at: Spot) { runCatching { VoyageBridge.save(KEY, "${at.x} ${at.y}") } }

    fun read(text: String?): Spot {
        val (x, y) = text?.split(' ')?.mapNotNull { it.toFloatOrNull()?.takeIf { f -> f in 0f..1f } }?.takeIf { it.size == 2 } ?: return first
        return Spot(x, y)
    }

    /**
     * Half of the worlds go above the bubble and half below it, always in the same order (owner, Dec 26). What doesn't fit
     * on one side goes to the other, and what fits on neither gets a second column. The names are on the inner side.
     */
    class Plan(val above: Int, val left: Boolean, private val fits: Int, private val x: Float, private val y: Float, private val size: Float, private val step: Float, private val column: Float) {
        fun iconX(i: Int): Float = x + (if (left) -1 else 1) * (i / fits) * column
        fun iconY(i: Int): Float = (i % fits).let { row -> y + (if (row < above) row - above else row - above + 1) * step }

        /** Which of [count] worlds is under the finger; null = none. The name counts too. */
        fun at(px: Float, py: Float, count: Int): Int? = (0 until count).firstOrNull { i ->
            val from = if (left) iconX(i) + size - column else iconX(i)
            px >= from && px < from + column && py >= iconY(i) - (step - size) / 2 && py < iconY(i) + size + (step - size) / 2
        }
    }

    fun plan(count: Int, x: Float, y: Float, width: Float, height: Float, size: Float, step: Float, column: Float): Plan {
        val up = (y / step).toInt().coerceAtLeast(0)
        val down = ((height - y - size) / step).toInt().coerceAtLeast(0)
        val fits = minOf(count, up + down).coerceAtLeast(1)
        val above = (fits / 2).coerceIn((fits - down).coerceIn(0, fits), minOf(up, fits))
        return Plan(above, x + size / 2 > width / 2, fits, x, y, size, step, column)
    }
}
