package app.nouri

import androidx.core.content.edit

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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay

fun Lift.more() =
    (if (seconds > 0) " · ${clockText(seconds.toLong())}" else "") +
        (if (effort > 0) " · RPE $effort" else "")

@Composable
fun EffortLine(lift: Lift, change: (Lift) -> Unit) {
    var expanding by rememberSaveable { mutableStateOf(false) }
    Link(if (expanding) "Hide details" else "Time & effort" + lift.more()) {
        expanding = !expanding
    }
    if (expanding) {
        var value by
            remember(lift.seconds) {
                mutableStateOf(lift.seconds.takeIf { it > 0 }?.toString().orEmpty())
            }
        Field("Duration (seconds)", value, true) {
            if (it.isEmpty() || it.toIntOrNull() in 0..86400) {
                value = it
                change(lift.copy(seconds = it.toIntOrNull() ?: 0))
            }
        }
        Hint("Rate of perceived exertion")
        Choices(
            (0..10).map { if (it == 0) "No rating" else "RPE $it" },
            if (lift.effort == 0) "No rating" else "RPE ${lift.effort}",
        ) {
            change(lift.copy(effort = it.substringAfterLast(' ').toIntOrNull() ?: 0))
        }
    }
}

@Composable
fun PlanEditor(row: Entry?) {
    val b = journal
    val p = b.profile
    val weight = Metric.Weight
    val workout = row?.kind == Kind.Workout
    var name by rememberSaveable { mutableStateOf(row?.label.orEmpty()) }
    var minutes by rememberSaveable { mutableStateOf(row?.amount?.takeIf { it > 0 }?.pretty().orEmpty()) }
    var note by rememberSaveable { mutableStateOf(row?.note.orEmpty()) }
    var lifts by remember { mutableStateOf(row?.lifts.orEmpty()) }
    var query by rememberSaveable { mutableStateOf("") }
    val matches =
        remember(query, b.entries) {
            b.movements().filter { it.title.contains(query, true) }.take(5)
        }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    SheetTop(
        if (workout) "Edit session" else if (row == null) "Build a routine" else "Edit routine"
    )
    Field(if (workout) "Activity" else "Routine name", name) { name = it }
    Field(if (workout) "Minutes" else "Planned minutes (optional)", minutes, true) { minutes = it }
    Field("Notes", note, lines = 2) { note = it }
    var days by rememberSaveable { mutableStateOf(row?.trainingDays().orEmpty()) }
    if (!workout) {
        Heading("Repeat weekly")
        WeekPicker(days) { days = it }
        if (days.isEmpty()) Hint("No fixed days. Start this routine whenever you like.")
    }
    ImportSets { lifts = lifts + it }
    Heading("Sets · ${lifts.size}")
    lifts.forEachIndexed { i, set ->
        key(i, set.move) {
            fun replace(value: Lift) {
                lifts = lifts.toMutableList().apply { set(i, value) }
            }
            Glass(Modifier.fillMaxWidth(), padding = 12) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Txt("${i+1}. ${set.move}", 17, ink, semi, Modifier.weight(1f))
                    IconButton({ lifts = lifts.filterIndexed { k, _ -> k != i } }) {
                        Icon(
                            Icons.Rounded.RemoveCircleOutline,
                            "Remove set ${i+1}",
                            tint = readable(rose),
                        )
                    }
                }
                var reps by
                    remember(set.reps) {
                        mutableStateOf(set.reps.takeIf { it > 0 }?.toString().orEmpty())
                    }
                var load by remember {
                    mutableStateOf(if (set.kg > 0) (set.kg * p.factor(weight)).pretty() else "")
                }
                LaunchedEffect(set.kg) {
                    if (kotlin.math.abs(load.amount() / p.factor(weight) - set.kg) > .05)
                        load = (set.kg * p.factor(weight)).pretty()
                }
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Field("Reps", reps, true, Modifier.weight(1f)) {
                        if (it.all(Char::isDigit)) {
                            reps = it
                            replace(set.copy(reps = it.toIntOrNull() ?: 0))
                        }
                    }
                    Field(p.unit(weight), load, true, Modifier.weight(1f)) {
                        load = it
                        replace(set.copy(kg = it.amount() / p.factor(weight)))
                    }
                }
                EffortLine(set, ::replace)
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    Link("Duplicate") {
                        keyboard?.hide()
                        lifts = lifts.toMutableList().apply { add(i + 1, set) }
                    }
                    if (i > 0)
                        Link("Move up") {
                            lifts = lifts.toMutableList().apply { add(i - 1, removeAt(i)) }
                        }
                }
            }
        }
    }
    Field("Add exercise", query) { query = it }
    if (query.isNotBlank()) {
        val names = matches.map { it.title }.toMutableList()
        if (names.none { it.equals(query.trim(), true) }) names.add(query.trim())
        names.forEach { title ->
            Cell(Icons.Rounded.AddCircle, title) {
                lifts = lifts + Lift(title, done = workout)
                query = ""
            }
        }
    } else if (lifts.isEmpty() && !workout)
        Hint("Search for a movement or type your own exercise name.")
    Action(
        if (workout) "Save session" else "Save routine",
        Icons.Rounded.Check,
        Modifier.fillMaxWidth(),
        enabled =
            name.isNotBlank() &&
                (if (workout) minutes.amount() in 0.1..1440.0
                else lifts.isNotEmpty() && (minutes.isBlank() || minutes.amount() in 0.1..1440.0)),
    ) {
        val base = row ?: Entry(Kind.Routine, b.today)
        b.save(
            base.copy(
                label = name.trim(),
                amount = if (minutes == base.amount.pretty()) base.amount else minutes.amount(),
                note = note,
                group =
                    if (workout || (days.isEmpty() && base.trainingDays().isEmpty())) base.group
                    else dayCode(days),
                lifts = lifts.map { it.copy(done = workout) },
            ),
            if (workout) "Session updated" else "Routine saved",
        )
    }
}

@Composable
fun ActivityTimer() {
    val ctx = LocalContext.current
    val b = journal
    val prefs = remember {
        ctx.getSharedPreferences("timed.session", android.content.Context.MODE_PRIVATE)
    }
    var title by remember { mutableStateOf(prefs.getString("name", "Running") ?: "Running") }
    var distance by remember { mutableStateOf(prefs.getString("km", "").orEmpty()) }
    var start by remember { mutableLongStateOf(prefs.getLong("start", 0)) }
    var since by remember { mutableLongStateOf(prefs.getLong("since", 0)) }
    var accumulated by remember { mutableLongStateOf(prefs.getLong("elapsed", 0)) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var confirm by remember { mutableStateOf(false) }
    fun store() {
        prefs.edit {
            putString("name", title)
            putString("km", distance)
            putLong("start", start)
            putLong("since", since)
            putLong("elapsed", accumulated)
        }
    }
    LaunchedEffect(since) {
        while (since > 0) {
            now = System.currentTimeMillis()
            delay(500)
        }
    }
    val running = since > 0
    val ms = accumulated + if (running) (now - since).coerceAtLeast(0L) else 0L
    SheetTop("Activity timer")
    Choices(listOf("Running", "Walking", "Cycling", "Hiking", "Swimming", "Rowing"), title) {
        title = it
        store()
    }
    Glass(Modifier.fillMaxWidth(), tint = readable(mint)) {
        Txt(clockText(ms / 1000), 44, ink, bold, Modifier.fillMaxWidth(), true, true)
        val pace =
            if (distance.amount() > 0) clockText((ms / 1000 / distance.amount()).toLong()) + " / km"
            else "Enter a distance to see pace"
        Txt(pace, 16, readable(mint), semi, Modifier.fillMaxWidth(), true)
    }
    Field("Distance in km (optional)", distance, true) {
        distance = it
        store()
    }
    DistanceControl(running) { meters ->
        distance = addMeters(distance, meters)
        store()
    }
    Action(
        if (running) "Pause" else if (start > 0) "Resume" else "Start timer",
        if (running) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
        Modifier.fillMaxWidth(),
    ) {
        now = System.currentTimeMillis()
        if (running) {
            accumulated += (now - since).coerceAtLeast(0)
            since = 0
        } else {
            since = now
            if (start == 0L) start = now
        }
        store()
    }
    if (start > 0) {
        if (distance.isNotBlank() && distance.amount() <= 0) Hint("Enter a positive distance or leave it blank.")
        Action("Finish activity", Icons.Rounded.Check, Modifier.fillMaxWidth(), false,
            ms >= 1000 && (distance.isBlank() || distance.amount() > 0)) {
            since = 0L
            val note =
                if (distance.amount() > 0)
                    "$distance km · ${clockText((ms/1000/distance.amount()).toLong())} / km"
                else ""
            b.save(
                Entry(
                    Kind.Workout,
                    dayAt(start),
                    title,
                    ms / 60000.0,
                    note = note,
                    started = start,
                    group = "timer",
                    distanceKm = distance.amount().takeIf { it > 0 },
                ),
                "Activity saved",
            )
            prefs.edit { clear() }
        }
        Link(if (confirm) "Confirm discard" else "Discard timer", readable(rose)) {
            if (confirm) {
                prefs.edit { clear() }
                b.done()
            } else confirm = true
        }
    }
}
