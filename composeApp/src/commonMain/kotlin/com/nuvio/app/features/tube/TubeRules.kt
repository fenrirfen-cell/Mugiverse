package com.nuvio.app.features.tube

/** The small rules of Tube: links, times and dates. No Android, all tested. */
object TubeRules {
    private val id = Regex("[A-Za-z0-9_-]{11}")
    private val inLink = Regex("(?:youtu\\.be/|youtube(?:-nocookie)?\\.com/(?:watch\\?(?:[^#\\s]*&)?v=|shorts/|live/|embed/|v/))([A-Za-z0-9_-]{11})(?![A-Za-z0-9_-])", RegexOption.IGNORE_CASE)
    private val channelId = Regex("/channel/(UC[A-Za-z0-9_-]{22})")

    /** The video in a YouTube link; null for anything else (also for a plain word of 11 letters). */
    fun videoId(link: String): String? = inLink.find(link)?.groupValues?.get(1)

    fun isVideoId(text: String): Boolean = id.matches(text)

    /** The same channel can be written in more than one way; this is what they have in common. */
    fun channelKey(url: String): String =
        channelId.find(url)?.groupValues?.get(1) ?: url.substringAfter("://").removePrefix("www.").removePrefix("m.").trimEnd('/').lowercase()

    fun picture(videoId: String): String = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

    /** 14:08, 1:02:03; empty when the length isn't known (or it's live). */
    fun clock(seconds: Long): String {
        if (seconds <= 0) return ""
        val h = seconds / 3600
        val m = seconds % 3600 / 60
        val s = (seconds % 60).toString().padStart(2, '0')
        return if (h > 0) "$h:${m.toString().padStart(2, '0')}:$s" else "$m:$s"
    }

    fun ago(at: Long, now: Long): String {
        if (at <= 0) return ""
        val passed = (now - at).coerceAtLeast(0)
        val days = passed / DAY
        fun many(n: Long, what: String) = if (n == 1L) "1 $what ago" else "$n ${what}s ago"
        return when {
            passed < 60 * 60_000L -> many((passed / 60_000L).coerceAtLeast(1), "minute")
            days < 1 -> many(passed / (60 * 60_000L), "hour")
            days < 2 -> "yesterday"
            days < 7 -> many(days, "day")
            days < 31 -> many(days / 7, "week")
            days < 365 -> many((days / 30).coerceAtMost(11), "month")
            else -> many(days / 365, "year")
        }
    }

    /** Out for less than a day. */
    fun isNew(at: Long, now: Long): Boolean = at > 0 && now - at < DAY

    fun left(position: Long, length: Long): String {
        if (length <= 0) return ""
        val minutes = (length - position).coerceAtLeast(0) / 60
        return when {
            minutes < 1 -> "less than a minute left"
            minutes < 60 -> "$minutes min left"
            else -> "${minutes / 60} h ${minutes % 60} min left"
        }
    }

    /** Started, and not as good as over. */
    fun unfinished(position: Long, length: Long): Boolean =
        position >= 10 && (length <= 0 || (length - position > 15 && position < length * 95 / 100))

    /** "1:05:15" in seconds. */
    fun seconds(clock: String): Long = clock.split(':').fold(0L) { sum, part -> sum * 60 + (part.trim().toLongOrNull() ?: return 0) }

    private val since = Regex("(\\d+) ?(seconds?|secs?|s|minutes?|mins?|m|hours?|hrs?|h|days?|d|weeks?|wks?|w|months?|mos?|years?|yrs?|y) ago")

    /** About when "3 weeks ago" was. YouTube also writes it short: "3w ago", "Streamed 11h ago". */
    fun whenWas(ago: String, now: Long): Long {
        val m = since.find(ago) ?: return 0
        val unit = m.groupValues[2]
        val one = when {
            unit.startsWith("mo") -> 30 * DAY + DAY / 2
            unit.startsWith("s") -> 1_000L
            unit.startsWith("m") -> 60_000L
            unit.startsWith("h") -> 3_600_000L
            unit.startsWith("d") -> DAY
            unit.startsWith("w") -> 7 * DAY
            else -> 365 * DAY
        }
        return now - m.groupValues[1].toLong() * one
    }

    /** 950, 1.2K, 31K, 2.1M */
    fun short(n: Long): String {
        fun cut(of: Long, letter: String): String {
            val tenths = n * 10 / of
            return if (tenths < 100 && tenths % 10 != 0L) "${tenths / 10}.${tenths % 10}$letter" else "${tenths / 10}$letter"
        }
        return when {
            n < 1_000 -> n.toString()
            n < 1_000_000 -> cut(1_000, "K")
            n < 1_000_000_000 -> cut(1_000_000, "M")
            else -> cut(1_000_000_000, "B")
        }
    }

    /** "69,771,910 views" as "69M views"; anything else as it is. */
    fun shortViews(text: String): String {
        val m = Regex("(\\d{1,3}(?:,\\d{3})+) (\\w+)").matchEntire(text.trim()) ?: return text.trim()
        return short(m.groupValues[1].replace(",", "").toLongOrNull() ?: return text) + " " + m.groupValues[2]
    }

    /** One from each list in turn, so no single kind fills the page; every video once. */
    fun mix(lists: List<List<TubeVideo>>, without: Set<String> = emptySet()): List<TubeVideo> {
        val seen = without.toMutableSet()
        val out = mutableListOf<TubeVideo>()
        for (i in 0 until (lists.maxOfOrNull { it.size } ?: 0)) for (l in lists) l.getOrNull(i)?.let { if (seen.add(it.id)) out += it }
        return out
    }

    const val SITE = "https://m.youtube.com/"

    private fun inLink(words: String): String = words.trim().encodeToByteArray().joinToString("") { b ->
        val c = (b.toInt() and 0xFF)
        if (c.toChar() in 'a'..'z' || c.toChar() in 'A'..'Z' || c.toChar() in '0'..'9') c.toChar().toString() else "%" + c.toString(16).uppercase().padStart(2, '0')
    }

    /** The same search on YouTube's own website. */
    fun searchPage(words: String): String = SITE + "results?search_query=" + inLink(words)

    /** Makes one list of these videos on YouTube (it takes at most 50), which you can save there. */
    fun listPage(ids: List<String>, name: String): String =
        "https://www.youtube.com/watch_videos?video_ids=" + ids.filter(::isVideoId).distinct().take(50).joinToString(",") + "&title=" + inLink(name)

    /** Google's own page for signing in to YouTube, which brings you back to YouTube. */
    const val SIGN_IN = "https://accounts.google.com/ServiceLogin?service=youtube&uilel=3&passive=true&continue=https%3A%2F%2Fwww.youtube.com%2Fsignin%3Faction_handle_signin%3Dtrue%26app%3Dm%26next%3D%252F"

    private val google = Regex("(?:accounts|myaccount|gds|consent)\\.google\\.(?:com|co|com?\\.[a-z]{2}|[a-z]{2})")

    /** Pages Google leads you through while you sign in. */
    fun onSignIn(link: String): Boolean = secureHost(link)?.let { google.matches(it) } == true

    private fun secureHost(link: String): String? =
        if (!link.startsWith("https://", ignoreCase = true)) null
        else link.substring(8).substringBefore('/').substringBefore('?').substringBefore('#').lowercase().takeIf { '@' !in it && '\\' !in it }

    /** Under which heading a video stands in History. The days are the phone's own. */
    fun heading(day: Long, today: Long): String = when {
        day >= today -> "Today"
        day == today - 1 -> "Yesterday"
        day > today - 7 -> "Last days"
        else -> "Earlier"
    }

    private val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    private val weekdays = listOf("Thursday", "Friday", "Saturday", "Sunday", "Monday", "Tuesday", "Wednesday")

    /** A day the way YouTube's history names it: Today, Yesterday, Monday, Dec 12, Dec 12, 2025. [day] counts from 1970. */
    fun dayName(day: Long, today: Long): String {
        if (day >= today) return "Today"
        if (day == today - 1) return "Yesterday"
        if (day > today - 7) return weekdays[(day % 7).toInt()]
        val (y, m, d) = date(day)
        return "${months[m - 1]} $d" + if (y == date(today).first) "" else ", $y"
    }

    private fun date(day: Long): Triple<Long, Int, Int> {
        val z = day + 719_468
        val era = z / 146_097
        val doe = z % 146_097
        val yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365
        val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        val mp = (5 * doy + 2) / 153
        val m = (if (mp < 10) mp + 3 else mp - 9).toInt()
        return Triple(yoe + era * 400 + if (m <= 2) 1 else 0, m, (doy - (153 * mp + 2) / 5 + 1).toInt())
    }

    /** Pages that may open in Tube's website view: YouTube itself, and Google's question about cookies. */
    fun onSite(link: String): Boolean {
        val host = secureHost(link) ?: return false
        return host == "youtube.com" || host.endsWith(".youtube.com") || host == "youtu.be" || host == "consent.google.com"
    }

    private const val DAY = 86_400_000L

    /** Pulled far enough down (dp), or let go while going down fast (dp a second). Going back up means no. */
    fun pulledAway(far: Float, speed: Float): Boolean = speed > -300f && (far > 110f || (far > 24f && speed > 900f))

    /** What plays by itself after [v]. Never one you'd have to pay for, unless you were already watching one. */
    fun after(v: TubeVideo?, line: List<TubeVideo>): TubeVideo? =
        line.drop(line.indexOfFirst { it.id == v?.id } + 1).firstOrNull { !it.members || v?.members == true }
}
