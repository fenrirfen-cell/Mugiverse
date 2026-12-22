package com.mugiverse.community.ui

/** The phone's own clock time for a message, in its language ("5:42 PM"). */
internal expect fun clockLabel(at: Long): String

/** Day number in the phone's time zone, so messages can be split into Today, Yesterday and dates. */
internal expect fun localDay(at: Long): Long

/** A short date in the phone's language ("Dec 18, 2026"). */
internal expect fun dateLabel(at: Long): String

/** [hour]:[minute] on the phone's clock, [day] days from today. */
internal expect fun localTimeAt(day: Int, hour: Int, minute: Int): Long

internal fun dayLabel(at: Long, now: Long): String = when (localDay(now) - localDay(at)) {
    0L -> "Today"
    1L -> "Yesterday"
    else -> dateLabel(at)
}
