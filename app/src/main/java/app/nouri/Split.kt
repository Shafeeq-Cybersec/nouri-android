package app.nouri

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

// Only routine records interpret this metadata. A session never inherits its plan's recurrence.
fun dayCode(days: List<Int>) =
    days
        .filter { it in 1..7 }
        .distinct()
        .sorted()
        .let { if (it.isEmpty()) "" else "week:" + it.joinToString(",") }

fun Entry.trainingDays(): List<Int> {
    if (kind != Kind.Routine || !group.startsWith("week:")) return emptyList()
    return group
        .drop(5)
        .split(',')
        .mapNotNull { it.toIntOrNull() }
        .filter { it in 1..7 }
        .distinct()
        .sorted()
}

private fun dayName(n: Int, style: TextStyle = TextStyle.SHORT) =
    DayOfWeek.of(n).getDisplayName(style, Locale.getDefault())

fun Entry.scheduleLabel() = trainingDays().joinToString("  ") { dayName(it) }

enum class SplitType(val label: String, val sessions: List<String>) {
    Full("Full body", listOf("Full body")),
    UpperLower("Upper / lower", listOf("Upper body", "Lower body")),
    Three("Push / pull / legs", listOf("Push", "Pull", "Legs")),
}

fun weeklySplit(
    type: SplitType,
    days: List<Int>,
    weights: Boolean,
    sets: Int,
    today: LocalDate,
    sunday: Boolean,
): List<Entry> {
    val ordered = days.filter { it in 1..7 }.distinct().sortedBy { if (sunday) it % 7 else it }
    val sessions = type.sessions
    if (ordered.size < sessions.size || sets !in 1..5) return emptyList()
    val push =
        if (weights) listOf("Floor press", "Seated shoulder press", "Triceps kickback")
        else listOf("Incline push-up", "Push-up", "Diamond push-up")
    val pull =
        if (weights) listOf("Single arm row", "Hammer curl", "Dumbbell pullover")
        else listOf("Inverted row", "Chin-up", "Superman")
    val lower =
        if (weights) listOf("Goblet squat", "Dumbbell lunge", "Single leg Romanian deadlift")
        else listOf("Squat", "Reverse lunge", "Glute bridge")
    return sessions.mapIndexed { i, label ->
        val moves =
            when (label) {
                "Upper body" -> listOf(push[0], pull[0], push[1], pull[1])
                "Lower body",
                "Legs" -> lower + "Calf raise"
                "Push" -> push
                "Pull" -> pull
                else -> listOf(lower[0], push[0], pull[0], "Dead bug")
            }
        val assigned = ordered.filterIndexed { index, _ -> index % sessions.size == i }
        Entry(
            Kind.Routine,
            today,
            label,
            group = dayCode(assigned),
            lifts = moves.flatMap { move -> List(sets) { Lift(move) } },
        )
    }
}

@Composable
fun WeekPicker(selected: List<Int>, change: (List<Int>) -> Unit) {
    val b = journal
    val big = LocalDensity.current.fontScale > 1.25f
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        b.profile.weekOf(b.today).forEach { day ->
            val n = day.dayOfWeek.value
            val hit = n in selected
            Box(
                Modifier.weight(1f)
                    .heightIn(min = 46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (hit) accent else ink.copy(alpha = .065f))
                    .testTag("repeat$n")
                    .semantics {
                        this.selected = hit
                        contentDescription = dayName(n, TextStyle.FULL)
                    }
                    .clickable(role = Role.Checkbox) {
                        change(if (hit) selected - n else selected + n)
                    },
                contentAlignment = Alignment.Center,
            ) {
                Txt(
                    dayName(n, if (big) TextStyle.NARROW else TextStyle.SHORT),
                    12,
                    if (hit) base else ink,
                    semi,
                    fit = true,
                )
            }
        }
    }
}

@Composable
fun SplitBuilder() {
    val b = journal
    val plans = b.entries.filter { it.trainingDays().isNotEmpty() }
    var days by rememberSaveable { mutableStateOf(listOf(1, 3, 5)) }
    var type by rememberSaveable { mutableStateOf(SplitType.Three) }
    var equipment by rememberSaveable { mutableStateOf("Dumbbells") }
    var sets by rememberSaveable { mutableIntStateOf(2) }
    val draft =
        remember(type, days, equipment, sets, b.today, b.profile.sunday) {
            weeklySplit(type, days, equipment == "Dumbbells", sets, b.today, b.profile.sunday)
        }
    SheetTop("Weekly plan")
    if (plans.isNotEmpty()) {
        Heading("On your calendar")
        Glass(Modifier.fillMaxWidth(), padding = 10) {
            plans.forEach { row ->
                Cell(Icons.Rounded.CalendarMonth, row.label, row.scheduleLabel(), readable(mint)) {
                    b.open(Panel.Plan, row)
                }
            }
        }
    }
    Heading("Training days")
    WeekPicker(days) { days = it }
    Heading("Split")
    Choices(SplitType.entries.map { it.label }, type.label) { value ->
        type = SplitType.entries.first { it.label == value }
    }
    Choices(listOf("Dumbbells", "Bodyweight"), equipment) { equipment = it }
    Heading("Sets per exercise")
    Choices((1..5).map { it.toString() }, sets.toString()) { sets = it.toInt() }
    if (draft.isEmpty()) Hint("Choose at least ${type.sessions.size} training days for this split.")
    else {
        Heading("Your week")
        Glass(Modifier.fillMaxWidth(), padding = 12, tint = accent) {
            draft.forEachIndexed { i, row ->
                Cell(
                    Icons.Rounded.FitnessCenter,
                    row.label,
                    row.lifts.map { it.move }.distinct().joinToString("  ·  "),
                    listOf(accent, readable(sky), readable(mint))[i],
                    row.scheduleLabel(),
                )
            }
        }
        if (equipment == "Bodyweight")
            Hint("Rows and chin-ups use a bar. Edit any exercise after saving.")
        val conflicts = plans.filter { it.trainingDays().any { n -> n in days } }
        if (conflicts.isNotEmpty())
            Hint(
                "Also scheduled on these days: " +
                    conflicts.joinToString { it.label } +
                    ". Existing routines stay on your calendar."
            )
        Hint("Set your reps and weights when you train. You can edit the plan in Routines.")
    }
    Action(
        "Save weekly plan",
        Icons.Rounded.Check,
        Modifier.fillMaxWidth().testTag("saveSplit"),
        enabled = draft.isNotEmpty(),
    ) {
        // A new batch receives its own IDs, even if the user creates two identical splits.
        val batch = draft.map { it.fresh(b.today) }
        b.commit(batch)
        b.done()
        b.message("Added ${batch.size} routines") { b.commit(emptyList(), batch) }
    }
}

@Composable
fun ScheduledTraining() {
    val b = journal
    val plans = b.entries.filter { it.trainingDays().isNotEmpty() }
    if (plans.isEmpty()) return
    val ahead =
        (0L..6L).firstOrNull { n ->
            plans.any { b.today.plusDays(n).dayOfWeek.value in it.trainingDays() }
        } ?: return
    val day = b.today.plusDays(ahead)
    val matches = plans.filter { day.dayOfWeek.value in it.trainingDays() }
    Heading(
        if (ahead == 0L) "Today’s plan" else dayName(day.dayOfWeek.value, TextStyle.FULL),
        "Edit",
    ) {
        b.open(Panel.Split)
    }
    Glass(Modifier.fillMaxWidth(), padding = 10) {
        matches.forEach { row ->
            val logged =
                b.entries.any { it.kind == Kind.Workout && it.day == day && it.label == row.label }
            Cell(
                if (logged) Icons.Rounded.CheckCircle else Icons.Rounded.PlayCircle,
                row.label,
                "${row.lifts.size} sets" + (if (logged) "  ·  Logged" else ""),
                readable(mint),
            ) {
                b.open(Panel.SetList, row)
            }
        }
    }
}

@Composable
fun TrainingPulse(week: List<Entry>, sum: Double) {
    val b = journal
    val minutes = week.filter { it.day == b.today }.sumOf { it.amount }
    val target = b.profile.goal(Metric.Training)
    val big = LocalDensity.current.fontScale > 1.28f
    Glass(Modifier.fillMaxWidth(), tint = accent, padding = 16) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Txt("Last 7 days", 14, accent, semi)
                Txt("${sum.roundToInt()} min", 34, ink, bold, fit = true)
                Txt(if (week.size == 1) "1 session" else "${week.size} sessions", 14, muted)
            }
            Glyph(Icons.Rounded.FitnessCenter, accent, if (big) 54 else 68)
        }
        Spacer(Modifier.height(14.dp))
        if (target > 0) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Txt(copyText(R.string.n_today), 14, ink, semi, Modifier.weight(1f), fit = true)
                Txt(
                    "${minutes.pretty()} / ${target.pretty()} min",
                    14,
                    muted,
                    semi,
                    Modifier.weight(1.8f, fill = false),
                    fit = true,
                )
            }
            Spacer(Modifier.height(8.dp))
            Meter(goalFraction(minutes, target), ink, 8)
            Spacer(Modifier.height(18.dp))
        }
        Row(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(21.dp))
                .background(ink.copy(alpha = .038f))
                .padding(vertical = 9.dp, horizontal = 3.dp)
        ) {
            (6 downTo 0).forEach { n ->
                val day = b.today.minusDays(n.toLong())
                val count = week.count { it.day == day }
                val hit = count > 0
                Column(
                    Modifier.weight(1f)
                        .semantics {
                            contentDescription = "${day.format(shortDate)}, $count workouts"
                        }
                        .clickable {
                            b.date = day
                            b.select(0)
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier.size(25.dp)
                            .then(if (hit) Modifier.halo(accent, .42f) else Modifier)
                            .background(if (hit) accent else ink.copy(alpha = .07f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (hit) Icon(Icons.Rounded.Check, null, Modifier.size(16.dp), tint = base)
                    }
                    Spacer(Modifier.height(5.dp))
                    Txt(
                        dayName(
                            day.dayOfWeek.value,
                            if (big) TextStyle.NARROW else TextStyle.SHORT,
                        ),
                        11,
                        if (n == 0) ink else muted,
                        semi,
                        fit = true,
                    )
                }
            }
        }
    }
}
