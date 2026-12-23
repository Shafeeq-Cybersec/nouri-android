package app.nouri

import kotlin.math.abs
import kotlin.math.roundToInt

internal fun Profile.waterServing(ml: Double) = "${show(Metric.Water, ml)} ${unit(Metric.Water)}"

internal fun Profile.waterQuantity(ml: Double, liters: Boolean = !ounces && ml >= 1000.0): String =
    if (liters) (ml / 1000.0).inputText() else show(Metric.Water, ml)

internal fun Profile.waterTotal(ml: Double) =
    if (!ounces && ml >= 1000.0) "${waterQuantity(ml)} L" else waterServing(ml)

internal fun Profile.waterRemaining(total: Double, goal: Double): String = when {
    goal <= 0 -> "No goal set"
    (goal - total) * factor(Metric.Water) < .05 -> "Goal reached"
    else -> "${waterServing(goal - total)} left"
}

// One segment per quick glass when it divides the target. For other goals show a continuous bar.
internal fun Profile.waterSegments(): Int {
    val servings = goal(Metric.Water) / quickGlass()
    return if (servings in 2.0..16.0 && abs(servings - servings.roundToInt()) < .01)
        servings.roundToInt() else 1
}

internal fun Profile.withWaterGoal(ml: Double): Profile {
    val updated = goals.toMutableList()
    while (updated.size <= Metric.Water.ordinal) updated.add(0.0)
    updated[Metric.Water.ordinal] = ml
    return copy(goals = updated)
}
