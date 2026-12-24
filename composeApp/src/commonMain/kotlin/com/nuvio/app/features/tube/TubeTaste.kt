package com.nuvio.app.features.tube

/**
 * What you like, worked out on the phone from what you watched, saved, searched for and follow. Nothing of it leaves
 * the phone. The idea (learn from watching and skipping, and leave out what has nothing to do with you) is Flow's,
 * a GPL-3.0 app; the code is ours.
 *
 * YouTube fills its lists for strangers with popular music and holiday mixes. Those are what this keeps out.
 */
class TubeTaste private constructor(private val words: Map<String, Float>, private val channels: Map<String, Float>, /** You play music here yourself. */ val music: Boolean) {

    val empty: Boolean get() = words.values.none { it > 0 } && channels.values.none { it > 0 }

    /** How well a video fits: 0 or less has nothing to do with you. */
    fun score(v: TubeVideo): Float {
        val by = channelOf(v)?.let { channels[it] } ?: 0f
        val found = wordsOf(v.title + " " + v.channel).sumOf { (words[it] ?: 0f).toDouble() }.toFloat()
        return by * 1.5f + found
    }

    fun fits(v: TubeVideo): Boolean = if (isMusic(v) && !music) false else score(v) > 0.3f

    /** The best of [videos] first. What YouTube put near the top of its list still counts a little. */
    fun best(videos: List<TubeVideo>): List<TubeVideo> =
        videos.filter(::fits).withIndex().sortedByDescending { (i, v) -> minOf(score(v), 4f) - i * 0.12f }.map { it.value }

    /** What to look for when your videos have nothing more to show: your channels, then your searches. */
    fun searches(data: TubeData): List<String> {
        val names = data.watched.filter { weight(it) > 0 }.map { it.video.channel } + data.saved.map { it.channel }
        val often = names.filter { it.isNotBlank() }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
        return (data.searched.take(5) + often.take(10)).distinctBy { it.lowercase() }
    }

    companion object {
        fun of(data: TubeData): TubeTaste {
            val words = mutableMapOf<String, Float>()
            val channels = mutableMapOf<String, Float>()
            fun learn(v: TubeVideo, much: Float) {
                wordsOf(v.title + " " + v.channel).forEach { words[it] = (words[it] ?: 0f) + much }
                channelOf(v)?.let { channels[it] = (channels[it] ?: 0f) + much }
            }
            // newer ones say more
            data.watched.take(120).forEachIndexed { i, w -> learn(w.video, weight(w) / (1f + i / 25f)) }
            data.saved.take(60).forEach { learn(it, 0.8f) }
            data.searched.forEach { q -> wordsOf(q).forEach { words[it] = (words[it] ?: 0f) + 0.7f } }
            data.channels.forEach { c -> channels[c.key] = (channels[c.key] ?: 0f) + 1f }
            val liked = data.watched.filter { weight(it) > 0 }.map { it.video } + data.saved
            return TubeTaste(words, channels, liked.any(::isMusic))
        }

        /** Seen to the end counts most; left almost at once counts against it. */
        fun weight(w: TubeWatched): Float = when {
            w.position >= 60 || w.part >= 0.3f -> 0.5f + w.part * 0.5f
            w.position < 20 -> if (w.position >= 1 && w.at > 0) -0.3f else 0f
            else -> 0.2f
        }

        private fun channelOf(v: TubeVideo): String? = v.channelUrl.takeIf { it.isNotEmpty() }?.let(TubeRules::channelKey)

        private val split = Regex("[^\\p{L}\\p{N}]+")
        /** Words that say nothing about what a video is about. */
        private val plain = (
            "the and for you your with this that from are was were what when why how who his her she him they them our out all not but can will just more most into over than then " +
                "one two new best top part full episode official video videos hd 4k live ft feat vs 2020 2021 2022 2023 2024 2025 2026 2027 ever every time first last get got has have had its it's about after before first we me my in on of to is it at by an as be so if do no up or"
            ).split(' ').toSet()

        fun wordsOf(text: String): Set<String> =
            text.lowercase().split(split).filter { it.length >= 3 && it !in plain && !it.all { c -> c.isDigit() } }.map { if (it.length > 4 && it.endsWith("s") && !it.endsWith("ss")) it.dropLast(1) else it }.toSet()

        private val song = Regex("(official (music |lyric |hd )?video|official audio|music video|lyrics?\\b|playlist|greatest hits|(top|best|hits?|christmas) (of )?(\\w+ )?(songs?|hits)|songs? (of )?all time|nonstop|party mix|\\bmix (19|20)\\d\\d|deep house|lofi|lo-fi|\\boldies\\b|christmas (music|oldies))", RegexOption.IGNORE_CASE)

        fun isMusic(v: TubeVideo): Boolean = song.containsMatchIn(v.title) || v.channel.endsWith("VEVO") || v.channel.endsWith("- Topic") || v.channel.endsWith(" Music")
    }
}
