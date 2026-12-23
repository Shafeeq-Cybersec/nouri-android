package app.nouri

import kotlin.math.abs
import kotlin.math.roundToInt

internal data class CoachBalance(val amount: String, val suffix: String)

// An incomplete diary entry must not turn an unknown nutrient into a precise remainder.
internal fun List<Entry>.coachBalance(p: Profile, metric: Metric, flex: Boolean): CoachBalance {
    val goal = p.goal(metric)
    val left = goal - value(metric)
    val complete = none { it.kind == Kind.Meal && !it.has(metric) }
    return if (!flex && complete && goal > 0 && left >= 0) CoachBalance(p.show(metric, left), "left")
        else CoachBalance(if (complete) p.show(metric, value(metric)) else observation(metric).display(p, metric), "logged")
}

internal data class GlassProgress(val count: Int, val filled: Int?, val remaining: Int?)

internal fun Profile.glassProgress(total: Double): GlassProgress {
    val goal = goal(Metric.Water)
    val count = waterSegments()
    fun exact(ml: Double): Int? {
        val ratio = ml / quickGlass()
        return ratio.roundToInt().takeIf { abs(ratio - it) < .0001 }
    }
    return GlassProgress(count, exact(total), if (goal > total) exact(goal - total) else null)
}
