package app.nouri

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.foundation.shape.*
import java.time.format.DateTimeFormatter
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

val measurements =
    listOf("Waist", "Hips", "Chest", "Arm", "Thigh", "Neck", "Wrist", "Calf", "Body fat")

fun List<Entry>.measurement(name: String) =
    filter { it.kind == Kind.Measurement && it.label == name }.maxByOrNull { it.started }?.amount
        ?: 0.0

// Keep scale labels in display units (e.g. 1k, 2k) and the bars in stored units.
private fun chartPeak(points: List<DailyPoint>, goal: Double, factor: Double): Double {
    val peak = maxOf(goal, points.maxOf { it.reading.value ?: 0.0 }, 1.0) * factor
    val step = 10.0.pow(floor(log10(peak))) / 2.0
    return ceil(peak / step) * step / factor
}

@Composable
private fun DaySeries(
    points: List<DailyPoint>,
    index: Int,
    goal: Double,
    peak: Double = chartPeak(points, goal, 1.0),
    choose: (Int) -> Unit,
) {
    val track = muted
    val active = accent
    val target = accent
    val label = muted.copy(alpha = .8f)
    val night = dark
    val violet = journal.profile.accent == 19
    val n = points.size
    val selected = points[index]
    val info = selected.date.format(shortDate)
    val seven = n == 7
    Column(Modifier.fillMaxWidth()) {
        Canvas(Modifier.fillMaxWidth().height(158.dp)
            .semantics {
                contentDescription = "Daily totals, $info selected"
                progressBarRangeInfo = ProgressBarRangeInfo(index.toFloat(), 0f..(n - 1).toFloat(), n - 2)
                setProgress { value ->
                    choose(value.toInt().coerceIn(points.indices))
                    true
                }
            }
            .pointerInput(n) {
                fun pick(x: Float) = choose((x * n / size.width).toInt().coerceIn(points.indices))
                detectHorizontalDragGestures(onDragStart = { pick(it.x) }) { change, _ ->
                    change.consume()
                    pick(change.position.x)
                }
            }
            .pointerInput(n) { detectTapGestures { choose((it.x * n / size.width).toInt().coerceIn(points.indices)) } }) {
            val step = size.width / n
            val bottom = size.height - 5.dp.toPx()
            val h = bottom - 9.dp.toPx()
            for (j in 0..2) {
                val y = bottom - h * j * .4f
                drawLine(label.copy(alpha = .18f), Offset(0f, y), Offset(size.width, y), .7.dp.toPx())
            }
            points.forEachIndexed { i, day ->
                val tone = if (i == index) active else track.copy(alpha = .8f)
                val x = (i + .5f) * step
                val value = day.reading.value
                val width = step * .56f
                when {
                    value == null -> drawLine(tone, Offset(x - 3.dp.toPx(), bottom),
                        Offset(x + 3.dp.toPx(), bottom), 1.5.dp.toPx())
                    value == 0.0 -> drawCircle(tone, 3.dp.toPx(), Offset(x, bottom), style = Stroke(1.5.dp.toPx()))
                    else -> {
                        val bar = (h * (value / peak).toFloat()).coerceAtLeast(2.dp.toPx())
                        val shades = when {
                            violet && night && i == index -> listOf(Color(0xFFF8B8FF), Color(0xFF8654FF))
                            violet && night -> listOf(Color(0xFFB49AFD), Color(0xFF7D59E1))
                            i == index -> listOf(lerp(active, Color.White, .22f), active)
                            else -> listOf(active.copy(alpha = .66f), active.copy(alpha = .5f))
                        }
                        drawRoundRect(Brush.verticalGradient(shades, bottom - bar, bottom),
                            Offset(x - width / 2, bottom - bar), Size(width, bar),
                            CornerRadius(minOf(width / 2, 8.dp.toPx())))
                        if (day.reading.partial) drawCircle(tone, 2.dp.toPx(), Offset(x, bottom - bar - 4.dp.toPx()))
                    }
                }
            }
            if (goal > 0) {
                val y = bottom - (goal / peak).toFloat() * h
                drawLine(target, Offset(0f, y), Offset(size.width, y), 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            if (seven) points.forEachIndexed { i, point ->
                val style = java.time.format.TextStyle.NARROW
                Txt(point.date.dayOfWeek.getDisplayName(style, appLocale), 12,
                    if (i == index) active else muted, semi, Modifier.weight(1f), center = true)
            } else {
                Txt(points.first().date.format(shortDate), 13, muted, modifier = Modifier.weight(1f))
                Txt(info, 13, accent, semi, Modifier.weight(1f), center = true)
                Txt(points.last().date.format(shortDate), 13, muted, modifier = Modifier.weight(1f), center = true)
            }
        }
    }
}

@Composable
internal fun DetailedProgress(back: () -> Unit) {
    val b = journal
    val p = b.profile
    var series by rememberSaveable { mutableStateOf(Metric.Energy.title) }
    val metric = Metric.entries.firstOrNull { it.title == series }
    val unit = metric?.let(p::unit) ?: if (series == "Body fat") "%" else "cm"
    fun show(n: Double) = metric?.let { p.show(it, n) } ?: n.pretty()
    var range by rememberSaveable { mutableIntStateOf(7) }
    val end = b.date
    var cursor by rememberSaveable(range, end) { mutableIntStateOf(range - 1) }
    val selected = cursor.coerceIn(0, range - 1)
    val points = remember(b.entries, end, range, series) { b.entries.trend(end, range, metric, series) }
    val activity = remember(b.entries, end, range) { b.entries.trend(end, range, Metric.Training) }
    val start = points.first().date
    val goal = if (metric == Metric.Weight && p.targetWeight > 0) p.targetWeight else metric?.let(p::goal) ?: 0.0
    val logged = points.completeValues()
    val workouts = activity.completeValues()
    val day = points[selected]
    val sessions = b.entries.count { it.kind == Kind.Workout && it.day in start..end }
    fun current(r: Observation, unitName: String): String =
        r.value?.let { show(it) + (if (r.partial) "+ " else " ") + unitName } ?: "Not logged"
    Page("Detailed trends", trailing = { Link("Overview", click = back) }) {
        CalendarButton()
        Row(Modifier.fillMaxWidth().background(ink.copy(alpha = .095f), CircleShape).padding(3.dp)) {
            for (n in listOf(7, 14, 30)) {
                Box(Modifier.weight(1f).clip(CircleShape)
                    .background(if (range == n) (if (dark) Color(0xFF535359) else Color.White) else Color.Transparent)
                    .semantics { this.selected = range == n }.clickable { range = n }.heightIn(min = 34.dp),
                    contentAlignment = Alignment.Center) {
                    Txt("$n days", 14, ink, semi, center = true, fit = true)
                }
            }
        }
        Glass(Modifier.fillMaxWidth(), padding = 18) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                var menu by remember { mutableStateOf(false) }
                Box(Modifier.weight(1f)) {
                    Row(Modifier.clickable { menu = true }, verticalAlignment = Alignment.CenterVertically) {
                        Txt(series, 17, accent, semi, Modifier.weight(1f, false), fit = true)
                        Icon(Icons.Rounded.ExpandMore, "Select metric", Modifier.size(19.dp), tint = accent)
                    }
                    DropdownMenu(menu, { menu = false }, containerColor = tile) {
                        (Metric.entries.map { it.title } + measurements).forEach { name ->
                            DropdownMenuItem(text = { Txt(name) }, onClick = { series = name; menu = false })
                        }
                    }
                }
                val fmt = DateTimeFormatter.ofPattern("MMM d", appLocale)
                val last = if (start.month == end.month) end.dayOfMonth.toString() else end.format(fmt)
                Txt("${start.format(fmt)} – $last", 14, muted, modifier = Modifier.clickable { b.open(Panel.Month) })
            }
            Spacer(Modifier.height(6.dp))
            if (logged.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Txt(show(logged.average()), 42, ink, bold, Modifier.weight(1f, false), fit = true)
                    Txt("  $unit" + (if (metric == null || metric == Metric.Weight) " average" else " / day"), 16, muted)
                }
                if (logged.size < range) Hint("Average across ${logged.size} logged days")
                if ((metric == null || metric == Metric.Weight) && logged.size > 1) {
                    val delta = logged.last() - logged.first()
                    Txt("First to latest  ·  " + (if (delta > 0) "+" else "") + show(delta) + " " + unit, 15, accent, semi)
                }
            } else Hint("No complete ${series.lowercase()} entries for this period.")
            Spacer(Modifier.height(10.dp))
            Row {
                val factor = metric?.let(p::factor) ?: 1.0
                val peak = chartPeak(points, goal, factor)
                Box(Modifier.weight(1f)) { DaySeries(points, selected, goal, peak) { cursor = it } }
                Column(Modifier.padding(start = 10.dp, top = 31.dp).height(129.dp).widthIn(max = 54.dp),
                    horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.SpaceBetween) {
                    for (i in 2 downTo 0) {
                        val v = peak * i * .4 * factor
                        Txt(if (v >= 1000) (v / 1000).pretty() + "k" else v.pretty(), 11, muted, fit = true)
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (goal > 0) Txt("–  Goal  ${show(goal)} $unit", 14, muted, modifier = Modifier.weight(1f), fit = true)
                val d = if (day.date == b.today) "Today" else day.date.format(shortDate)
                Txt("$d  ${day.reading.value?.let { show(it) + (if (day.reading.partial) "+" else "") } ?: "—"}", 14, accent, semi,
                    Modifier.clickable { b.date = day.date; b.select(0) }, fit = true)
            }
        }
        if (points.any { it.reading.partial }) Hint("Dots mark partial totals. These days are excluded from the average.")
        Heading("Daily averages", "Patterns") { b.open(Panel.Patterns) }
        Glass(Modifier.fillMaxWidth(), padding = 0) {
            macros.forEachIndexed { i, m ->
                val trend = remember(b.entries, end, range, m) { b.entries.trend(end, range, m) }
                val values = trend.completeValues()
                val color = m.hue()
                if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 18.dp), color = ink.copy(alpha = .12f))
                Row(Modifier.fillMaxWidth().clickable { series = m.title }.heightIn(min = 60.dp)
                    .padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Txt(m.title, 17, color, semi, Modifier.weight(1f), fit = true)
                    Canvas(Modifier.weight(1.13f).height(24.dp)) {
                        val lo = values.minOrNull() ?: 0.0
                        val span = ((values.maxOrNull() ?: 0.0) - lo).coerceAtLeast(1.0)
                        var prior: Offset? = null
                        trend.forEachIndexed { index, point ->
                            val value = point.reading.takeUnless { it.partial }?.value
                            if (value == null) prior = null
                            else {
                                val at = Offset(size.width * index / (range - 1),
                                    size.height * (1 - (value - lo) / span).toFloat())
                                prior?.let {
                                    val mid = (it.x + at.x) / 2
                                    val path = Path().apply {
                                        moveTo(it.x, it.y)
                                        cubicTo(mid, it.y, mid, at.y, at.x, at.y)
                                    }
                                    drawPath(path, color, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
                                }
                                drawCircle(color, 1.35.dp.toPx(), at)
                                prior = at
                            }
                        }
                    }
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                        Txt(if (values.isEmpty()) "—" else "${values.average().grouped()} g", 18, ink, semi, fit = true)
                    }
                    Icon(Icons.Rounded.ChevronRight, null, Modifier.size(18.dp), tint = muted)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ b.date = end.minusDays(range.toLong()) }) { Icon(Icons.Rounded.ChevronLeft, "Previous period") }
            Txt("${start.format(shortDate)} – ${end.format(shortDate)}", 15, ink, semi,
                Modifier.weight(1f).clickable { b.open(Panel.Month) }.padding(vertical = 14.dp), true)
            IconButton({ b.date = end.plusDays(range.toLong()).coerceAtMost(b.today) }, enabled = end < b.today) {
                Icon(Icons.Rounded.ChevronRight, "Next period")
            }
        }
        if (metric != Metric.Training) {
            Rule()
            Heading("Training time")
            if (sessions > 0) {
                Txt("${workouts.sum().pretty()} min", 28, ink, bold)
                Hint("$sessions sessions · ${workouts.size} of $range days")
            } else Hint("No completed activities in this period.")
            DaySeries(activity, selected, 0.0) { cursor = it }
        }
        Hint("— no entry  ·  ○ logged zero")
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ cursor = selected - 1 }, enabled = selected > 0) { Icon(Icons.Rounded.ChevronLeft, "Earlier point") }
            Column(Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                horizontalAlignment = Alignment.CenterHorizontally) {
                Txt(day.date.format(shortDate), 17, ink, bold)
                Txt("$series · ${current(day.reading, unit)}", 15, ink, semi, center = true)
                if (metric != Metric.Training) Hint(activity[selected].reading.value?.let {
                    "${it.pretty()} min training"
                } ?: "No activity logged")
            }
            IconButton({ cursor = selected + 1 }, enabled = selected < range - 1) { Icon(Icons.Rounded.ChevronRight, "Later point") }
        }
        Action("Open this day", modifier = Modifier.fillMaxWidth(), primary = false) {
            b.date = day.date
            b.select(0)
        }
        Rule()
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Link("Review") { b.open(Panel.Review) }
            Link("Ingredient intake") { b.open(Panel.Ingredients) }
            Link("Diary history") { b.open(Panel.History) }
            Link("Log weight") { b.open(Panel.Number, Entry(Kind.Weight, day.date)) }
            Link("Log steps") { b.open(Panel.Number, Entry(Kind.Steps, day.date)) }
        }
    }
}

@Composable
fun History(initial: String) {
    val b = journal
    var filter by rememberSaveable { mutableStateOf(initial.ifBlank { "All" }) }
    var query by rememberSaveable { mutableStateOf("") }
    var limit by remember { mutableIntStateOf(30) }
    SheetTop("Diary history")
    Field("Search names and notes", query) { query = it }
    if (filter == Kind.Steps.name) Link("Log steps") { b.open(Panel.Number,Entry(Kind.Steps,b.date)) }
    val kinds =
        listOf(
            Kind.Meal,
            Kind.Water,
            Kind.Workout,
            Kind.Fast,
            Kind.Weight,
            Kind.Measurement,
            Kind.Steps,
            Kind.Photo,
        )
    Choices(listOf("All") + kinds.map { it.name }, filter) { filter = it }
    val list =
        b.entries
            .filter {
                it.kind in kinds &&
                    (filter == "All" || filter == it.kind.name) &&
                    "${it.label} ${it.note} ${it.day}".contains(query, true)
            }
            .sortedByDescending { it.day }
    if (list.isEmpty()) Hint("No entries found.")
    list
        .take(limit)
        .groupBy { it.day }
        .forEach { (day, entries) ->
            Heading(day.format(shortDate), "Go to day") {
                b.date = day
                b.select(0)
            }
            entries.forEach { DiaryLine(it) }
        }
    if (list.size > limit) Link("Load more") { limit += 30 }
}
