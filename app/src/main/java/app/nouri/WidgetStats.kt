package app.nouri

import java.time.LocalDate
import kotlin.math.*

internal val signatureTiles = listOf(TileKind.Balance, TileKind.Capture, TileKind.Fasting, TileKind.Journey)

internal class BalanceStats(p: Profile, rows: List<Entry>, date: LocalDate) {
    data class Ring(val label: String, val value: String, val fraction: Float, val percent: String)
    private val day = rows.filter { it.day == date }
    val rings = listOf(Metric.Energy, Metric.Protein, Metric.Water).map { m ->
        val current = day.value(m)
        val goal = p.goal(m)
        val fraction = goalFraction(current, goal)
        val number = if (m == Metric.Water) p.waterTotal(current) else p.show(m, current) + " " + p.unit(m)
        val percent = when {
            goal <= 0 -> "—"
            current / goal > 9.99 -> "999%+"
            else -> "${(current / goal * 100).roundToInt().coerceAtLeast(0)}%"
        }
        Ring(m.title, number, fraction, percent)
    }
    private val remaining = p.goal(Metric.Energy) - day.value(Metric.Energy)
    val caption = when {
        p.goal(Metric.Energy) <= 0 -> rings.first().value + " logged"
        remaining <= 0 -> "Goal reached"
        else -> p.show(Metric.Energy, remaining) + " " + p.unit(Metric.Energy) + " left"
    }
    val summary = rings.joinToString(". ") { "${it.label} ${it.value}, ${it.percent}" } + ". " + caption
}

internal class TimerState(p: Profile, rows: List<Entry>, now: Long) {
    private val fast = rows.firstOrNull { it.kind == Kind.Fast && it.amount == 0.0 }
    val hours = fast?.group?.toIntOrNull()?.takeIf { it in 1..48 } ?: p.fastHours
    val end = fast?.deadline() ?: fast?.let { it.started + hours * 3_600_000L }
    val left = ((end ?: now) - now).coerceAtLeast(0L)
    val running = left > 0L
    val fraction = if (fast == null) 0f else (1f - left / (hours * 3_600_000f)).coerceIn(0f, 1f)
    val title = when {
        fast == null -> "$hours h"
        running -> clockText((left + 999) / 1000)
        else -> "Complete"
    }
    val summary = when {
        fast == null -> "Timer off. $hours hour interval"
        running -> "Fasting timer. $title remaining"
        else -> "Interval complete. Open to review"
    }
}

internal class JourneyStats(private val p: Profile, rows: List<Entry>, date: LocalDate) {
    // A later measurement on the same day supersedes the earlier one for the chart.
    val points = rows.asSequence().filter {
        it.kind == Kind.Weight && it.day <= date && it.amount > 0 && it.amount.isFinite()
    }.groupBy { it.day }.values.map { entries -> entries.maxBy { it.started } }
        .sortedBy { it.day }.takeLast(30)
    private val unit = p.unit(Metric.Weight)
    fun format(kg: Double) = p.show(Metric.Weight, kg) + " " + unit
    val last = points.lastOrNull()?.amount
    val number = last?.let(::format) ?: "First weigh-in"
    val target = p.targetWeight.takeIf { it > 0 }
    val note = when {
        last == null -> "Start your chart"
        target == null -> if (points.size == 1) "First entry" else "${points.size} weigh-ins"
        (abs(target - last) * p.factor(Metric.Weight)) < .05 -> "At goal"
        else -> format(abs(target - last)) + " from goal"
    }
    val summary = "$number. $note" + (target?.let { ". Goal " + format(it) } ?: "")
}
