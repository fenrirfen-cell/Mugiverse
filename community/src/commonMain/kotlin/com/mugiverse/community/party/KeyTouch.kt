package com.mugiverse.community.party

import kotlin.math.abs
import kotlin.math.max

/** A key and where it is, in dp. */
data class KeySpot(val id: String, val x: Float, val y: Float, val w: Float, val h: Float)

/**
 * Which key a thumb meant. Thumbs land next to the middle, more so on small keys: a tap between two keys counts for the
 * closest one, and near an edge the letter that fits the word better wins (after "q" more likely "u" than "i"). The
 * middle of a key is always that key. Everything happens on the device; pure logic, tested with pretend thumbs.
 */
object KeyTouch {
    const val SPACE = "space"
    const val SIGNS = "123"
    const val LETTERS = "abc"
    const val SEND = "Send"

    /** How far thumbs land from where they aim, in dp. */
    private const val SPREAD = 9f

    /** Rows of keys, each with its share of the width. */
    fun spots(rows: List<List<Pair<String, Float>>>, width: Float, keyHeight: Float, gapX: Float, gapY: Float): List<KeySpot> = buildList {
        rows.forEachIndexed { r, row ->
            val one = (width - gapX * (row.size - 1)) / row.sumOf { it.second.toDouble() }.toFloat()
            var x = 0f
            row.forEach { (id, share) ->
                add(KeySpot(id, x, r * (keyHeight + gapY), one * share, keyHeight))
                x += one * share + gapX
            }
        }
    }

    fun row(keys: String): List<Pair<String, Float>> = keys.map { it.toString() to 1f }

    /** [before] = the letter typed last (null: start of a word). [english]: the letter guess only knows English. */
    fun pick(spots: List<KeySpot>, x: Float, y: Float, before: Char?, english: Boolean): KeySpot? {
        spots.firstOrNull { abs(x - it.x - it.w / 2) <= it.w * 0.3f && abs(y - it.y - it.h / 2) <= it.h * 0.35f }?.let { return it }
        return spots.maxByOrNull { k ->
            // wide keys count from their edge, letters from their middle
            val dx = max(0f, abs(x - k.x - k.w / 2) - max(0f, k.w / 2 - 15f))
            val dy = max(0f, abs(y - k.y - k.h / 2) - max(0f, k.h / 2 - 20f))
            -(dx * dx + dy * dy) / (2 * SPREAD * SPREAD) + if (english) 0.5f * likely(before, k.id) else 0f
        }
    }

    /** How likely [id] follows [before] (0 = always, more negative = rarer). */
    internal fun likely(before: Char?, id: String): Float {
        val c = id.singleOrNull()?.lowercaseChar()?.takeIf { it in 'a'..'z' } ?: return -3.5f
        val b = before?.lowercaseChar()?.takeIf { it in 'a'..'z' }
        val row = if (b == null) 0 else b - 'a' + 1
        return -(NEXT[row * 26 + (c - 'a')] - 'a') / 2.5f
    }

    // how often each letter follows another in English text: 27 rows (start of a word, a to z) of 26 letters
    private const val NEXT: String =
        "gighhhkkgoliihhgqhfgjjjkoqqighpmiuirmfgfwiyfgejlpnlqfojleopuhhqeqofnzhjmerspgs" +
        "fqknenufivggmqdnsilfiqrwmwfmnicnnpdrojnogoukhliorrlwinhgjhlrnupfifojkefgrlmhjv" +
        "fmmmhhotdxzijmdozgmjizvslzipmncpihfztiihinzgfjhprwmqesqrbrwrfzsmlpfmzlkhltsumw" +
        "kihiigjvrvogidfjqiffvkwlylhwnrcowwjpmvwodnlvgsftjwowfmllboiugrrkqkmnymgjjqhwqw" +
        "gppidemsevsgkqgmyngihoqyjzeiqkcmruhzqkimgftniniqtzozfrhffjfqiullolfntpfeklqwlw" +
        "lkihpikskokhhdihreighjintsdspleoqkhzlgqoghvfkfirsuhzhnpprpwoqwwonwoqnnjmatskwv" +
        "gpjkdojsgzlkjgfnzighjmoyixjriocpnigwmkophisngdhqmslvfpkoekuefzqlnpglzfhjgqnphu" +
        "kikkflkrhywfhfmgzdgftszozydtlubqqzfzwurpklzrnowttytxeromfrsedynmohfpzgiossltxv" +
        "gmelfhongvzmknqewqmdqsxkitkmknioiqhppfjjhcrifeomjuspfrnmbluuewwnisjutjrqqrwskn"
}
