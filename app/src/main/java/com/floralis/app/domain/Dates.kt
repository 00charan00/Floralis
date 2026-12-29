package com.floralis.app.domain

import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

object Dates {
    val dayMonth: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())
    val full: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.getDefault())
    val medium: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())
    val monthYear: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())

    fun today(): LocalDate = LocalDate.now()
    fun nowTime(): String = LocalTime.now().let { "%02d:%02d".format(it.hour, it.minute) }
    fun parse(s: String): LocalDate = LocalDate.parse(s)
    fun parseOrNull(s: String?): LocalDate? = s?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    fun monthName(m: Int): String = java.time.Month.of(m).getDisplayName(TextStyle.FULL, Locale.getDefault())

    fun greeting(name: String, now: LocalTime = LocalTime.now()): String {
        val base = when (now.hour) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            in 17..21 -> "Good evening"
            else -> "Good night"
        }
        return if (name.isBlank()) "$base 🌸" else "$base, $name 🌸"
    }

    /** "1 day" / "3 days". */
    fun days(n: Int): String = if (n == 1 || n == -1) "${kotlin.math.abs(n)} day" else "${kotlin.math.abs(n)} days"
}
