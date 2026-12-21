package com.mugiverse.community.ui

import java.text.DateFormat
import java.util.Date
import java.util.TimeZone

internal actual fun clockLabel(at: Long): String = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(at))

internal actual fun localDay(at: Long): Long = Math.floorDiv(at + TimeZone.getDefault().getOffset(at), 86_400_000L)

internal actual fun dateLabel(at: Long): String = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(at))
