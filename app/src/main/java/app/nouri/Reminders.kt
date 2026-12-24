package app.nouri

import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime

enum class ReminderType(val title: String, val suggested: Int) {
    Meal("Meal", 12 * 60 + 30), Water("Water", 10 * 60),
    Workout("Workout", 18 * 60), Diary("Check-in", 20 * 60)
}

fun Profile.checks() =
    alerts.ifEmpty { if (reminder in 0..23) listOf(reminder * 60) else emptyList() }

internal fun Profile.quiet(at: Int): Boolean = when {
    quietStart < 0 || quietEnd < 0 || quietStart == quietEnd -> false
    quietStart < quietEnd -> at in quietStart until quietEnd
    else -> at >= quietStart || at < quietEnd
}

internal fun Profile.typeAt(at: Int) = reminderTypes[at] ?: ReminderType.Diary

fun nextAlert(p: Profile, now: ZonedDateTime): ZonedDateTime? {
    for (i in 0L..7L) {
        val day = now.toLocalDate().plusDays(i)
        if (day.dayOfWeek.value !in p.alertDays) continue
        for (minute in p.checks().sorted()) {
            if (p.quiet(minute)) continue
            val at = day.atTime(minute / 60, minute % 60).atZone(now.zone)
            // Skip nonexistent wall times during a daylight saving change.
            if (at.hour * 60 + at.minute == minute && at.isAfter(now)) return at
        }
    }
    return null
}

internal fun mealPeriod(hour: Int) = when (hour) {
    in 5..10 -> "Breakfast"
    in 11..15 -> "Lunch"
    in 16..21 -> "Dinner"
    else -> "Snack"
}

internal data class Nudge(val title: String, val message: String, val action: String)

internal fun nudgeFor(p: Profile, rows: List<Entry>, at: Int, now: ZonedDateTime): Nudge? {
    if (at !in p.checks() || now.dayOfWeek.value !in p.alertDays ||
        p.quiet(at) || p.quiet(now.hour * 60 + now.minute)) return null
    val today = rows.filter { it.day == now.toLocalDate() }
    fun recent(kind: Kind, minutes: Long) = today.any {
        it.kind == kind && Duration.between(Instant.ofEpochMilli(it.started), now).seconds in 0..minutes * 60
    }
    val fasting = rows.any { it.kind == Kind.Fast && it.amount == 0.0 }
    val active = rows.any { it.kind == Kind.Training }
    val period = mealPeriod(at / 60)
    val loggedMeal = today.any { it.kind == Kind.Meal && it.group == period } || recent(Kind.Meal, 90)
    val trained = today.any { it.kind == Kind.Workout } || active
    val water = today.value(Metric.Water)
    val hydrated = p.goal(Metric.Water) > 0 && water >= p.goal(Metric.Water)
    return when (p.typeAt(at)) {
        ReminderType.Meal -> {
            if (fasting || loggedMeal) return null
            val count = today.count { it.kind == Kind.Meal }
            Nudge("$period check-in", if (count == 0) "Ready when you are. Add a photo or a few words."
                else "Keep your day in view. A quick photo is enough.", "app.nouri.ADD")
        }
        ReminderType.Water -> {
            if (hydrated || recent(Kind.Water, 60)) return null
            val glass = p.waterServing(p.quickGlass())
            Nudge(if (water > 0) "A little water break" else "Your first glass",
                if (water > 0) "${p.waterTotal(water)} logged today. Add $glass when you’re ready."
                else "Start small. Add $glass to your diary.", SHOW_WATER)
        }
        ReminderType.Workout -> {
            if (trained) return null
            val days = rows.filter { it.kind == Kind.Workout && it.day < now.toLocalDate() &&
                it.day >= now.toLocalDate().minusDays(6) }.map { it.day }.distinct().size
            Nudge("Time to move?", if (days == 0) "A short walk counts. Choose what feels good today."
                else "You logged $days active ${if (days == 1) "day" else "days"} in the last week. What feels good today?",
                "app.nouri.TRAIN")
        }
        ReminderType.Diary -> {
            if (loggedMeal || fasting || recent(Kind.Water, 30) || recent(Kind.Workout, 60) ||
                (hydrated && trained && today.any { it.kind == Kind.Meal })) return null
            val streak = rows.runDays(now.toLocalDate(), p.flexDays)
            Nudge("A moment for you", if (streak > 1) "$streak days of checking in. Add a little more of today."
                else "One small entry is enough to start.", "app.nouri.ADD")
        }
    }
}
