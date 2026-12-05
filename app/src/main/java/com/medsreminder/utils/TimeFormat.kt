package com.medsreminder.utils

import android.content.Context
import android.text.format.DateFormat
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * Formats clock times the way the user set their phone (12 h or 24 h), so the app, its
 * notifications and its widgets all show a dose time in the same form.
 */
object TimeFormat {
    private val format24h: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    private val format12h: DateTimeFormatter = DateTimeFormatter.ofPattern("hh:mm a")

    fun is24Hour(context: Context): Boolean = DateFormat.is24HourFormat(context)

    fun format(context: Context, time: LocalTime): String =
        time.format(if (is24Hour(context)) format24h else format12h)
}
