package app.nouri
import androidx.compose.material.icons.automirrored.rounded.ArrowForward

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.*
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters

val challenges = listOf("Meal days", "Workout days", "Water goal", "Step goal", "Photo days")

fun Profile.matches(rows: List<Entry>) =
    when (challenge) {
        "Workout days" -> rows.any { it.kind == Kind.Workout }
        "Water goal" -> goal(Metric.Water) > 0 && rows.value(Metric.Water) >= goal(Metric.Water)
        "Step goal" -> goal(Metric.Steps) > 0 && rows.value(Metric.Steps) >= goal(Metric.Steps)
        "Photo days" ->
            rows.any { it.kind in listOf(Kind.Photo, Kind.Meal) && it.photo.isNotBlank() }
        else -> rows.any { it.kind == Kind.Meal }
    }

fun Profile.weekOf(day: LocalDate): List<LocalDate> {
    val first =
        day.with(
            TemporalAdjusters.previousOrSame(if (sunday) DayOfWeek.SUNDAY else DayOfWeek.MONDAY)
        )
    return List(7) { first.plusDays(it.toLong()) }
}

fun trackingSuggestion(history: List<Entry>, p: Profile, today: LocalDate): Int {
    val days =
        history.filter { it.day in today.minusDays(14)..today.minusDays(1) }.groupBy { it.day }
    val n = days.values.count { p.matches(it) }
    return ((n + 1) / 2).coerceIn(1, 7)
}

@Composable
fun GoalWeek(days: List<LocalDate>, rows: Map<LocalDate, List<Entry>>, p: Profile) {
    val b = journal
    val count = days.count { p.matches(rows[it].orEmpty()) }
    Glass(Modifier.fillMaxWidth(), tint = accent, padding = 16) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Txt(p.challenge, 16, accent, semi)
                Txt("$count / ${p.targetDays} days", 26, ink, bold)
                Hint(
                    if (count >= p.targetDays) "Challenge complete"
                    else "${days.first().format(shortDate)} – ${days.last().format(shortDate)}"
                )
            }
            Glyph(
                if (count >= p.targetDays) Icons.Rounded.EmojiEvents else Icons.Rounded.Flag,
                accent,
                46,
            )
        }
        Spacer(Modifier.height(14.dp))
        Meter(goalFraction(count.toDouble(), p.targetDays.toDouble()), ink, 8)
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth()) {
            days.forEach { date ->
                val met = p.matches(rows[date].orEmpty())
                Column(
                    Modifier.weight(1f).clickable(enabled = date <= b.today) {
                        b.date = date
                        b.select(0)
                    },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier.size(25.dp)
                            .then(if (met) Modifier.halo(accent, .32f) else Modifier)
                            .background(
                                if (met) accent else ink.copy(alpha = .09f),
                                androidx.compose.foundation.shape.CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (met)
                            Icon(
                                Icons.Rounded.Check,
                                "Completed $date",
                                Modifier.size(17.dp),
                                tint = base,
                            )
                        else if (date in p.flexDays)
                            Icon(
                                Icons.Rounded.Spa,
                                "Flex day",
                                Modifier.size(17.dp),
                                tint = readable(mint),
                            )
                        else Txt(date.dayOfMonth.toString(), 11, muted, semi, fit = true)
                    }
                    Spacer(Modifier.height(4.dp))
                    Txt(
                        date.dayOfWeek.getDisplayName(TextStyle.SHORT, appLocale),
                        11,
                        muted,
                        semi,
                        fit = true,
                    )
                }
            }
        }
    }
}

@Composable
fun ActivityInsight() {
    val b = journal
    val p = b.profile
    val days = p.weekOf(b.today)
    val rows = remember(b.entries) { b.entries.groupBy { it.day } }
    Heading(copyText(R.string.a_week), copyText(R.string.a_review)) { b.open(Panel.Review) }
    GoalWeek(days, rows, p)
    if (p.targetWeight > 0) {
        val weight = b.entries.firstOrNull { it.kind == Kind.Weight }?.amount
        val metric = Metric.Weight
        val target = "${p.show(metric,p.targetWeight)} ${p.unit(metric)}"
        val current =
            weight?.let { "Latest ${p.show(metric,it)} ${p.unit(metric)}" } ?: "Log your weight"
        Cell(Icons.Rounded.MonitorWeight, "Weight goal · $target", current) {
            b.open(Panel.Number, Entry(Kind.Weight, b.today))
        }
    }
}

@Composable
fun WeeklyReview() {
    val b = journal
    val p = b.profile
    var offset by rememberSaveable { mutableIntStateOf(0) }
    val days = p.weekOf(b.today.minusWeeks(offset.toLong()))
    val rows = remember(b.entries) { b.entries.groupBy { it.day } }
    SheetTop("Weekly review")
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Orb(Icons.Rounded.ChevronLeft, "Previous week", 42) { offset++ }
        Txt(
            if (offset == 0) copyText(R.string.a_week) else days.first().format(shortDate),
            16,
            ink,
            semi,
            Modifier.weight(1f),
            true,
        )
        IconButton({ offset-- }, enabled = offset > 0) {
            Icon(Icons.Rounded.ChevronRight, "Next week")
        }
    }
    GoalWeek(days, rows, p)
    StreakPanel()
    Heading("Daily averages")
    Hint(
        "Compared with the same days one week earlier. Averages include days with a logged value. A dash means no data."
    )
    val active = days.filter { it <= b.today }
    val before = active.map { it.minusWeeks(1) }
    Glass(Modifier.fillMaxWidth(), padding = 14) {
        (listOf(Metric.Energy) +
                macros +
                listOf(Metric.Water, Metric.Steps, Metric.Weight, Metric.Training))
            .forEach { m ->
                fun mean(dates: List<LocalDate>) =
                    dates
                        .map { rows[it].orEmpty().value(m) }
                        .filter { it > 0 }
                        .takeIf { it.isNotEmpty() }
                        ?.average()
                val now = mean(active)
                val past = mean(before)
                val diff = if (now == null || past == null) null else now - past
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Txt(m.title, 15, ink, semi, Modifier.weight(1f))
                    Column(horizontalAlignment = Alignment.End, modifier = Modifier.weight(1.2f)) {
                        Txt(
                            if (now == null) "—" else "${p.show(m,now)} ${p.unit(m)}",
                            16,
                            m.hue(),
                            semi,
                            fit = true,
                        )
                        if (diff != null)
                            Hint((if (diff > 0) "+" else "") + p.show(m, diff) + " vs prior")
                    }
                }
            }
    }
    ChallengeSettings()
}

@Composable
private fun ChallengeSettings() {
    val b = journal
    val p = b.profile
    var choice by rememberSaveable { mutableStateOf(p.challenge) }
    var count by rememberSaveable { mutableIntStateOf(p.targetDays) }
    val draft = p.copy(challenge = choice, targetDays = count)
    Heading("Weekly challenge")
    Choices(challenges, choice) { choice = it }
    Choices(
        (1..7).map { if (it == 1) "1 day" else "$it days" },
        if (count == 1) "1 day" else "$count days",
    ) {
        count = it.substringBefore(" ").toInt()
    }
    if (b.entries.any { it.day in b.today.minusDays(14)..b.today.minusDays(1) }) {
        val suggestion = trackingSuggestion(b.entries, draft, b.today)
        Hint("Your pace over the last 14 days suggests $suggestion out of 7 days.")
        Link("Use my recent pace") { count = suggestion }
    }
    Hint("The same challenge is used when you look back at earlier weeks.")
    Action("Save challenge", Icons.Rounded.Check, Modifier.fillMaxWidth()) {
        b.configure(draft)
        b.done()
        b.message("Challenge saved")
    }
}

@Composable
fun ProfileGuide() {
    val b = journal
    val p = b.profile
    var page by rememberSaveable { mutableIntStateOf(0) }
    var name by rememberSaveable { mutableStateOf(p.name) }
    var aim by rememberSaveable { mutableStateOf(p.aim) }
    var weight by rememberSaveable {
        mutableStateOf(
            if (p.targetWeight > 0) (p.targetWeight * p.factor(Metric.Weight)).pretty() else ""
        )
    }
    var challenge by rememberSaveable { mutableStateOf(p.challenge) }
    var count by rememberSaveable { mutableIntStateOf(p.targetDays) }
    val fields =
        listOf(Metric.Energy) + macros + listOf(Metric.Water, Metric.Steps, Metric.Training)
    var draft by remember { mutableStateOf(fields.map { (p.goal(it) * p.factor(it)).pretty() }) }
    SheetTop("Your plan")
    Meter((page + 1) / 3f, accent, 6)
    Glass(Modifier.fillMaxWidth(), tint = accent) {
        Glyph(
            listOf(Icons.Rounded.Person, Icons.Rounded.DonutLarge, Icons.Rounded.Flag)[page],
            accent,
            46,
        )
        Spacer(Modifier.height(10.dp))
        Txt(
            listOf("What matters to you?", "Set your targets", "Make it a habit")[page],
            23,
            ink,
            bold,
        )
        Hint("Step ${page+1} of 3")
    }
    when (page) {
        0 -> {
            Field("First name (optional)", name) { name = it }
            Choices(listOf("Consistency", "Nutrition", "Hydration", "Strength", "Walking"), aim) {
                aim = it
                challenge =
                    when (it) {
                        "Hydration" -> "Water goal"
                        "Strength" -> "Workout days"
                        "Walking" -> "Step goal"
                        else -> "Meal days"
                    }
            }
            Field("Goal weight in ${p.unit(Metric.Weight)} (optional)", weight, true) {
                weight = it
            }
            Hint(
                "Your focus sets the suggested weekly challenge. You can edit it in the last step."
            )
        }
        1 -> {
            Hint(
                "Choose your own daily targets. Example values are editable. Enter zero to skip a goal except energy."
            )
            fields.forEachIndexed { i, m ->
                Field("${m.title} (${p.unit(m)})", draft[i], true) { value ->
                    draft = draft.toMutableList().apply { set(i, value) }
                }
            }
        }
        else -> {
            Choices(challenges, challenge) { challenge = it }
            Choices(
                (1..7).map { if (it == 1) "1 day" else "$it days" },
                if (count == 1) "1 day" else "$count days",
            ) {
                count = it.substringBefore(" ").toInt()
            }
            val preview = p.copy(challenge = challenge, targetDays = count)
            GoalWeek(p.weekOf(b.today), b.entries.groupBy { it.day }, preview)
        }
    }
    Action(
        if (page == 2) "Save my plan" else "Continue",
        Icons.AutoMirrored.Rounded.ArrowForward,
        Modifier.fillMaxWidth(),
        enabled = page != 1 || draft[0].amount() > 0,
    ) {
        if (page < 2) page++
        else {
            val goals = p.goals.toMutableList()
            fields.forEachIndexed { i, m -> goals[m.ordinal] = p.updatedGoal(m, draft[i]) }
            b.configure(
                p.copy(
                    name = name.trim(),
                    aim = aim,
                    targetWeight = weight.amount() / p.factor(Metric.Weight),
                    goals = goals,
                    challenge = challenge,
                    targetDays = count,
                    configured = true,
                )
            )
            b.done()
            b.message("Your plan is ready")
        }
    }
    if (page > 0) Link("Back") { page-- }
}
