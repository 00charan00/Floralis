package com.floralis.app.domain.health

import com.floralis.app.data.models.Profile
import com.floralis.app.data.models.WeightEntry
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

enum class BmiCategory(val label: String) {
    UNDERWEIGHT("Below healthy range"), HEALTHY("Healthy range"), OVERWEIGHT("Above healthy range"), OBESE("Well above healthy range"),
}

data class BmiResult(val value: Float, val category: BmiCategory?)

data class WeightSummary(
    val latest: WeightEntry?,
    val bmi: BmiResult?,
    /** kg change versus the entry closest to one month before the latest, or null if there is no earlier entry. */
    val changeSinceLastMonthKg: Float?,
    val changeSinceFirstKg: Float?,
    val dueForUpdate: Boolean,
    val nextDue: LocalDate?,
    val heightCm: Float?,
    val adultOnly: Boolean,
)

object Bmi {
    const val MIN_HEIGHT_CM = 100f
    const val MAX_HEIGHT_CM = 230f

    /** BMI = kg / m². Returns null for impossible inputs. */
    fun value(kg: Float, heightCm: Float): Float? {
        if (heightCm !in MIN_HEIGHT_CM..MAX_HEIGHT_CM || kg !in 20f..400f) return null
        val m = heightCm / 100f
        return kg / (m * m)
    }

    /** WHO adult cut-offs. Categories are a screening guide, not a diagnosis; they do not apply under 18. */
    fun category(bmi: Float): BmiCategory = when {
        bmi < 18.5f -> BmiCategory.UNDERWEIGHT
        bmi < 25f -> BmiCategory.HEALTHY
        bmi < 30f -> BmiCategory.OVERWEIGHT
        else -> BmiCategory.OBESE
    }

    fun ageYears(dob: String?, today: LocalDate): Int? =
        dob?.let { runCatching { LocalDate.parse(it) }.getOrNull() }?.let { ChronoUnit.YEARS.between(it, today).toInt() }

    fun result(kg: Float, heightCm: Float?, ageYears: Int?): BmiResult? {
        val v = value(kg, heightCm ?: return null) ?: return null
        val showCategory = ageYears == null || ageYears >= 18
        return BmiResult(v, if (showCategory) category(v) else null)
    }

    fun summary(weights: List<WeightEntry>, profile: Profile, today: LocalDate = LocalDate.now()): WeightSummary {
        val sorted = weights.sortedBy { it.date }
        val latest = sorted.lastOrNull()
        val age = ageYears(profile.dateOfBirth, today)
        val bmi = latest?.let { result(it.kg, profile.heightCm, age) }
        val monthBefore = latest?.let { l ->
            val target = LocalDate.parse(l.date).minusMonths(1)
            sorted.dropLast(1).minByOrNull { kotlin.math.abs(ChronoUnit.DAYS.between(LocalDate.parse(it.date), target)) }
                ?.takeIf { kotlin.math.abs(ChronoUnit.DAYS.between(LocalDate.parse(it.date), target)) <= 20 }
        }
        val lastDate = latest?.let { LocalDate.parse(it.date) }
        return WeightSummary(
            latest, bmi,
            changeSinceLastMonthKg = if (latest != null && monthBefore != null) latest.kg - monthBefore.kg else null,
            changeSinceFirstKg = if (latest != null && sorted.size > 1) latest.kg - sorted.first().kg else null,
            dueForUpdate = isDue(lastDate, today),
            nextDue = lastDate?.plusMonths(1),
            heightCm = profile.heightCm,
            adultOnly = age != null && age < 18,
        )
    }

    /** A weight update is due once a month has passed since the last entry (or immediately if there is none). */
    fun isDue(lastEntry: LocalDate?, today: LocalDate): Boolean = lastEntry == null || !today.isBefore(lastEntry.plusMonths(1))

    /**
     * Next weight reminder: at 09:00 on the due date; once overdue, repeated every 7 days until a weight is logged,
     * so the user is nudged without being nagged daily.
     */
    fun nextReminder(lastEntry: LocalDate?, now: LocalDateTime): LocalDateTime {
        val today = now.toLocalDate()
        val due = lastEntry?.plusMonths(1) ?: today
        var day = due
        while (!day.atTime(9, 0).isAfter(now)) day = day.plusDays(7)
        return day.atTime(9, 0)
    }
}
