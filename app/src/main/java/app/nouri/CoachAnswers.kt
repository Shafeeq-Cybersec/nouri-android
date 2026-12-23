package app.nouri

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.ClipEntry
import kotlinx.coroutines.launch
import androidx.compose.ui.unit.*
import androidx.compose.foundation.text.selection.SelectionContainer
import java.time.format.TextStyle

@Composable
internal fun CoachAnswer(chat: Entry, pending: Boolean, scale: Float, back: () -> Unit, ask: (String) -> Unit) {
    val b = journal
    val compact = scale < .985f
    val isModel = chat.source == "model"
    // Never substitute local estimates for text from the user's provider.
    val topic = if (isModel || pending) null else CoachTopic.entries.firstOrNull {
        it.question.equals(chat.label, ignoreCase = true)
    }
    AllQuestions(back)
    if (chat.day != b.today) Txt(chat.day.format(shortDate), coachSize(14), muted)
    Spacer(Modifier.height(if (compact) 6.dp else 11.dp))
    val bubble = RoundedCornerShape(24.dp, 24.dp, 6.dp, 24.dp)
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        Txt(chat.label, coachSize(16), ink, FontWeight.Medium,
            Modifier.padding(start = 20.dp).clip(bubble).background(coachMix(base, swatches[b.profile.accent],
                if (dark) .205f else .3f)).border(.8.dp, accent.copy(alpha = .19f), bubble)
                .padding(horizontal = 17.dp, vertical = if (compact) 11.dp else 14.dp),
            fit = topic != null && chat.label.length < 40 && !stackedDashboard)
    }
    Spacer(Modifier.height(if (compact) 11.dp else 19.dp))
    Row(Modifier.fillMaxWidth().heightIn(min = if (compact) 38.dp else 44.dp), verticalAlignment = Alignment.CenterVertically) {
        CoachMark()
        Spacer(Modifier.width(10.dp))
        Txt(if (isModel) "Connected model" else "From your diary", coachSize(16), accent, semi, Modifier.weight(1f))
        if (!pending) {
            var menu by remember { mutableStateOf(false) }
            val clipboard = LocalClipboard.current
            val scope = rememberCoroutineScope()
            var report by remember(chat.id) { mutableStateOf(false) }
            if (report) ReportDialog { report = false }
            Box {
                Box(Modifier.size(38.dp).clip(CircleShape).clickable { menu = true }, contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.coach_ellipsis), "Answer options", Modifier.size(20.dp), tint = muted)
                }
                DropdownMenu(menu, { menu = false }, containerColor = tile) {
                    if (isModel) DropdownMenuItem(text = { Txt("Copy answer") }, onClick = {
                        menu = false
                        val text = formatCoachReply(chat.note).plain
                        val clip = android.content.ClipData.newPlainText("Coach answer", text)
                        clip.description.extras = android.os.PersistableBundle().apply {
                            putBoolean("android.content.extra.IS_SENSITIVE", true)
                        }
                        scope.launch {
                            clipboard.setClipEntry(ClipEntry(clip))
                            if (android.os.Build.VERSION.SDK_INT < 33) b.message("Answer copied")
                        }
                    })
                    if (isModel) DropdownMenuItem(text = { Txt("Report AI content") }, onClick = { menu = false; report = true })
                    DropdownMenuItem(text = { Txt("Remove question") }, onClick = { menu = false; b.open(Panel.Confirm, chat) })
                }
            }
        }
    }
    Spacer(Modifier.height(if (compact) 2.dp else 5.dp))
    when (topic) {
        CoachTopic.Protein -> ProteinAnswer()
        CoachTopic.Water -> HydrationAnswer()
        CoachTopic.Day -> DailyAnswer()
        CoachTopic.Week -> WeekAnswer()
        CoachTopic.Challenge -> ChallengeAnswer()
        CoachTopic.Workout -> WorkoutAnswer()
        null -> {
            if (pending) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (isModel) CoachReplyText(chat.note)
            else SelectionContainer { Txt(chat.note, coachSize(18), ink, modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) }
        }
    }
    if (!pending) {
        Spacer(Modifier.height(19.dp * scale))
        Txt("Ask next", coachSize(18), ink, semi)
        Spacer(Modifier.height(11.dp * scale))
        val suggestions = when (topic) {
            CoachTopic.Day -> listOf("My protein" to CoachTopic.Protein, "Water remaining" to CoachTopic.Water)
            CoachTopic.Protein -> listOf("My daily totals" to CoachTopic.Day, "Water remaining" to CoachTopic.Water)
            else -> listOf("My daily totals" to CoachTopic.Day, "Protein remaining" to CoachTopic.Protein)
        }
        FlowRow(Modifier.fillMaxWidth().testTag("coachFollowUps"), maxItemsInEachRow = if (stackedDashboard) 1 else 2,
            horizontalArrangement = Arrangement.spacedBy(9.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((title, target) in suggestions) {
                Row(Modifier.weight(if (target == CoachTopic.Day) .87f else 1f)
                    .clip(CircleShape).background(if (dark) ink.copy(alpha = .045f) else tile)
                    .border(.8.dp, ink.copy(alpha = .15f), CircleShape).clickable(role = Role.Button) { ask(target.question) }
                    .heightIn(min = 43.dp).padding(horizontal = 13.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Txt(title, coachSize(14), ink, FontWeight.Medium, Modifier.weight(1f), fit = true)
                    Icon(painterResource(R.drawable.coach_arrow_up_right), null, Modifier.size(16.dp), tint = muted)
                }
            }
        }
    }
}

@Composable
private fun Explanation(text: String) {
    Spacer(Modifier.height(6.dp))
    Txt(text, coachSize(16), muted)
    Spacer(Modifier.height(if (windowDp.height < 815.dp) 15.dp else 20.dp))
}

@Composable
private fun AnswerPanel(tint: Color, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(23.dp)
    Column(Modifier.fillMaxWidth().clip(shape)
        .background(Brush.linearGradient(listOf(coachMix(tile, tint, if (dark) .062f else .055f), tile)))
        .border(.85.dp, tint.copy(alpha = .15f), shape).padding(horizontal = 18.dp, vertical = if (windowDp.height < 815.dp) 15.dp else 18.dp), content = content)
}

@Composable
private fun AnswerRow(title: String, value: String, tint: Color, icon: Int? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = 26.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (icon != null) Icon(painterResource(icon), null, Modifier.size(21.dp), tint = tint)
        Txt(title, coachSize(16), if (icon == null) tint else ink, semi, Modifier.weight(1f), fit = true)
        Txt(value, coachSize(16), ink, semi, Modifier.widthIn(max = windowDp.width * .45f), fit = true)
    }
}

@Composable
private fun Meter(progress: Float, tint: Color) {
    Box(Modifier.fillMaxWidth().height(7.dp).clip(CircleShape).background(tint.copy(alpha = .17f))) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(progress).clip(CircleShape).background(tint))
    }
}

private fun Profile.coachTotal(rows: List<Entry>, m: Metric, flex: Boolean): String {
    val current = if (rows.isEmpty()) "0" else rows.observation(m).display(this, m)
    val goal = if (!flex && goal(m) > 0) " / " + show(m, goal(m)) else ""
    return "$current$goal ${unit(m)}"
}

@Composable
private fun ProteinAnswer() {
    val b = journal
    val p = b.profile
    val m = Metric.Protein
    val tint = m.hue()
    val meals = b.dayRows.filter { it.kind == Kind.Meal }.sortedBy { it.started }
    val flex = b.date in p.flexDays
    val amount = meals.coachBalance(p, m, flex)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Txt("${amount.amount} g", coachSize(34), tint, bold, Modifier.widthIn(max = windowDp.width*.43f), fit = true)
        Txt("of protein ${amount.suffix}", coachSize(24), ink, semi, Modifier.weight(1f), fit = true)
    }
    val mealCount = when (meals.size) {
        1 -> "one meal"
        2 -> "two meals"
        else -> "${meals.size} meals"
    }
    Explanation(when {
        meals.isEmpty() -> "No meals logged for this day."
        meals.any { !it.has(m) } -> "Some meals are missing protein amounts."
        else -> "You’ve logged ${p.show(m, meals.value(m))} g across $mealCount."
    })
    AnswerPanel(tint) {
        AnswerRow("Protein", p.coachTotal(meals, m, flex), tint, R.drawable.coach_sprout)
        if (!flex && p.goal(m) > 0) {
            Spacer(Modifier.height(11.dp))
            Meter(goalFraction(meals.value(m), p.goal(m)), tint)
        }
        meals.forEachIndexed { i, row ->
            if (i == 0) Spacer(Modifier.height(19.dp))
            else HorizontalDivider(Modifier.padding(start = 60.dp, top = 10.dp, bottom = 10.dp), color = ink.copy(alpha = .11f))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                MealImage(row, 48)
                Column(Modifier.weight(1f)) {
                    Txt(row.label, coachSize(16), ink, semi)
                    Txt(listOf(row.group, row.time()).filter { it.isNotBlank() }.joinToString("  ·  "), coachSize(13), muted)
                }
                Txt(if (row.has(m)) "${p.show(m, row.nutrient(m))} g" else "—", coachSize(17), ink, semi)
            }
        }
    }
}

@Composable
private fun HydrationAnswer() {
    val b = journal
    val p = b.profile
    val m = Metric.Water
    val total = b.dayRows.value(m)
    val goal = p.goal(m)
    val glasses = p.glassProgress(total)
    val reached = goal > 0 && goalFraction(total, goal) >= 1f
    val tint = waterBlue
    val title = when {
        goal <= 0 -> "Water logged"
        reached -> "Goal reached"
        glasses.remaining == 2 -> "Two glasses to go"
        glasses.remaining == 1 -> "One glass to go"
        glasses.remaining in 3..16 -> "${glasses.remaining} glasses to go"
        else -> p.waterRemaining(total, goal)
    }
    Txt(title, coachSize(29), ink, bold)
    Explanation(when {
        goal <= 0 -> "Set a daily goal in Water to see your progress."
        reached -> "You’ve logged ${p.waterTotal(total)} of your ${p.waterTotal(goal)} goal."
        glasses.remaining in 1..16 -> "That’s ${p.waterServing(goal-total)} to reach your ${p.waterTotal(goal)} goal."
        else -> "Your daily goal is ${p.waterTotal(goal)}."
    })
    AnswerPanel(tint) {
        val useLiters = !p.ounces && goal >= 1000
        val ratio = if (goal > 0) p.waterQuantity(total, useLiters) + " / " + p.waterTotal(goal) else p.waterTotal(total)
        Row(Modifier.clickable { b.open(Panel.Water) }) {
            AnswerRow("Water", ratio, tint, R.drawable.coach_droplet)
        }
        Spacer(Modifier.height(19.dp))
        if (glasses.count > 1) CoachGlasses(glasses.count, goalFraction(total, goal))
        else if (goal > 0) Meter(goalFraction(total, goal), tint)
        Spacer(Modifier.height(10.dp))
        val caption = if (glasses.count > 1 && glasses.filled != null) "${glasses.filled} of ${glasses.count} glasses"
            else p.waterTotal(total) + " logged"
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Txt(caption, coachSize(14), muted, FontWeight.Medium, Modifier.weight(1f), fit = true)
            if (b.showWaterNotice) {
                val notice = b.notice
                Txt("Undo", coachSize(15), accent, semi, Modifier.testTag("undoCoachWater").clickable {
                    if (b.notice === notice) { b.notice = null; notice?.undo?.invoke() }
                }.padding(horizontal = 10.dp, vertical = 5.dp))
            } else Txt(p.waterServing(p.quickGlass()) + " each", coachSize(14), muted)
        }
        Spacer(Modifier.height(15.dp))
        val color = if (dark) Color(0xFF04243F) else Color.White
        Row(Modifier.fillMaxWidth().clip(CircleShape)
            .background(if (dark) waterAction else SolidColor(tint))
            .testTag("logCoachWater").clickable(role = Role.Button) {
                if (reached) b.open(Panel.Water) else b.changeWater(p.quickGlass())
            }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center) {
            Icon(painterResource(if (reached) R.drawable.coach_check else R.drawable.today_plus),
                null, Modifier.size(20.dp), tint = color)
            Spacer(Modifier.width(8.dp))
            Txt(if (reached) "View water log" else "Log ${p.waterServing(p.quickGlass())}", coachSize(16), color, semi)
        }
    }
}

@Composable
private fun DailyAnswer() {
    val b = journal
    val p = b.profile
    val meals = b.dayRows.filter { it.kind == Kind.Meal }
    val flex = b.date in p.flexDays
    val m = Metric.Energy
    val amount = meals.coachBalance(p, m, flex)
    Txt("${amount.amount} ${p.unit(m)} ${amount.suffix}", coachSize(30), ink, bold)
    Explanation(when {
        meals.isEmpty() -> "No meals logged for this day."
        meals.any { !it.has(m) } -> "Some meals are missing calories."
        else -> "You’ve logged " + p.coachTotal(meals, m, flex).replace(" / ", " of ") + "."
    })
    AnswerPanel(accent) {
        for (metric in listOf(m) + macros) {
            if (metric != m) Spacer(Modifier.height(if (windowDp.height < 815.dp) 11.dp else 15.dp))
            AnswerRow(metric.title, p.coachTotal(meals, metric, flex), metric.hue())
            if (!flex && p.goal(metric) > 0) {
                Spacer(Modifier.height(6.dp))
                Meter(goalFraction(meals.value(metric), p.goal(metric)), metric.hue())
            }
        }
    }
}

@Composable
private fun WeekAnswer() {
    val b = journal
    val p = b.profile
    val points = remember(b.entries, b.date) { b.entries.trend(b.date, 7, Metric.Energy) }
    val complete = points.completeValues()
    val max = points.maxOf { it.reading.value ?: 0.0 }.coerceAtLeast(1.0)
    val count = points.count { it.reading.value != null }
    Txt("Your last 7 days", coachSize(30), ink, bold)
    Explanation(when (count) {
        0 -> "No calories recorded in these seven days."
        7 -> "You logged meals every day this week."
        else -> "You logged calories on $count of the last 7 days."
    })
    AnswerPanel(accent) {
        val average = if (complete.isEmpty()) "—" else "Avg. ${p.show(Metric.Energy, complete.average())} ${p.unit(Metric.Energy)}"
        AnswerRow("Daily calories", average, accent)
        Spacer(Modifier.height(17.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            points.forEachIndexed { i, point ->
                val value = point.reading.value
                val tone = if (i == 6) accent else coachMix(accent, tile, .22f)
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.height(117.dp), contentAlignment = Alignment.BottomCenter) {
                        Box(Modifier.width(25.dp).fillMaxHeight(goalFraction(value ?: 0.0, max)).clip(RoundedCornerShape(9.dp))
                            .background(Brush.verticalGradient(listOf(tone, coachMix(tone, tile, .39f)))))
                    }
                    Spacer(Modifier.height(8.dp))
                    Txt(point.date.dayOfWeek.getDisplayName(TextStyle.NARROW, appLocale), coachSize(14), muted)
                }
            }
        }
        if (points.any { it.reading.partial }) Hint("The average excludes days with missing calories.")
    }
}

@Composable
private fun ChallengeAnswer() {
    val b = journal
    val p = b.profile
    val days = p.weekOf(b.today)
    val grouped = remember(b.entries) { b.entries.groupBy { it.day } }
    val done = days.filter { p.matches(grouped[it].orEmpty()) }
    val left = p.targetDays - done.size
    Txt("${done.size} of ${p.targetDays} days", coachSize(30), ink, bold)
    Explanation(when {
        left <= 0 -> "You’ve reached your weekly goal."
        left == 1 -> "You’re one day from your weekly goal."
        left == 2 -> "You’re two days from your weekly goal."
        else -> "You’re $left days from your weekly goal."
    })
    AnswerPanel(accent) {
        AnswerRow(p.challenge, "This week", accent)
        Spacer(Modifier.height(39.dp))
        Row(Modifier.fillMaxWidth()) {
            for (day in days) {
                val checked = day in done
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(35.dp).background(if (checked) accent else ink.copy(alpha = .075f), CircleShape),
                        contentAlignment = Alignment.Center) {
                        if (checked) Icon(painterResource(R.drawable.coach_check), "Completed", Modifier.size(20.dp),
                            tint = if (dark) Color.Black else Color.White)
                    }
                    Spacer(Modifier.height(10.dp))
                    Txt(day.dayOfWeek.getDisplayName(TextStyle.NARROW, appLocale), coachSize(14), muted)
                }
            }
        }
        Spacer(Modifier.height(29.dp))
    }
}

@Composable
private fun WorkoutAnswer() {
    val b = journal
    val last = b.entries.firstOrNull { it.kind == Kind.Workout }
    if (last == null) {
        Txt("No workouts yet", coachSize(28), ink, bold)
        Explanation("Pick a routine in Workouts to start your first session.")
        Link("Open Workouts") { b.select(4) }
        return
    }
    Txt(last.label, coachSize(29), ink, bold)
    val day = when (last.day) {
        b.today -> "today"
        b.today.minusDays(1) -> "yesterday"
        else -> "on " + last.day.format(shortDate)
    }
    Explanation("Your last workout was $day.")
    AnswerPanel(Metric.Fat.hue()) {
        AnswerRow(last.label, "${last.amount.pretty()} min", Metric.Fat.hue(), R.drawable.today_dumbbell)
        val sets = last.lifts.filter { it.done }.groupingBy { it.move }.eachCount()
        sets.forEach { (name, n) ->
            HorizontalDivider(Modifier.padding(vertical = 13.dp), color = ink.copy(alpha = .11f))
            AnswerRow(name, if (n == 1) "1 set" else "$n sets", ink)
        }
        if (sets.isEmpty()) Hint(last.trainingDetail())
    }
}
