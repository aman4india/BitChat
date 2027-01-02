package com.aman4india.backrow.ui.components

import android.content.Context
import android.text.format.DateFormat
import android.text.format.DateUtils

fun formatTime(context: Context, time: Long): String = DateFormat.getTimeFormat(context).format(time)

/** The time for today, otherwise the day. */
fun formatWhen(context: Context, time: Long): String =
    if (DateUtils.isToday(time)) formatTime(context, time) else formatDay(context, time)

fun formatDay(context: Context, time: Long): String = when {
    DateUtils.isToday(time) -> "Today"
    DateUtils.isToday(time + DateUtils.DAY_IN_MILLIS) -> "Yesterday"
    System.currentTimeMillis() - time < 6 * DateUtils.DAY_IN_MILLIS ->
        DateUtils.formatDateTime(context, time, DateUtils.FORMAT_SHOW_WEEKDAY)
    else -> DateUtils.formatDateTime(context, time, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH)
}

fun formatAgo(time: Long): String {
    val minutes = (System.currentTimeMillis() - time) / DateUtils.MINUTE_IN_MILLIS
    return when {
        minutes < 1 -> "Just now"
        minutes < 60 -> "$minutes min ago"
        else -> "${minutes / 60} hr ago"
    }
}
