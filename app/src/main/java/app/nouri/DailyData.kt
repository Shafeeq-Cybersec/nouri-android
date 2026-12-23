package app.nouri

import java.time.LocalDate
import kotlin.math.roundToLong

data class Observation(val value: Double?, val partial: Boolean = false) {
    fun display(p: Profile, m: Metric): String =
        value?.let { p.show(m, it) + (if (partial) "+" else "") } ?: "—"
}

fun List<Entry>.observation(m: Metric): Observation {
    if (m in foodMetrics) {
        val meals = filter { it.kind == Kind.Meal }
        val total = meals.sumOf { it.nutrient(m) }
        if (total == 0.0 && meals.none { it.has(m) }) return Observation(null)
        return Observation(total, meals.any { !it.has(m) })
    }
    val kind = when (m) {
        Metric.Training -> Kind.Workout
        Metric.Water -> Kind.Water
        Metric.Steps -> Kind.Steps
        Metric.Weight -> Kind.Weight
        else -> return Observation(null)
    }
    return Observation(if (any { it.kind == kind }) value(m) else null)
}

data class DailyPoint(val date: LocalDate, val reading: Observation)

fun List<Entry>.trend(end: LocalDate, count: Int, metric: Metric?, name: String = ""): List<DailyPoint> {
    val rows = groupBy { it.day }
    return List(count) { i ->
        val day = end.minusDays((count - i - 1).toLong())
        val log = rows[day].orEmpty()
        DailyPoint(day, if (metric != null) log.observation(metric)
            else Observation(log.filter { it.kind == Kind.Measurement && it.label == name }
                .maxByOrNull { it.started }?.amount))
    }
}

fun List<DailyPoint>.completeValues() = mapNotNull { it.reading.takeUnless { r -> r.partial }?.value }

fun List<Portion>.completeFields() = foodMetrics.map { it.ordinal }
    .filter { field -> isNotEmpty() && all { field in it.known && field in it.facts.indices } }.toSet()

fun List<String>.enteredFields() = foodMetrics.map { it.ordinal }
    .filter { getOrNull(it)?.validAmount() != null }.toSet()

fun Entry.foodContext(): String {
    val portion = amount.takeIf { it > 0 }?.let { "${it.inputText()} serving" + if (it == 1.0) "" else "s" }
    val origin = source.ifBlank {
        when {
            note.startsWith("Open Food Facts") -> "Open Food Facts"
            note.startsWith("Health Connect") -> "Health Connect"
            note.startsWith("Estimated from") -> "Estimate"
            note.startsWith("Scanned label") -> "Label scan"
            parts.isNotEmpty() -> "Recipe"
            else -> ""
        }
    }
    return listOfNotNull(portion, grams.takeIf { it > 0 }?.let { "${it.pretty()} g" },
        origin.takeIf { it.isNotBlank() }).joinToString(" · ")
}

fun List<Entry>.previousSets(move: String, before: Entry): List<Lift> =
    asSequence().filter { it.kind == Kind.Workout && it.id != before.id &&
        (it.day < before.day || it.day == before.day && it.started <= before.started) }
        .sortedWith(diaryOrder)
        .map { session -> session.lifts.filter { it.done && it.move.equals(move, true) } }
        .firstOrNull { it.isNotEmpty() }.orEmpty()

fun sportRate(title: String, minutes: Double, km: Double): String {
    if (minutes <= 0 || km <= 0) return ""
    return if (title.equals("Cycling", true)) "${(60 * km / minutes).pretty()} km/h"
    else "${clockText((minutes * 60 / km).roundToLong())} / km"
}

fun Entry.trainingDetail(): String {
    val time = if (amount >= 1) "${amount.pretty()} min" else "${(amount * 60).roundToLong()} sec"
    val distance = distanceKm?.let { " · ${it.inputText()} km · ${sportRate(label, amount, it)}" }.orEmpty()
    return time + distance + if (lifts.isEmpty()) "" else " · ${lifts.size} sets"
}
