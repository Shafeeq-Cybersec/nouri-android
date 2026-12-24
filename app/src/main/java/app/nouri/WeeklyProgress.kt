package app.nouri

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle

internal data class Finding(val title: String, val detail: String, val points: List<DailyPoint>)

internal fun summarize(
    points: List<DailyPoint>,
    p: Profile,
    metric: Metric,
    locale: java.util.Locale,
): Finding {
    val data = points.filter { !it.reading.partial && it.reading.value != null }
    val goal = p.goal(metric)
    val unit = if (metric == Metric.Water && !p.ounces) "L" else p.unit(metric)
    fun show(n: Double) =
        if (unit == "L") (kotlin.math.round(n / 10) / 100).inputText() else p.show(metric, n)
    fun format(n: Double) = "${show(n)} $unit"
    if (data.isEmpty())
        return Finding(
            "No complete totals yet",
            if (points.any { it.reading.partial })
                "Some foods are missing ${metric.title.lowercase()} values. Add them to see a complete daily total."
            else "Your ${metric.title.lowercase()} trend will appear when you log an entry.",
            emptyList(),
        )
    val peak = data.maxBy { it.reading.value!! }
    val day = peak.date.dayOfWeek.getDisplayName(TextStyle.FULL, locale)
    val amount = peak.reading.value!!
    val met = data.count { it.date !in p.flexDays && it.reading.value!! >= goal }
    if (metric == Metric.Energy) {
        val (weekend, work) = data.partition { it.date.dayOfWeek.value > 5 }
        if (weekend.size == 2 && work.size >= 3) {
            val a = weekend.completeValues().average()
            val b = work.completeValues().average()
            return Finding(
                when {
                    show(a) == show(b) -> "Similar daily averages"
                    a < b -> "Weekends ran a little lighter"
                    else -> "Higher weekend average"
                },
                "You logged an average of ${format(a)} on the weekend and ${format(b)} on logged weekdays.",
                weekend,
            )
        }
    }
    if (metric == Metric.Water && goal > 0 && data.size > 1) {
        val near =
            data.filter {
                it.date !in p.flexDays && goal - it.reading.value!! in .0001..p.quickGlass()
            }
        return Finding(
            if (met > 0) "$met ${if(met==1) "day" else "days"} at your water goal"
            else "Water this week",
            if (near.isEmpty())
                "You averaged ${format(data.completeValues().average())} across ${data.size} logged days."
            else
                "Within one ${p.waterServing(p.quickGlass())} serving of ${format(goal)} on " +
                    near.joinToString {
                        it.date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)
                    } +
                    ".",
            data,
        )
    }
    if (data.size > 1 && data.all { show(it.reading.value!!) == show(amount) })
        return Finding(
            "Consistent daily totals",
            "You logged " + format(amount) + " on each of " + data.size + " days.",
            data,
        )
    val comparison =
        when {
            goal <= 0 || peak.date in p.flexDays -> ""
            amount == goal -> " You reached your goal."
            else ->
                " That’s ${format(kotlin.math.abs(goal-amount))} ${if(amount>goal) "above" else "below"} your goal."
        }
    return Finding(
        if (data.size == 1) "$day’s log"
        else if (metric == Metric.Protein) "$day was your strongest day"
        else "Highest total on $day",
        "You logged ${format(amount)}.$comparison",
        listOf(peak),
    )
}

@Composable
private fun DayBreakdown(point: DailyPoint, metric: Metric) {
    val b = journal
    val p = b.profile
    val water = metric == Metric.Water
    val rows =
        remember(b.entries, point.date, metric) {
            b.entries
                .filter {
                    it.day == point.date && it.kind == (if (water) Kind.Water else Kind.Meal)
                }
                .sortedBy { it.started }
        }
    val tone = metric.hue()
    val total = point.reading.value
    Column(
        Modifier.fillMaxWidth()
            .testTag("selectedDay")
            .background(lerp(panelFill, tone, .075f), RoundedCornerShape(22.dp))
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Txt(if (water) "Drinks" else "Meals", 18, ink, bold, Modifier.weight(1f))
            Txt(point.date.format(shortDate), 13, muted)
        }
        if (rows.isEmpty())
            Txt(
                "No " + (if (water) "drinks" else "meals") + " logged on this day.",
                14,
                muted,
                Modifier.padding(top = 10.dp),
            )
        rows.forEach { row ->
            val value = if (water) row.amount else row.nutrient(metric).takeIf { row.has(metric) }
            Row(
                Modifier.fillMaxWidth().padding(top = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (water) Glyph(Icons.Rounded.WaterDrop, waterBlue, 36) else MealImage(row, 38)
                Column(Modifier.weight(1f)) {
                    Txt(if (water) row.time() else row.label, 14, ink, semi)
                    if (!water) Txt(row.group.ifEmpty { row.time() }, 12, muted)
                }
                Column(horizontalAlignment = Alignment.End) {
                    val display =
                        when {
                            value == null -> "Unknown"
                            water -> p.waterServing(value)
                            else -> p.show(metric, value) + " " + p.unit(metric)
                        }
                    Txt(display, 14, if (value == null) muted else tone, semi)
                    if (value != null && total != null && total > 0 && !point.reading.partial)
                        Box(Modifier.width(60.dp).padding(top = 5.dp)) {
                            Meter(goalFraction(value, total), tone, 4)
                        }
                }
            }
        }
        if (point.reading.partial)
            Txt("The total includes only known amounts.", 12, muted, Modifier.padding(top = 9.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Progress() {
    val b = journal
    val p = b.profile
    var details by rememberSaveable { mutableStateOf(false) }
    if (details) {
        BackHandler { details = false }
        DetailedProgress { details = false }
        return
    }
    val metrics = listOf(Metric.Protein, Metric.Energy, Metric.Water)
    var tab by rememberSaveable { mutableIntStateOf(if (p.aim == "Hydration") 2 else 0) }
    val m = metrics[tab]
    val end = b.date
    val data = remember(b.entries, end, m) { b.entries.trend(end, 14, m) }
    val points = data.takeLast(7)
    val values = points.completeValues()
    val previous = data.take(7).completeValues()
    val goal = p.goal(m)
    val tone = m.hue()
    var selected by rememberSaveable(m, end) { mutableIntStateOf(-1) }
    var review by rememberSaveable(m, end) { mutableStateOf(false) }
    val reading = points.getOrNull(selected)
    val unit = if (m == Metric.Water && !p.ounces) "L" else p.unit(m)
    fun show(n: Double) =
        if (unit == "L") (kotlin.math.round(n / 10) / 100).inputText() else p.show(m, n)
    val formatter = DateTimeFormatter.ofPattern("MMM d", appLocale)
    val start = points.first().date
    val dates =
        "${start.format(formatter)} – " +
            if (start.month == end.month) end.dayOfMonth else end.format(formatter)
    val locale = appLocale
    val finding = summarize(points, p, m, locale)
    Column(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 17.dp, vertical = 8.dp)
    ) {
        Row(Modifier.heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
            Txt(
                copyText(R.string.n_progress),
                if (uiScale) 25 else 30,
                ink,
                bold,
                Modifier.weight(1f),
                fit = true,
            )
            Txt(
                dates,
                13,
                muted,
                Modifier.clickable { b.open(Panel.Month) }.padding(vertical = 14.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        ChoiceStrip(
            metrics.map { if (it == Metric.Energy && p.joules) "Energy" else it.title },
            tab,
        ) {
            tab = it
        }
        Spacer(Modifier.height(16.dp))
        Column(
            Modifier.fillMaxWidth().background(panelFill, RoundedCornerShape(22.dp)).padding(16.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 27.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Txt(
                    reading?.date?.format(shortDate) ?: "Daily average",
                    13,
                    muted,
                    Modifier.weight(1f),
                )
                if (reading != null)
                    Txt(
                        "Week",
                        14,
                        accent,
                        semi,
                        Modifier.clip(RoundedCornerShape(12.dp))
                            .background(softAccent)
                            .clickable { selected = -1 }
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                else if (previous.isNotEmpty() && values.isNotEmpty()) {
                    val delta = values.average() - previous.average()
                    Icon(
                        if (delta >= 0) Icons.AutoMirrored.Rounded.TrendingUp
                        else Icons.AutoMirrored.Rounded.TrendingDown,
                        null,
                        Modifier.size(15.dp),
                        tint = tone,
                    )
                    Txt(
                        " " +
                            (if (delta < 0) "−" else "+") +
                            show(kotlin.math.abs(delta)) +
                            " $unit vs last week",
                        12,
                        tone,
                        semi,
                        fit = true,
                    )
                }
            }
            val count =
                if (reading != null) reading.reading.value
                else values.takeIf { it.isNotEmpty() }?.average()
            Row(
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Txt(
                    if (count == null) "—"
                    else show(count) + if (reading?.reading?.partial == true) "+" else "",
                    41,
                    ink,
                    bold,
                    Modifier.weight(1f, false),
                    fit = true,
                )
                Txt(" $unit" + if (reading == null) " / day" else "", 14, muted)
            }
            if (reading == null && values.size < 7)
                Txt("${values.size} of 7 days with complete totals", 12, muted)
            val max = maxOf(goal, points.maxOf { it.reading.value ?: 0.0 }, 1.0) * 1.21
            Box(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                Row(Modifier.fillMaxWidth()) {
                    points.forEachIndexed { i, point ->
                        val value = point.reading.value
                        val day = point.date.dayOfWeek.getDisplayName(TextStyle.NARROW, appLocale)
                        val on = selected == i
                        val shade = if (selected >= 0 && !on) tone.copy(.36f) else tone
                        Column(
                            Modifier.weight(1f)
                                .testTag("weekBar$i")
                                .semantics {
                                    this.selected = on
                                    contentDescription =
                                        point.date.format(shortDate) +
                                            " · " +
                                            if (value == null) "Not logged"
                                            else
                                                show(value) +
                                                    " $unit" +
                                                    if (point.reading.partial) " partial" else ""
                                }
                                .clickable { selected = if (on) -1 else i },
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                Modifier.fillMaxWidth().height(147.dp),
                                contentAlignment = Alignment.BottomCenter,
                            ) {
                                if (value == null) Txt("–", 15, muted)
                                else
                                    Box(
                                        Modifier.width(21.dp)
                                            .height((147 * value / max).dp.coerceAtLeast(3.dp))
                                            .background(
                                                Brush.verticalGradient(
                                                    listOf(
                                                        shade,
                                                        shade.copy(alpha = shade.alpha * .5f),
                                                    )
                                                ),
                                                RoundedCornerShape(7.dp),
                                            )
                                    ) {
                                        if (point.reading.partial)
                                            Box(
                                                Modifier.align(Alignment.TopCenter)
                                                    .size(5.dp)
                                                    .background(ink, CircleShape)
                                            )
                                    }
                            }
                            Txt(
                                day,
                                13,
                                if (on) tone else muted,
                                if (on) bold else semi,
                                Modifier.padding(top = 8.dp),
                            )
                            Box(
                                Modifier.padding(top = 2.dp)
                                    .sizeIn(minWidth = 26.dp, minHeight = 26.dp)
                                    .background(if (on) tone else Color.Transparent, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Txt(
                                    point.date.dayOfMonth.toString(),
                                    13,
                                    if (on)
                                        (if (tone.luminance() > .179f) Color.Black else Color.White)
                                    else ink,
                                    if (on) bold else semi,
                                )
                            }
                        }
                    }
                }
                if (goal > 0)
                    Canvas(Modifier.fillMaxWidth().height(147.dp)) {
                        val y = size.height * (1 - goal / max).toFloat()
                        drawLine(
                            tone.copy(.82f),
                            Offset(0f, y),
                            Offset(size.width, y),
                            1.dp.toPx(),
                            pathEffect =
                                PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())),
                        )
                    }
            }
            Spacer(Modifier.height(13.dp))
            if (goal > 0) Txt("┄  Goal · ${show(goal)} $unit", 13, tone)
            if (points.any { it.reading.partial })
                Txt("Partial totals (+) are excluded from averages.", 12, muted)
        }
        Spacer(Modifier.height(15.dp))
        if (reading != null) DayBreakdown(reading, m)
        else
            Column(
                Modifier.fillMaxWidth()
                    .background(softAccent, RoundedCornerShape(22.dp))
                    .padding(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(17.dp), tint = accent)
                    Txt("  WEEKLY INSIGHT", 12, accent, bold)
                }
                Txt(finding.title, 19, ink, bold, Modifier.padding(top = 10.dp, bottom = 7.dp))
                Txt(finding.detail, 14, muted)
                val label =
                    when {
                        finding.points.isEmpty() -> "Open diary"
                        m == Metric.Water -> "Review hydration"
                        finding.points.size > 1 -> "Review days"
                        else ->
                            "See ${finding.points.single().date.dayOfWeek.getDisplayName(TextStyle.FULL,locale)}’s meals"
                    }
                Link("$label →") { if (finding.points.isEmpty()) b.select(0) else review = true }
            }
        Action("Weekly review", Icons.Rounded.DateRange, Modifier.fillMaxWidth(), false) {
            b.open(Panel.Review)
        }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Link("Detailed trends") { details = true }
            Link(if (reading == null) "Patterns" else "Open this day") {
                if (reading == null) b.open(Panel.Patterns)
                else {
                    b.date = reading.date
                    b.select(0)
                }
            }
        }
    }
    if (review)
        ModalBottomSheet(onDismissRequest = { review = false }, containerColor = panelFill) {
            Column(
                Modifier.verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 20.dp)
            ) {
                finding.points.forEach { point ->
                    DayBreakdown(point, m)
                    Link("Open day") {
                        b.date = point.date
                        b.select(0)
                    }
                }
            }
        }
}
