package com.suijian.notes.util

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * Time formatting follows the device locale and time zone. Stored timestamps stay UTC epoch millis.
 * Relative labels ("今天 14:03") are only used where a quick glance matters.
 */
object TimeFormatter {

    fun full(epochMillis: Long): String {
        val formatter = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withZone(ZoneId.systemDefault())
            .withLocale(Locale.getDefault())
        return formatter.format(Instant.ofEpochMilli(epochMillis))
    }

    fun date(epochMillis: Long): String {
        val formatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
            .withZone(ZoneId.systemDefault())
            .withLocale(Locale.getDefault())
        return formatter.format(Instant.ofEpochMilli(epochMillis))
    }

    /** Compact, locale-aware label for note lists. */
    fun listLabel(epochMillis: Long, now: Long = System.currentTimeMillis()): String {
        val zone = ZoneId.systemDefault()
        val time = Instant.ofEpochMilli(epochMillis).atZone(zone)
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val date = time.toLocalDate()
        val timeFormatter = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
            .withLocale(Locale.getDefault())
        return when {
            date == today -> timeFormatter.format(time)
            date == today.minusDays(1) -> "昨天 " + timeFormatter.format(time)
            date.year == today.year -> DateTimeFormatter.ofPattern("M月d日", Locale.getDefault()).format(date)
            else -> DateTimeFormatter.ofPattern("yyyy年M月d日", Locale.getDefault()).format(date)
        }
    }

    fun fileStamp(epochMillis: Long = System.currentTimeMillis()): String =
        DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
            .withZone(ZoneId.systemDefault())
            .withLocale(Locale.getDefault())
            .format(Instant.ofEpochMilli(epochMillis))
}
