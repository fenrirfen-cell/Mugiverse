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
        val days = (now - at).coerceAtLeast(0) / DAY
        fun many(n: Long, what: String) = if (n == 1L) "1 $what ago" else "$n ${what}s ago"
        return when {
            days < 1 -> "today"
            days < 2 -> "yesterday"
            days < 7 -> many(days, "day")
            days < 31 -> many(days / 7, "week")
            days < 365 -> many((days / 30).coerceAtMost(11), "month")
            else -> many(days / 365, "year")
        }
    }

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

    private const val DAY = 86_400_000L
}
