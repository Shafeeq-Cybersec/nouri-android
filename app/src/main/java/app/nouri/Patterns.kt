package app.nouri

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.unit.*
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt

data class Pattern(val label: String, val value: String, val note: String, val metric: Metric)

data class DiaryReport(
    val first: LocalDate,
    val last: LocalDate,
    val logged: Int,
    val averages: Map<Metric, Double>,
    val notes: List<Pattern>,
    val counts: Map<Metric, Int>,
)

val reportMetrics =
    listOf(
        Metric.Energy,
        Metric.Protein,
        Metric.Carbs,
        Metric.Fat,
        Metric.Fiber,
        Metric.Sugar,
        Metric.Sodium,
        Metric.Water,
        Metric.Steps,
        Metric.Training,
    )

fun diaryReport(entries: List<Entry>, p: Profile, end: LocalDate, range: Int): DiaryReport {
    val from = if (range > 0) end.minusDays(range - 1L) else LocalDate.MIN
    val records =
        entries.filter {
            it.day in from..end &&
                it.kind in listOf(Kind.Meal, Kind.Water, Kind.Workout, Kind.Steps)
        }
    val days = records.groupBy { it.day }
    val readings =
        reportMetrics.associateWith { m ->
            days.mapValues { it.value.value(m) }.filterValues { it > 0 }
        }
    val average = readings.mapValues { it.value.values.run { if (isEmpty()) 0.0 else average() } }
    val first = if (range > 0) from else days.keys.minOrNull() ?: end
    val meals = records.filter { it.kind == Kind.Meal }
    val notes = mutableListOf<Pattern>()
    fun format(m: Metric, n: Double) = "${p.show(m,n)} ${p.unit(m)}"
    fun report(name: String, value: String, description: String, m: Metric) {
        notes += Pattern(name, value, description, m)
    }
    val energy = readings.getValue(Metric.Energy)
    val (weekend, weekday) = energy.entries.partition { it.key.dayOfWeek.value >= 6 }
    if (weekend.size >= 2 && weekday.size >= 2) {
        val a = weekend.map { it.value }.average()
        val b = weekday.map { it.value }.average()
        report(
            "Weekend vs weekday",
            format(Metric.Energy, abs(a - b)) +
                when {
                    a > b -> " higher"
                    a < b -> " lower"
                    else -> " difference"
                },
            "Weekend average ${format(Metric.Energy,a)} over ${weekend.size} days. Weekday average ${format(Metric.Energy,b)} over ${weekday.size} days.",
            Metric.Energy,
        )
    }
    val proteins =
        meals
            .filter { it.group.isNotBlank() && it.nutrient(Metric.Protein) > 0 }
            .groupBy { it.group }
            .mapValues { (_, group) -> group.sumOf { it.nutrient(Metric.Protein) } }
    val totalProtein = proteins.values.sum()
    if (proteins.size >= 2) {
        val top = proteins.maxBy { it.value }
        report(
            "Protein by meal",
            "${(top.value/totalProtein*100).roundToInt()}% at ${top.key.lowercase()}",
            proteins.entries
                .sortedByDescending { it.value }
                .joinToString("   ·   ") { "${it.key} ${it.value.pretty()} g" },
            Metric.Protein,
        )
    }
    for (metric in listOf(Metric.Sugar, Metric.Fiber, Metric.Sodium)) {
        val grouped =
            meals.filter { it.nutrient(metric) > 0 }.groupBy { it.label.trim().lowercase() }
        val totals = grouped.mapValues { (_, v) -> v.sumOf { it.nutrient(metric) } }
        val top = totals.maxByOrNull { it.value } ?: continue
        val label = grouped.getValue(top.key).first().label
        report(
            "Top ${metric.title.lowercase()} source",
            label,
            "${format(metric,top.value)} across the period. ${(top.value/totals.values.sum()*100).roundToInt()}% of the ${metric.title.lowercase()} recorded.",
            metric,
        )
    }
    val water = readings.getValue(Metric.Water)
    val target = p.goal(Metric.Water)
    if (water.isNotEmpty() && target > 0) {
        val met = water.values.count { it >= target }
        report(
            "Hydration",
            if (water.size == 1) {
                if (met == 1) "Goal reached"
                else "${format(Metric.Water,water.values.first())} recorded"
            } else "$met of ${water.size} days at goal",
            if (water.size == 1)
                "One day of water entries. Your goal is ${format(Metric.Water,target)}."
            else
                "Average ${format(Metric.Water,water.values.average())} on days with water entries. Your goal is ${format(Metric.Water,target)}.",
            Metric.Water,
        )
    }
    val staple = meals.groupBy { it.label.trim().lowercase() }.values.maxByOrNull { it.size }
    if (staple != null && staple.size >= 2)
        report(
            "Most repeated meal",
            staple.first().label,
            if (staple.all { it.day == staple.first().day })
                "Logged ${staple.size} times in one day."
            else
                "Logged ${staple.size} times on ${staple.distinctBy{it.day}.size} different dates.",
            Metric.Carbs,
        )
    val training = readings.getValue(Metric.Training)
    if (training.isNotEmpty())
        report(
            "Active time",
            format(Metric.Training, training.values.sum()),
            "${training.size} training ${if(training.size==1)"day" else "days"} with recorded duration.",
            Metric.Training,
        )
    return DiaryReport(first, end, days.size, average, notes, readings.mapValues { it.value.size })
}

@Composable
fun Patterns() {
    val b = journal
    val p = b.profile
    val ranges = linkedMapOf("Day" to 1, "7 days" to 7, "30 days" to 30, "All" to 0)
    var period by rememberSaveable { mutableStateOf("7 days") }
    val result =
        remember(b.entries, p, b.date, period) {
            diaryReport(b.entries, p, b.date, ranges.getValue(period))
        }
    SheetTop("Patterns")
    Choices(ranges.keys.toList(), period) { period = it }
    val periodLabel =
        if (result.first == result.last) result.last.format(shortDate)
        else "${result.first.format(shortDate)} – ${result.last.format(shortDate)}"
    val energy = result.averages.getValue(Metric.Energy)
    Glass(Modifier.fillMaxWidth(), tint = accent) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Glyph(Icons.Rounded.Insights, accent, 50)
            Column(Modifier.weight(1f)) {
                Txt(periodLabel, 14, muted, semi)
                Txt(
                    "${result.logged} logged ${if(result.logged==1)"day" else "days"}",
                    24,
                    ink,
                    bold,
                )
            }
        }
        if (energy > 0) {
            Spacer(Modifier.height(12.dp))
            Txt(
                "${p.show(Metric.Energy,energy)} ${p.unit(Metric.Energy)}" +
                    if (period == "Day") " recorded" else " daily average",
                18,
                accent,
                semi,
            )
        }
    }
    if (result.logged == 0) {
        Hint(
            "No meal, water, step or workout entries in this period. Choose a wider range or log something to begin."
        )
        Action("Add an entry", Icons.Rounded.Add, Modifier.fillMaxWidth()) { b.open(Panel.Add) }
        return
    }
    if (result.notes.isNotEmpty()) {
        Hint("Based on your diary. Missing entries can change these comparisons.")
        result.notes.forEach { item ->
            val c = item.metric.hue()
            Glass(Modifier.fillMaxWidth(), padding = 15) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(11.dp),
                ) {
                    Glyph(
                        when (item.metric) {
                            Metric.Water -> Icons.Rounded.WaterDrop
                            Metric.Training -> Icons.Rounded.FitnessCenter
                            Metric.Energy -> Icons.Rounded.CalendarMonth
                            Metric.Protein -> Icons.Rounded.PieChart
                            else -> Icons.Rounded.Restaurant
                        },
                        c,
                    )
                    Column(Modifier.weight(1f)) {
                        Txt(item.label, 14, c, semi)
                        Txt(item.value, 19, ink, bold)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Hint(item.note)
            }
        }
    }
    Heading(if (period == "Day") "Recorded totals" else "Daily averages")
    Hint("Each metric only includes dates with a positive entry. Empty flex days are skipped.")
    Glass(Modifier.fillMaxWidth()) {
        reportMetrics
            .filter { result.counts.getValue(it) > 0 }
            .forEach { m ->
                val n = result.averages.getValue(m)
                val days = result.counts.getValue(m)
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Txt(
                            if (m == Metric.Energy && p.joules) "Energy" else m.title,
                            15,
                            ink,
                            semi,
                        )
                        if (period != "Day") Txt("$days ${if(days==1)"day" else "days"}", 13, muted)
                    }
                    Txt(
                        "${p.show(m,n)} ${p.unit(m)}",
                        16,
                        m.hue(),
                        semi,
                        Modifier.weight(1f, fill = false),
                    )
                }
                if (p.goal(m) > 0) Meter(goalFraction(n, p.goal(m)), m.hue(), 5)
            }
    }
    Action("Ingredient intake", Icons.Rounded.Spa, Modifier.fillMaxWidth(), false) {
        b.open(Panel.Ingredients)
    }
}
