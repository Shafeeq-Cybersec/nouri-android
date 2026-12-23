package app.nouri

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.automirrored.rounded.DirectionsBike
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.shape.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay

data class Movement(val title: String, val area: String, val gear: String)

private val directory = buildList {
    fun group(area: String, gear: String, vararg names: String) {
        names.forEach { add(Movement(it, area, gear)) }
    }
    group(
        "Chest",
        "Bodyweight",
        "Push-up",
        "Incline push-up",
        "Diamond push-up",
        "Decline push-up",
        "Chest dip",
    )
    group(
        "Chest",
        "Dumbbells",
        "Dumbbell press",
        "Incline dumbbell press",
        "Dumbbell fly",
        "Floor press",
    )
    group("Chest", "Barbell", "Bench press", "Incline bench press", "Close grip bench press")
    group("Back", "Bodyweight", "Pull-up", "Chin-up", "Inverted row", "Back extension", "Superman")
    group("Back", "Machine", "Lat pulldown", "Seated cable row", "Assisted pull-up", "Reverse fly")
    group(
        "Back",
        "Dumbbells",
        "Single arm row",
        "Chest supported row",
        "Dumbbell pullover",
        "Renegade row",
    )
    group("Back", "Barbell", "Bent over row", "Deadlift", "Pendlay row")
    group(
        "Arms",
        "Dumbbells",
        "Hammer curl",
        "Alternating cross body hammer curl",
        "Biceps curl",
        "Concentration curl",
        "Triceps kickback",
        "Overhead triceps extension",
    )
    group("Arms", "Barbell", "Preacher curl", "Barbell curl", "Skull crusher", "Wrist curl")
    group("Arms", "Cable", "Triceps pushdown", "Cable curl", "Rope hammer curl")
    group(
        "Shoulders",
        "Dumbbells",
        "Lateral raise",
        "Arnold press",
        "Seated shoulder press",
        "Front raise",
        "Shrug",
    )
    group("Shoulders", "Barbell", "Overhead press", "Push press", "Upright row")
    group("Shoulders", "Cable", "Face pull", "Cable lateral raise")
    group(
        "Legs",
        "Bodyweight",
        "Squat",
        "Split squat",
        "Walking lunge",
        "Calf raise",
        "Step-up",
        "Glute bridge",
        "Wall sit",
        "Reverse lunge",
    )
    group(
        "Legs",
        "Dumbbells",
        "Goblet squat",
        "Bulgarian split squat",
        "Dumbbell lunge",
        "Single leg Romanian deadlift",
    )
    group(
        "Legs",
        "Machine",
        "Leg press",
        "Leg curl",
        "Leg extension",
        "Hip abduction",
        "Hack squat",
    )
    group(
        "Legs",
        "Barbell",
        "Back squat",
        "Front squat",
        "Romanian deadlift",
        "Hip thrust",
        "Sumo deadlift",
    )
    group(
        "Core",
        "Bodyweight",
        "Plank",
        "Side plank",
        "Sit-up",
        "Crunch",
        "Dead bug",
        "Bird dog",
        "Bicycle crunch",
        "Hanging knee raise",
        "Leg raise",
        "Mountain climber",
    )
    group(
        "Cardio",
        "Bodyweight",
        "Running",
        "Walking",
        "Swimming",
        "Burpees",
        "Jumping jacks",
        "High knees",
        "Hiking",
        "Dancing",
    )
    group("Cardio", "Machine", "Cycling", "Rowing", "Elliptical", "Stair climber", "Treadmill")
    group(
        "Full body",
        "Kettlebell",
        "Kettlebell swing",
        "Clean and press",
        "Turkish get-up",
        "Farmer carry",
    )
}
private val examplePlans =
    mapOf(
        "Full body" to listOf("Goblet squat", "Push-up", "Single arm row", "Plank"),
        "Upper body" to listOf("Bench press", "Lat pulldown", "Overhead press", "Hammer curl"),
        "Legs & glutes" to
            listOf("Back squat", "Romanian deadlift", "Walking lunge", "Glute bridge"),
        "No equipment" to listOf("Squat", "Push-up", "Reverse lunge", "Dead bug"),
    )

fun Journal.movements() =
    (entries.filter { it.kind == Kind.Exercise }.map { Movement(it.label, it.group, it.note) } +
            directory +
            additionalMoves)
        .distinctBy { it.title.lowercase() }

fun Journal.startTraining(title: String = "Workout", lifts: List<Lift> = emptyList()) {
    if (active == null) {
        val session =
            Entry(Kind.Training, today, title, lifts = lifts.map { it.copy(done = false) })
        commit(listOf(session))
    }
    select(4)
}

private fun Journal.addMove(title: String) {
    if (active == null) startTraining()
    val session = active ?: return
    val index = session.lifts.count { it.move == title }
    val last = entries.previousSets(title, session).getOrNull(index)
    commit(listOf(session.copy(lifts = session.lifts + (last?.copy(done = false) ?: Lift(title)))))
    done()
    message("Added $title")
}

private fun Entry.planSummary(): String {
    val n = lifts.distinctBy { it.move }.size
    val exercises = if (n == 1) "1 exercise" else "$n exercises"
    val duration = when {
        amount > 0 -> "${amount.pretty()} min"
        lifts.size == 1 -> "1 set"
        else -> "${lifts.size} sets"
    }
    return "$exercises  ·  $duration"
}

@Composable
fun Workouts() {
    val b = journal
    val active = b.active
    if (active != null) {
        TrainingSession(active)
        return
    }
    val history = b.entries.filter { it.kind == Kind.Workout }
    val dayTotal = b.dayRows.value(Metric.Training)
    val schedule = b.entries.filter { it.trainingDays().isNotEmpty() }
    val week = (0L..7L).flatMap { offset ->
        val day = b.today.plusDays(offset)
        schedule.filter { day.dayOfWeek.value in it.trainingDays() }.map { day to it }
    }
    val todays = week.firstOrNull { (day, plan) ->
        day == b.today && history.none { it.day == day && it.label == plan.label }
    }?.second
    Page(copyText(R.string.n_workouts), trailing = { CalendarButton() }) {
        Box(Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(30.dp))) {
            Image(painterResource(R.drawable.training_hero), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
            Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(
                Color.Black.copy(alpha = .12f), Color(0xDD101016), Color(0xFF101016)))).padding(18.dp)) {
                Row(Modifier.background(Color(0xC91A1921), CircleShape).padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.n_calendar_outline), null, Modifier.size(16.dp), tint = Color.White)
                    Spacer(Modifier.width(6.dp))
                    Txt(copyText(R.string.n_today), 14, Color.White, semi)
                }
                Spacer(Modifier.height(if (windowDp.height > 810.dp) 109.dp else 55.dp))
                Txt(todays?.label ?: "Strength", 34, Color.White, bold)
                val subtitle = if (todays == null) "Start an empty session"
                    else todays.planSummary()
                Txt(subtitle, 17, Color(0xFFDEDEE6))
                Spacer(Modifier.height(36.dp))
                Action("Start workout", Icons.Rounded.PlayArrow, Modifier.fillMaxWidth().testTag("startWorkout")) {
                    b.startTraining(todays?.label ?: "Strength", todays?.lifts.orEmpty())
                }
            }
        }
        Heading("Up next", "View plan") { b.open(Panel.Split) }
        val upcoming = week.filter { (day, plan) ->
            day > b.today || (plan != todays && history.none { it.day == day && it.label == plan.label })
        }.take(2)
        Glass(Modifier.fillMaxWidth(), padding = 0) {
            if (upcoming.isEmpty()) {
                Box(Modifier.padding(12.dp)) {
                    Cell(Icons.Rounded.CalendarMonth, "Plan your week", "Schedule your next workout") { b.open(Panel.Split) }
                }
            }
            upcoming.forEachIndexed { i, (day, plan) ->
                if (i > 0) HorizontalDivider(Modifier.padding(start = 76.dp), color = ink.copy(alpha = .12f))
                Row(Modifier.fillMaxWidth().clickable { b.open(Panel.SetList, plan) }.padding(13.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                    Column(Modifier.background(ink.copy(alpha = .07f), RoundedCornerShape(15.dp))
                        .width(50.dp).padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Txt(day.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, appLocale).uppercase(),
                            11, accent, semi, center = true, fit = true)
                        Txt(day.dayOfMonth.toString(), 20, ink, bold)
                    }
                    Column(Modifier.weight(1f)) {
                        Txt(plan.label, 17, ink, semi)
                        Hint(plan.planSummary())
                    }
                    Icon(Icons.Rounded.ChevronRight, null, tint = muted)
                }
            }
        }
        Row(Modifier.fillMaxWidth().clickable { b.open(Panel.Library) }.heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            Icon(painterResource(R.drawable.n_barbell), null, Modifier.size(23.dp), tint = accent)
            Spacer(Modifier.width(8.dp))
            Txt(copyText(R.string.a_library), 16, accent, semi)
        }
        Heading(b.date.format(shortDate), "Change date") { b.open(Panel.Month) }
        Hint(if (dayTotal == 0.0) "No sessions logged on this day" else "${dayTotal.pretty()} min logged")
        Rule()
        val types = listOf("Strength", "Running", "Cycling", "Custom activity")
        val glyphs = listOf(Icons.Rounded.FitnessCenter, Icons.AutoMirrored.Rounded.DirectionsRun,
            Icons.AutoMirrored.Rounded.DirectionsBike, Icons.Rounded.Add)
        val hints = listOf("Start a session", "Time and distance", "Time and distance", "Any sport")
        val stack = LocalDensity.current.fontScale > 1.2f || windowDp.width < 355.dp
        types.indices.toList().chunked(if (stack) 1 else 2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                pair.forEach { i ->
                    Column(Modifier.weight(1f).testTag(if (i == 0) "emptyWorkout" else "sport$i")
                        .clickable {
                            if (i == 0) b.startTraining("Strength")
                            else b.open(Panel.Workout, text = if (i == 3) "" else types[i])
                        }.padding(vertical = 6.dp)) {
                        Icon(glyphs[i], null, tint = accent, modifier = Modifier.size(27.dp))
                        Spacer(Modifier.height(9.dp))
                        Txt(types[i], 18, ink, bold)
                        Hint(if (i == 0 && b.date != b.today) "Start today" else hints[i])
                    }
                }
            }
            Rule()
        }
        Action("Log completed activity", Icons.Rounded.Check, Modifier.fillMaxWidth()) {
            b.open(Panel.Workout)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Link(copyText(R.string.a_timer)) { b.open(Panel.Outdoor) }
        }
        ScheduledTraining()
        Heading("Recent sessions", "View all") { b.open(Panel.History, text = "Workout") }
        if (history.isEmpty()) Hint("Finished sessions appear here. Tap a session to edit it.")
        history.take(4).forEach { DiaryLine(it) }
        Cell(Icons.Rounded.Layers, copyText(R.string.a_routines)) { b.open(Panel.Routines) }
        Cell(Icons.Rounded.CalendarMonth, "Weekly plan") { b.open(Panel.Split) }
        val records = history.flatMap { it.lifts }.filter { it.done && it.kg > 0 }.groupBy { it.move }
        var expanded by rememberSaveable { mutableStateOf(false) }
        if (records.isNotEmpty()) {
            Heading("Heaviest sets", if (expanded) "Hide" else "Show") { expanded = !expanded }
            if (expanded) records.forEach { (name, sets) ->
                val best = sets.maxBy { it.kg }
                Txt(name, 16, ink, semi)
                Hint("${best.reps} reps · ${b.profile.show(Metric.Weight, best.kg)} ${b.profile.unit(Metric.Weight)}")
            }
        }
    }
}

@Composable
private fun TrainingSession(session: Entry) {
    val b = journal
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            now = System.currentTimeMillis()
        }
    }
    val duration = (now - session.started) / 1000
    val history = remember(b.entries, session.id) { b.entries.filter { it.kind == Kind.Workout } }
    val completed = session.lifts.count { it.done }
    var revision by remember { mutableIntStateOf(0) }
    val remaining = (b.restUntil - now) / 1000
    val m = Metric.Weight
    val factor = b.profile.factor(m)
    fun update(sets: List<Lift>) {
        if (session.lifts.map { it.move } != sets.map { it.move }) revision++
        b.commit(listOf(session.copy(lifts = sets)))
    }
    fun replace(i: Int, set: Lift) = update(session.lifts.toMutableList().apply { this[i] = set })
    Column(
        Modifier.fillMaxSize().padding(horizontal = 15.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Txt(session.label, 23, ink, bold)
                Txt(clockText(duration), 19, accent, semi)
            }
            Link("Discard", readable(rose)) { b.open(Panel.Confirm, session) }
            Link("Finish") { b.open(Panel.Workout, session) }
        }
        Txt("$completed of ${session.lifts.size} sets complete", 15, muted, semi)
        if (remaining > 0)
            Glass(Modifier.fillMaxWidth(), padding = 11, tint = accent) {
                Heading("Rest  ${clockText(remaining)}", "Skip") { b.restUntil = 0 }
                Meter(goalFraction(remaining.toDouble(), b.profile.rest.toDouble()))
            }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (session.lifts.isEmpty())
                item {
                    Glass(Modifier.fillMaxWidth()) {
                        Txt("Ready when you are", 20, ink, bold)
                        Hint("Add an exercise, record your sets or finish to save a timed session.")
                    }
                }
            session.lifts.forEachIndexed { index, set ->
                item(key = "$revision-$index-${set.move}") {
                    val ordinal = session.lifts.take(index).count { it.move == set.move }
                    val previous = remember(history, set.move, ordinal) {
                        history.previousSets(set.move, session).getOrNull(ordinal)
                    }
                    val unit = b.profile.unit(m)
                    val prior = previous?.let {
                        "${b.profile.show(m, it.kg)} $unit × ${it.reps}" + if (it.seconds > 0) " · ${it.seconds}s" else ""
                    } ?: "—"
                    Column {
                        Rule()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Txt(set.move, 18, ink, bold, Modifier.weight(1f))
                            IconButton({
                                val removed = session
                                update(session.lifts.toMutableList().apply { removeAt(index) })
                                b.message("Set removed") { b.commit(listOf(removed)) }
                            }) { Icon(Icons.Rounded.Close, "Remove set", tint = muted) }
                        }
                        Txt("Set ${ordinal + 1} · " + if (set.done) "Complete" else "In progress",
                            14, if (set.done) accent else muted, semi)
                        var reps by remember { mutableStateOf(set.reps.takeIf { it > 0 }?.toString().orEmpty()) }
                        var weight by remember(b.profile.pounds) {
                            mutableStateOf(if (set.kg > 0) (set.kg * factor).pretty() else "")
                        }
                        val compact = LocalDensity.current.fontScale > 1.15f || windowDp.width < 365.dp
                        if (compact) Hint("Previous · $prior")
                        Row(Modifier.fillMaxWidth().padding(top = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                            if (!compact) Column(Modifier.weight(1.32f)) {
                                Hint("Previous")
                                Txt(prior, 15, ink, semi)
                            }
                            Field(unit, weight, true, Modifier.weight(1f)) {
                                if (it.isEmpty() || it.validAmount() != null) {
                                    weight = it
                                    replace(index, set.copy(kg = it.amount() / factor))
                                }
                            }
                            Field("Reps", reps, true, Modifier.weight(1f)) {
                                if (it.all(Char::isDigit)) {
                                    reps = it
                                    replace(index, set.copy(reps = it.toIntOrNull() ?: 0,
                                        done = set.done && (it.amount() > 0 || set.seconds > 0)))
                                }
                            }
                            val valid = set.reps > 0 || set.seconds > 0
                            IconToggleButton(checked = set.done, onCheckedChange = { checked ->
                                if (checked && !valid) b.message("Enter reps or duration first")
                                else {
                                    b.restUntil = if (checked) System.currentTimeMillis() + b.profile.rest * 1000L else 0L
                                    replace(index, set.copy(done = checked))
                                }
                            }, modifier = Modifier.semantics {
                                stateDescription = if (set.done) "Complete" else "Incomplete"
                            }) {
                                Icon(if (set.done) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                    if (set.done) "Reopen set" else "Complete set",
                                    Modifier.size(32.dp), tint = if (set.done) accent else muted)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                            Link("+ Set") {
                                update(
                                    session.lifts.toMutableList().apply {
                                        add(index + 1, set.copy(done = false))
                                    }
                                )
                            }
                            if (index > 0)
                                Link("Move up") {
                                    update(
                                        session.lifts.toMutableList().apply {
                                            revision++
                                        add(index - 1, removeAt(index))
                                        }
                                    )
                                }
                        }
                        EffortLine(set) { replace(index, it.copy(done = it.done && (it.reps > 0 || it.seconds > 0))) }
                    }
                }
            }
        }
        Action("Add exercise", Icons.Rounded.Add, Modifier.fillMaxWidth()) { b.open(Panel.Library) }
    }
}

@Composable
fun WorkoutPanel(route: Route) {
    val b = journal
    val row = route.entry
    when (route.panel) {
        Panel.Library -> {
            SheetTop(copyText(R.string.a_library))
            var query by rememberSaveable { mutableStateOf("") }
            var part by rememberSaveable { mutableStateOf("All") }
            val moves = remember(b.entries) { b.movements() }
            var gear by rememberSaveable { mutableStateOf("All equipment") }
            var limit by rememberSaveable(query, part, gear) { mutableIntStateOf(30) }
            Field("Find an exercise", query) { query = it }
            Choices(listOf("All") + moves.map { it.area }.distinct(), part) { part = it }
            Choices(listOf("All equipment") + moves.map { it.gear }.distinct(), gear) { gear = it }
            val filtered =
                moves.filter {
                    (gear == "All equipment" || gear == it.gear) &&
                        (part == "All" || part == it.area) &&
                        "${it.title} ${it.gear}".contains(query, true)
                }
            Hint("${filtered.size} exercises")
            if (query.isNotBlank() && moves.none { it.title.equals(query.trim(), true) })
                Action("Create “$query”", Icons.Rounded.Add, Modifier.fillMaxWidth()) {
                    val custom =
                        Entry(
                            Kind.Exercise,
                            label = query.trim(),
                            group = if (part == "All") "Custom" else part,
                            note = "Custom",
                        )
                    b.commit(listOf(custom))
                    b.open(Panel.Movement, custom)
                }
            filtered.take(limit).forEach { move ->
                Cell(Icons.Rounded.FitnessCenter, move.title, "${move.area}  ·  ${move.gear}") {
                    b.open(
                        Panel.Movement,
                        Entry(
                            Kind.Exercise,
                            label = move.title,
                            group = move.area,
                            note = move.gear,
                        ),
                    )
                }
            }
            if (filtered.size > limit) Link("Show more exercises") { limit += 30 }
        }
        Panel.Movement ->
            if (row != null) {
                SheetTop(row.label)
                val custom =
                    b.entries.firstOrNull { it.kind == Kind.Exercise && it.label == row.label }
                if (custom != null) MovementSettings(custom)
                else Hint("${row.group}  ·  ${row.note}")
                Action(
                    if (b.active == null) "Start with this exercise" else "Add to workout",
                    Icons.Rounded.Add,
                    Modifier.fillMaxWidth(),
                ) {
                    b.addMove(row.label)
                }
                MovementStudy(row.label)
                Heading("Exercise history")
                val history =
                    b.entries.filter {
                        it.kind == Kind.Workout && it.lifts.any { l -> l.move == row.label }
                    }
                if (history.isEmpty()) Hint("Your first recorded set will appear here.")
                history.forEach { session ->
                    Cell(
                        Icons.Rounded.History,
                        session.day.format(shortDate),
                        session.lifts
                            .filter { it.move == row.label }
                            .joinToString("\n") { "${it.reps} reps · ${it.kg.pretty()} kg" },
                    )
                }
            }
        Panel.Routines -> {
            SheetTop(copyText(R.string.a_routines))
            Action("New routine", Icons.Rounded.Add, Modifier.fillMaxWidth()) { b.open(Panel.Plan) }
            val mine = b.entries.filter { it.kind == Kind.Routine }
            if (mine.isNotEmpty()) Heading("My routines")
            mine.forEach {
                Cell(
                    Icons.Rounded.Layers,
                    it.label,
                    listOf("${it.lifts.size} sets", it.scheduleLabel())
                        .filter(String::isNotBlank)
                        .joinToString("  ·  "),
                ) {
                    b.open(Panel.SetList, it)
                }
            }
            Heading("Starter plans")
            Hint("Any session can become a routine when you finish it.")
            examplePlans.forEach { (name, list) ->
                Cell(Icons.Rounded.PlayCircle, name, list.joinToString("  ·  "), readable(mint)) {
                    b.startTraining(name, list.map { Lift(it) })
                }
            }
        }
        Panel.SetList ->
            if (row != null) {
                SheetTop(row.label)
                if (row.kind == Kind.Workout)
                    Hint("${row.day.format(shortDate)}  ·  ${row.amount.pretty()} min")
                if (row.trainingDays().isNotEmpty()) Hint(row.scheduleLabel())
                Link(if (row.kind == Kind.Workout) "Edit session" else "Edit routine") {
                    b.open(Panel.Plan, row)
                }
                row.lifts.forEach {
                    Cell(
                        Icons.Rounded.FitnessCenter,
                        it.move,
                        "${it.reps} reps · ${b.profile.show(Metric.Weight,it.kg)} ${b.profile.unit(Metric.Weight)}" +
                            it.more(),
                    )
                }
                if (row.note.isNotBlank()) Hint(row.note)
                Action(
                    copyText(R.string.a_start_workout),
                    Icons.Rounded.PlayArrow,
                    Modifier.fillMaxWidth(),
                    enabled = b.active == null,
                ) {
                    b.startTraining(row.label, row.lifts)
                }
                if (row.kind == Kind.Workout)
                    Link("Save as routine") {
                        b.save(row.fresh(b.today, Kind.Routine), "Routine saved")
                    }
                Link("Remove", readable(rose)) { b.open(Panel.Confirm, row) }
            }
        else -> {
            val editing = row?.kind == Kind.Workout
            val finishing = row?.kind == Kind.Training
            val date = row?.day ?: b.date
            val elapsed = when {
                finishing -> ((System.currentTimeMillis() - requireNotNull(row).started) / 60000).coerceAtLeast(1).toString()
                editing -> requireNotNull(row).amount.inputText()
                else -> ""
            }
            val timed = row?.group == "timer" && row.note.matches(Regex("""[0-9.,]+ km · [0-9:]+ / km"""))
            val km = row?.distanceKm?.inputText() ?: if (timed) row.note.substringBefore(' ') else ""
            var name by rememberSaveable { mutableStateOf(row?.label ?: route.text) }
            var minutes by rememberSaveable { mutableStateOf(elapsed) }
            var distance by rememberSaveable { mutableStateOf(km) }
            var note by rememberSaveable { mutableStateOf(if (timed) "" else row?.note.orEmpty()) }
            var routine by rememberSaveable { mutableStateOf(false) }
            var skip by rememberSaveable { mutableStateOf(false) }
            SheetTop(if (editing) "Edit session" else if (finishing) "Finish workout" else "Log activity")
            Hint(date.format(shortDate))
            if (row == null && route.text.isBlank())
                Choices(listOf("Walking", "Running", "Cycling", "Swimming", "Strength", "Other"), name) {
                    name = if (it == "Other") "" else it
                }
            Field("Activity name", name) { name = it }
            Field("Minutes", minutes, true) { minutes = it }
            val length = if (editing && minutes == elapsed) requireNotNull(row).amount else minutes.amount()
            val validTime = length > 0.0 && (length <= 1440 || editing && minutes == elapsed)
            if (!validTime) Hint("Enter a duration greater than 0 and up to 1,440 minutes.")
            if (!finishing) {
                Field("Distance in km (optional)", distance, true) { distance = it }
                if (distance.isNotBlank() && distance.amount() <= 0) Hint("Enter a positive distance or leave it blank.")
                if (validTime && distance.amount() > 0)
                    Txt(sportRate(name.trim(), length, distance.amount()), 20, accent, semi)
            }
            Field("Notes", note, lines = 2) { note = it }
            val sets = row?.lifts.orEmpty()
            if (sets.isNotEmpty()) {
                Hint(
                    "${sets.count{it.done}} of ${sets.size} sets checked. Only checked sets are logged."
                )
                if (sets.any { !it.done }) {
                    SwitchLine("Skip unfinished sets", skip) { skip = it }
                    Link("Return to sets") { b.done() }
                }
                SwitchLine("Save all sets as a routine", routine) { routine = it }
            }
            Action(
                if (editing) "Save changes" else "Save workout",
                Icons.Rounded.Check,
                Modifier.fillMaxWidth(),
                enabled = name.isNotBlank() && validTime && (distance.isBlank() || distance.amount() > 0)
                    && (sets.all { it.done } || skip),
            ) {
                val entry =
                    (row ?: Entry(Kind.Workout, b.date)).copy(
                        kind = Kind.Workout,
                        label = name.trim(),
                        amount = length,
                        distanceKm = distance.amount().takeIf { it > 0 },
                        note = note,
                        lifts = sets.filter { it.done },
                    )
                val change = mutableListOf(entry)
                if (routine) change.add(entry.fresh(b.today, Kind.Routine).copy(lifts = sets))
                b.commit(change)
                if (finishing) b.restUntil = 0
                b.done()
                b.message(if (editing) "Session updated" else "Workout saved") {
                    b.commit(listOfNotNull(row), change)
                    if (finishing) b.select(4)
                }
            }
            if (editing) Link("Remove session", readable(rose)) { b.open(Panel.Confirm, row) }
        }
    }
}

@Composable
private fun MovementSettings(entry: Entry) {
    val b = journal
    var edit by rememberSaveable(entry.id) { mutableStateOf(false) }
    var area by rememberSaveable(entry.id) { mutableStateOf(entry.group) }
    var gear by rememberSaveable(entry.id) { mutableStateOf(entry.note) }
    Hint("${entry.group}  ·  ${entry.note}")
    val tools = LocalTools.current
    var zoom by rememberSaveable(entry.photo) { mutableStateOf(false) }
    if (entry.photo.isNotBlank()) {
        Box(Modifier.fillMaxWidth().clickable { zoom = true }) { Thumbnail(entry, 169) }
        if (zoom) PhotoViewer(entry) { zoom = false }
    }
    if (!edit) {
        Link("Edit exercise") { edit = true }
        Link(if (entry.photo.isBlank()) "Add reference photo" else "Change reference photo") {
            tools.reference(entry)
        }
    } else {
        Field("Body area", area) { area = it }
        Field("Equipment", gear) { gear = it }
        Action(
            "Save exercise",
            Icons.Rounded.Check,
            Modifier.fillMaxWidth(),
            enabled = area.isNotBlank() && gear.isNotBlank(),
        ) {
            b.save(entry.copy(group = area.trim(), note = gear.trim()), "Exercise updated")
        }
        if (entry.photo.isNotBlank())
            Link("Remove photo", readable(rose)) {
                b.save(entry.copy(photo = ""), "Reference removed")
            }
        Hint("Removing the exercise keeps your saved workouts and routines.")
        Link("Remove exercise", readable(rose)) { b.open(Panel.Confirm, entry) }
    }
}
