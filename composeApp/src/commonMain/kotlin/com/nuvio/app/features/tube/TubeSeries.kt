package com.nuvio.app.features.tube

/** One video of a series. [number] sorts; [label] is what you read, "Part 2" or "S2 E4". */
data class TubePart(val number: Int, val label: String, val video: TubeVideo)

/**
 * The other parts of a series, by their titles: the same channel, the same name, another number (owner, Dec 26).
 * YouTube doesn't say what belongs together, so this only knows what the titles tell.
 */
object TubeSeries {
    private class Mark(val number: Int, val label: String, val name: String, val before: Boolean)

    private val season = Regex("""\b(?:s|season\s+)(\d{1,2})[\s,:.\-]*(?:e|ep|episode)\.?\s*(\d{1,3})\b""", RegexOption.IGNORE_CASE)
    private val counted = Regex("""\b(part|pt|episode|ep|chapter|vol|volume|day)\b\.?\s*#?\s*(\d{1,4}|one|two|three|four|five|six|seven|eight|nine|ten|i{1,3}|iv|vi{0,3}|ix|x)\b""", RegexOption.IGNORE_CASE)
    private val glued = Regex("""\b(part|pt|ep)(\d{1,4})\b""", RegexOption.IGNORE_CASE)
    private val hash = Regex("""(?:^|\s)#(\d{1,4})\b""")
    private val outOf = Regex("""[(\[](\d{1,3})\s*/\s*\d{1,3}[)\]]""")
    private val words = listOf("one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten")
    private val roman = listOf("i", "ii", "iii", "iv", "v", "vi", "vii", "viii", "ix", "x")
    private val breaks = Regex("""\s*[|:\u2013\u2014\u2022]\s*|\s+-\s+|\s+-$|^-\s+""")
    private val signs = Regex("""[^\p{L}\p{N}]+""")

    private fun plain(text: String) = text.lowercase().replace(signs, " ").trim()

    private fun mark(title: String): Mark? {
        fun made(m: MatchResult, number: Int, label: String): Mark? {
            // the name is what stands right before the number ("Lost in Rome | Travels, part 3"), or else right after it
            val before = title.substring(0, m.range.first).split(breaks).map(::plain).lastOrNull { it.isNotEmpty() }
            val name = before ?: title.substring(m.range.last + 1).split(breaks).map(::plain).lastOrNull { it.isNotEmpty() }
            return name?.takeIf { n -> n.count { it.isLetter() } >= 2 }?.let { Mark(number, label, it, before != null) }
        }
        season.find(title)?.let { m ->
            val (s, e) = m.destructured
            return made(m, s.toInt() * 1_000 + e.toInt(), "S${s.toInt()} E${e.toInt()}")
        }
        (counted.find(title) ?: glued.find(title))?.let { m ->
            val said = m.groupValues[2].lowercase()
            val n = said.toIntOrNull() ?: (words.indexOf(said) + 1).takeIf { it > 0 } ?: (roman.indexOf(said) + 1)
            val kind = when (m.groupValues[1].lowercase()) { "episode", "ep" -> "Episode"; "chapter" -> "Chapter"; "vol", "volume" -> "Volume"; "day" -> "Day"; else -> "Part" }
            return if (n > 0) made(m, n, "$kind $n") else null
        }
        return (outOf.find(title) ?: hash.find(title))?.let { m -> m.groupValues[1].toInt().let { n -> made(m, n, "Part $n") } }
    }

    /** What to look for to find the other parts; null when the title doesn't say it's one of more. */
    fun search(v: TubeVideo): String? = mark(v.title)?.let { "${it.name} ${v.channel}".trim() }

    private fun sameChannel(a: TubeVideo, b: TubeVideo) =
        if (a.channelUrl.isNotEmpty() && b.channelUrl.isNotEmpty()) TubeRules.channelKey(a.channelUrl) == TubeRules.channelKey(b.channelUrl)
        else a.channel.isNotBlank() && a.channel.equals(b.channel, true)

    /** The parts in their order, [v] among them. Empty when there's no other one. */
    fun parts(v: TubeVideo, others: List<TubeVideo>): List<TubePart> {
        val own = others.filter { it.id != v.id && (sameChannel(v, it)) }
        val here = mark(v.title)
        // the first one often has no number: "The long walk", then "The long walk part 2"
        val name = here?.name ?: plain(v.title).takeIf { n -> n.isNotEmpty() && own.any { o -> mark(o.title)?.let { it.before && it.name == n } == true } } ?: return emptyList()
        val found = (listOf(v) + own).mapNotNull { o ->
            val m = mark(o.title)
            when {
                m != null -> if (m.name == name && (here == null || m.before == here.before)) TubePart(m.number, m.label, o) else null
                plain(o.title) == name -> TubePart(1, "Part 1", o)
                else -> null
            }
        }
        // a number once: the one you're watching, or else the one that says it
        return found.sortedBy { if (it.video.id == v.id) 0 else if (mark(it.video.title) != null) 1 else 2 }.distinctBy { it.number }.sortedBy { it.number }.takeIf { it.size > 1 }.orEmpty()
    }

    fun next(v: TubeVideo, parts: List<TubePart>): TubeVideo? = parts.getOrNull(parts.indexOfFirst { it.video.id == v.id }.takeIf { it >= 0 }?.plus(1) ?: -1)?.video
}
