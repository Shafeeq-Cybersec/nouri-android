package app.nouri

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import kotlin.math.*

@Composable
fun CalendarButton() {
    val b = journal
    Box(Modifier.size(42.dp).clip(CircleShape).background(ink.copy(alpha = .09f))
        .clickable(role = Role.Button) { b.open(Panel.Month) }, contentAlignment = Alignment.Center) {
        Icon(painterResource(R.drawable.today_calendar_days), "Calendar", Modifier.size(20.dp), tint = ink)
    }
}

// Keep the weekly strip, dial and three nutrients together at common large-text settings.
// Narrower windows and extra-large type get more room for each nutrient.
internal val stackedDashboard: Boolean
    @Composable get() {
        val scale = LocalDensity.current.fontScale
        return scale > 1.35f || (scale > 1.15f && windowDp.width < 350.dp)
    }

@Composable
fun TodayTitle(title: String, week: () -> Unit) {
    val b = journal
    val large = stackedDashboard || windowDp.width < 355.dp
    val scaled = LocalDensity.current.fontScale > 1.15f
    val date = b.date.format(DateTimeFormatter.ofPattern(if (scaled) "MMM d" else "EEE, MMM d", appLocale))
    val orange = if (dark) gold else Color(0xFFAB4800)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).testTag("pickDay").clickable(role = Role.Button) { week() }
            .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Txt(title, if (large) 24 else if (scaled) 24 else 30, ink, bold, Modifier.weight(1f, false), fit = true)
            if (!large && title.length <= 7) {
                Spacer(Modifier.width(if (scaled) 7.dp else 12.dp))
                Txt(date, if (scaled) 11 else 13, muted, fit = true)
                Icon(painterResource(R.drawable.today_chevron_down), null, Modifier.size(16.dp), tint = muted)
            }
        }
        Row(Modifier.heightIn(min = 39.dp).clip(CircleShape)
            .clickable(onClickLabel = "Weekly review") { b.open(Panel.Review) }
            .padding(horizontal = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.today_flame), "Day streak", Modifier.size(20.dp), tint = orange)
            Spacer(Modifier.width(3.dp))
            Txt(b.streak.toString(), if (scaled) 15 else 18, orange, bold)
        }
        Spacer(Modifier.width(8.dp))
        CalendarButton()
    }
}

@Composable
internal fun WeekStrip() {
    val b = journal
    val dates = b.profile.weekOf(b.date)
    val locale = appLocale
    val compact = LocalDensity.current.fontScale > 1.15f || windowDp.height < 795.dp
    Row(
        Modifier.fillMaxWidth().testTag("week").pointerInput(dates) {
            var dx = 0f
            detectHorizontalDragGestures(
                onDragStart = { dx = 0f },
                onDragEnd = {
                    if (dx > 56.dp.toPx()) b.navigate(-7)
                    if (dx < -56.dp.toPx()) b.navigate(7)
                },
            ) { change, delta ->
                change.consume()
                dx += delta
            }
        },
    ) {
        dates.forEach { day ->
            val chosen = b.date == day
            val enabled = day <= b.today
            val shade = when {
                chosen -> base
                enabled -> ink
                else -> muted
            }
            val logged = b.entries.any { it.day == day && (it.kind == Kind.Meal || it.kind == Kind.Workout || it.kind == Kind.Photo) }
            Column(
                Modifier.weight(1f).padding(horizontal = 3.dp).clip(CircleShape)
                    .background(if (chosen) accent else Color.Transparent)
                    .semantics {
                        contentDescription = day.format(shortDate)
                        selected = chosen
                    }.clickable(enabled = enabled, role = Role.Button) { b.date = day }
                    .heightIn(min = if (compact) 51.dp else 60.dp).padding(vertical = 3.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Txt(day.dayOfWeek.getDisplayName(TextStyle.NARROW, locale), if (compact) 10 else 13,
                    if (chosen) shade else muted, semi, center = true, fit = true)
                Spacer(Modifier.height(2.dp))
                Txt(day.dayOfMonth.toString(), if (compact) 13 else 18, shade, bold, center = true, fit = true)
                Spacer(Modifier.height(3.dp))
                Box(Modifier.size(4.dp).background(when {
                    !logged -> Color.Transparent
                    chosen -> shade
                    else -> accent
                }, CircleShape))
            }
        }
    }
}

@Composable
fun MonthSheet() {
    val b = journal
    var first by rememberSaveable { mutableStateOf(b.date.withDayOfMonth(1).toString()) }
    val start = LocalDate.parse(first)
    val days = b.profile.weekOf(start).first()
    val month = YearMonth.from(start)
    val marks =
        remember(b.entries) {
            b.entries
                .filter {
                    it.kind in
                        listOf(
                            Kind.Meal,
                            Kind.Weight,
                            Kind.Water,
                            Kind.Workout,
                            Kind.Photo,
                            Kind.Measurement,
                            Kind.Steps,
                        )
                }
                .map { it.day }
                .toSet()
        }
    SheetTop("Choose date")
    Link("History") { b.open(Panel.History) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Orb(Icons.Rounded.ChevronLeft, "Previous month", 44) {
            first = start.minusMonths(1).toString()
        }
        Txt(
            start.format(DateTimeFormatter.ofPattern("LLLL yyyy", appLocale)),
            19,
            ink,
            bold,
            Modifier.weight(1f),
            true,
            true,
        )
        IconButton(
            { first = start.plusMonths(1).toString() },
            enabled = start.plusMonths(1) <= b.today,
        ) {
            Icon(Icons.Rounded.ChevronRight, "Next month")
        }
    }
    Glass(Modifier.fillMaxWidth(), padding = 8) {
        Row(Modifier.fillMaxWidth()) {
            repeat(7) {
                Txt(
                    days.plusDays(it.toLong()).dayOfWeek.getDisplayName(TextStyle.SHORT, appLocale),
                    12,
                    muted,
                    semi,
                    Modifier.weight(1f),
                    true,
                    true,
                )
            }
        }
        repeat(6) { week ->
            if (days.plusWeeks(week.toLong()) <= month.atEndOfMonth())
                Row(Modifier.fillMaxWidth()) {
                    repeat(7) { i ->
                        val d = days.plusDays(week * 7L + i)
                        val selected = d == b.date
                        val inMonth = YearMonth.from(d) == month
                        Column(
                            Modifier.weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (selected) accent else Color.Transparent)
                                .semantics { if (inMonth) contentDescription = d.format(shortDate) }
                                .clickable(enabled = inMonth && d <= b.today) {
                                    b.date = d
                                    b.done()
                                },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            if (inMonth) {
                                Txt(
                                    d.dayOfMonth.toString(),
                                    15,
                                    when {
                                        selected -> base
                                        d > b.today -> muted.copy(alpha = .48f)
                                        d == b.today -> accent
                                        else -> ink
                                    },
                                    semi,
                                    fit = true,
                                )
                                Spacer(Modifier.height(3.dp))
                                Box(
                                    Modifier.size(4.dp)
                                        .background(
                                            if (d in b.profile.flexDays) readable(mint)
                                            else if (d !in marks) Color.Transparent
                                            else if (selected) base else accent,
                                            CircleShape,
                                        )
                                )
                            }
                        }
                    }
                }
        }
    }
    Action(copyText(R.string.n_today), Icons.Rounded.Today, Modifier.fillMaxWidth()) {
        b.date = b.today
        b.done()
    }
}

@Composable
fun Rule() = HorizontalDivider(color = ink.copy(alpha = .15f))

@Composable
internal fun GoalDial(actual: Double, target: Double, side: Dp) {
    val tone = accent
    val colors = listOf(tone, lerp(tone, Color.Black, .16f))
    Box(Modifier.size(side).testTag("goalDial"), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().semantics {
            if (target > 0) progressBarRangeInfo = ProgressBarRangeInfo(goalFraction(actual, target), 0f..1f)
        }) {
            val thickness = size.width * .094f
            val inset = thickness / 2
            val style = Stroke(thickness, cap = StrokeCap.Round)
            drawCircle(tone.copy(alpha = .17f), size.width / 2 - inset, style = style)
            if (actual > 0 && target > 0) drawArc(Brush.verticalGradient(colors), -90f,
                360f * goalFraction(actual, target), false, Offset(inset, inset),
                Size(size.width - thickness, size.height - thickness), style = style)
        }
        Column(Modifier.fillMaxWidth(.68f), horizontalAlignment = Alignment.CenterHorizontally) {
            if (target>0) {
                Txt("${(actual*100/target).roundToInt()}%", if (side>=115.dp) 27 else 23,ink,bold,center=true,fit=true)
                Txt("eaten",12,muted,fit=true)
            } else Icon(painterResource(R.drawable.today_flame),null,Modifier.size(side*.25f),tint=tone)
        }
    }
}

@Composable
fun EnergySummary(rows: List<Entry>) {
    val b = journal
    val p = b.profile
    val energy = Metric.Energy
    val food = rows.filter { it.kind == Kind.Meal }
    val used = food.observation(energy)
    val total = used.value ?: 0.0
    val goal = p.goal(energy)
    val paused = b.date in p.flexDays
    val incomplete = food.isNotEmpty() && (used.partial || used.value == null)
    val balance = !paused && !incomplete && goal > 0
    val value = if (balance) abs(goal - total) else total
    val unit = p.unit(energy)
    val energyName = if (p.joules) "Energy" else "Calories"
    val caption = when {
        paused -> "Goals paused"
        incomplete -> "$energyName logged"
        !balance -> "$energyName eaten"
        total > goal -> "$energyName over"
        else -> "$energyName left"
    }
    val scale = LocalDensity.current.fontScale
    val large = stackedDashboard
    val scaled = scale > 1.15f
    val short = windowDp.height < 795.dp
    val tight = windowDp.height < 835.dp || windowDp.width < 370.dp
    val readings = p.tiles.associateWith { food.observation(it) }
    val canCompare = b.canCompareMacros
    val left = b.showRemainingMacros && canCompare
    Column(Modifier.fillMaxWidth().testTag("energy"),
        verticalArrangement = Arrangement.spacedBy(if (large) 8.dp else if (short || scaled) 10.dp else if (tight) 13.dp else 19.dp)) {
        Row(Modifier.fillMaxWidth().testTag("details")
            .then(if (large) Modifier else Modifier.clip(RoundedCornerShape(22.dp)))
            .clickable(role = Role.Button, onClickLabel = "Nutrition details") { b.open(Panel.Details) },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (tight) 20.dp else 26.dp)) {
            val dial = when {
                large -> minOf(112.dp, windowDp.width * .30f)
                short -> 108.dp
                tight -> 113.dp
                else -> 120.dp
            }
            GoalDial(total, if (balance) goal else 0.0, minOf(dial, windowDp.width * .385f))
            Column(Modifier.weight(1f)) {
                Txt(caption, if (large) 15 else if (scaled) 13 else 16, accent, semi, fit = true)
                val number = if (incomplete) used.display(p, energy) else p.show(energy, value)
                Txt(number, if (large) 30 else if (scaled) 48 else if (tight) 50 else 56, ink, bold, Modifier.testTag("balance"), fit = true)
                val line = when {
                    balance -> "${p.show(energy, total)} of ${p.show(energy, goal)} $unit"
                    incomplete -> "$unit · Incomplete"
                    else -> "$unit eaten"
                }
                Txt(line, if (scaled) 11 else 13, muted, fit = true)
            }
        }
        val titles = p.tiles.associateWith {
            when (it) {
                Metric.Protein -> copyText(R.string.n_protein)
                Metric.Carbs -> copyText(R.string.n_carbs)
                Metric.Fat -> copyText(R.string.n_fat)
                else -> it.title
            }
        }
        val stack = large || titles.values.any { it.length > 9 } ||
            p.tiles.any { readings.getValue(it).display(p, it).length > 6 }
        FlowRow(
            Modifier.fillMaxWidth(),
            maxItemsInEachRow = if (stack) 1 else 3,
            horizontalArrangement = Arrangement.spacedBy(if (scaled) 12.dp else 18.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            p.tiles.forEach { metric ->
                val reading = readings.getValue(metric)
                val target = if (paused) 0.0 else p.goal(metric)
                val known = food.isEmpty() || (reading.value != null && !reading.partial)
                val eaten = reading.value ?: 0.0
                val delta = target - eaten
                val number = when {
                    !left -> if (food.isEmpty()) "0" else reading.display(p, metric)
                    !known || target <= 0 -> "—"
                    else -> p.show(metric, abs(delta))
                }
                val unitText = when {
                    left && (target <= 0 || !known) -> p.unit(metric)
                    left && delta < 0 -> "${p.unit(metric)} over"
                    left -> "${p.unit(metric)} left"
                    target > 0 -> "/ ${p.show(metric, target)} ${p.unit(metric)}"
                    else -> p.unit(metric)
                }
                val color = metric.hue()
                Column(Modifier.weight(1f).testTag(metric.name)
                    .combinedClickable(
                        role = Role.Button,
                        onClick = { b.open(Panel.Details, text = metric.name) },
                        onLongClickLabel = if (left) "Show amounts eaten" else "Show amounts left",
                        onLongClick = if (canCompare) { { b.showRemainingMacros = !left } } else null,
                    )
                    .padding(vertical = 2.dp)) {
                    if (stack) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Txt(titles.getValue(metric), 15, color, semi, Modifier.weight(1.25f), fit = true)
                            Txt(number, 15, ink, semi, Modifier.weight(.85f, false), fit = true)
                            Spacer(Modifier.width(5.dp))
                            Txt(unitText, 14, muted, modifier = Modifier.weight(1f, false), fit = true)
                        }
                    } else {
                        Txt(titles.getValue(metric), if (scaled) 12 else 14, color, semi, fit = true)
                        Spacer(Modifier.height(2.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Txt(number, if (scaled) 15 else 19, ink, bold, Modifier.weight(1f, false), fit = true)
                            Spacer(Modifier.width(if (scaled) 3.dp else 4.dp))
                            Txt(unitText, if (scaled) 10 else 12, muted, fit = true)
                        }
                    }
                    if (target > 0) {
                        Spacer(Modifier.height(if (stack) 2.dp else 7.dp))
                        Meter(if (left && !known) 0f else goalFraction(if (left) delta else eaten, target), color)
                    }
                }
            }
        }
        if (food.isNotEmpty() && readings.values.any { it.partial || it.value == null })
            Hint(if (left) "Missing amounts prevent a full estimate." else "— missing  ·  + partial total")
        if (left && p.tiles.any { p.goal(it) <= 0 }) Hint("Set a goal to see the remaining amount.")
    }
}

@Composable
fun FoodBar() {
    val b = journal
    Column(Modifier.fillMaxWidth().padding(horizontal=17.dp, vertical=4.dp)) {
        val notice = b.notice
        if (notice?.scanDay == b.date && b.busy.isBlank()) {
            Row(Modifier.fillMaxWidth().padding(bottom=9.dp)
                .background(lerp(panelFill,readable(mint),.09f),RoundedCornerShape(16.dp))
                .semantics { liveRegion=LiveRegionMode.Polite }.padding(horizontal=12.dp),
                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                Icon(Icons.Rounded.CheckCircleOutline,null,Modifier.size(19.dp),tint=readable(mint))
                Txt(notice.text,14,ink,semi,Modifier.weight(1f),fit=true)
                Link("Undo") { if(b.notice===notice){ b.notice=null;notice.undo?.invoke() } }
            }
        }
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement=Arrangement.spacedBy(9.dp)) {
            Row(Modifier.weight(1.5f).clip(CircleShape).background(tile).heightIn(min=50.dp).fillMaxHeight(),
                verticalAlignment=Alignment.CenterVertically) {
                Row(Modifier.weight(1f).fillMaxHeight().testTag("logFood").combinedClickable(role=Role.Button,
                    onClick = { b.open(Panel.Food, text = "quick") },
                    onLongClickLabel="Quick log", onLongClick={ b.open(Panel.Food,text="repeat") })
                    .padding(start=10.dp,end=4.dp),verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.Center) {
                    Icon(Icons.Rounded.Add,null,Modifier.size(19.dp),tint=ink)
                    Txt(" Log food",16,ink,semi,Modifier.weight(1f,false),fit=true)
                }
                Spacer(Modifier.size(1.dp,20.dp).background(ink.copy(alpha=.15f)))
                IconButton({b.open(Panel.Add)},Modifier.testTag("add")) {
                    Icon(Icons.Rounded.MoreHoriz,copyText(R.string.a_add_day),Modifier.size(20.dp),tint=ink)
                }
            }
            ScanButton("Scan",Modifier.weight(1f).fillMaxHeight().testTag("scanMeal"),scan=true) {
                b.open(Panel.MealScan,b.newMeal())
            }
        }
    }
}
