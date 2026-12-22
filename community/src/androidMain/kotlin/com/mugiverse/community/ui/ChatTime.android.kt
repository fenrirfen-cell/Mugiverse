package com.mugiverse.community.ui

import java.text.DateFormat
import java.util.Date
import java.util.TimeZone

internal actual fun clockLabel(at: Long): String = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(at))

internal actual fun localDay(at: Long): Long = Math.floorDiv(at + TimeZone.getDefault().getOffset(at), 86_400_000L)

internal actual fun dateLabel(at: Long): String = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(at))

internal actual fun localTimeAt(day: Int, hour: Int, minute: Int): Long = java.util.Calendar.getInstance().apply {
    add(java.util.Calendar.DAY_OF_YEAR, day)
    set(java.util.Calendar.HOUR_OF_DAY, hour)
    set(java.util.Calendar.MINUTE, minute)
    set(java.util.Calendar.SECOND, 0)
    set(java.util.Calendar.MILLISECOND, 0)
}.timeInMillis
