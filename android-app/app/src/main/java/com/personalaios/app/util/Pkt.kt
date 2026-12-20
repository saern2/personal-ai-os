package com.personalaios.app.util

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Pakistan Standard Time helpers. Every schedule in the app is expressed in PKT. */
object Pkt {
    val zone: ZoneId = ZoneId.of("Asia/Karachi")
    private val fmt: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    private val fmt12: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a", java.util.Locale.ENGLISH)

    fun now(): LocalDateTime = LocalDateTime.now(zone)
    fun today(): LocalDate = LocalDate.now(zone)

    fun parse(hhmm: String?): LocalTime? =
        if (hhmm == null) null else runCatching { LocalTime.parse(hhmm.trim(), fmt) }.getOrNull()

    fun format(t: LocalTime): String = t.format(fmt)

    /** 12-hour clock for the UI, e.g. "11:45 PM". Falls back to the raw text if it is not HH:mm. */
    fun format12(t: LocalTime): String = t.format(fmt12)
    fun format12(hhmm: String): String = parse(hhmm)?.let { format12(it) } ?: hhmm

    /** Parses "05:00-06:25". */
    fun window(range: String?): TimeWindow? {
        val parts = range?.split("-") ?: return null
        if (parts.size != 2) return null
        val s = parse(parts[0]) ?: return null
        val e = parse(parts[1]) ?: return null
        return TimeWindow(s, e)
    }

    /** Minutes from [now] until the next occurrence of [target] (wraps to tomorrow). */
    fun minutesUntil(target: LocalTime, now: LocalTime): Long {
        val diff = (target.toSecondOfDay() - now.toSecondOfDay()) / 60L
        return if (diff >= 0) diff else diff + 24 * 60
    }

    fun countdown(minutes: Long): String {
        val m = minutes.coerceAtLeast(0)
        return if (m >= 60) "${m / 60}h ${(m % 60).toString().padStart(2, '0')}m" else "${m}m"
    }
}

data class TimeWindow(val start: LocalTime, val end: LocalTime) {
    /** Start inclusive, end exclusive. */
    fun contains(t: LocalTime): Boolean = !t.isBefore(start) && t.isBefore(end)
}
