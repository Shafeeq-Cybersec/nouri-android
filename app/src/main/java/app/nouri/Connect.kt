package app.nouri

import android.app.Application
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.metadata.Metadata
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

fun exerciseRecord(row: Entry, version: Long): ExerciseSessionRecord {
    require(row.kind == Kind.Workout && row.amount > 0 && !row.id.startsWith("session-"))
    val zone = ZoneId.systemDefault()
    val clock = Instant.ofEpochMilli(row.started).atZone(zone)
    val duration = Duration.ofSeconds((row.amount * 60).toLong().coerceAtLeast(1))
    val lookup = row.label.lowercase()
    val type =
        when {
            row.lifts.isNotEmpty() -> ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING
            "running" in lookup -> ExerciseSessionRecord.EXERCISE_TYPE_RUNNING
            "cycling" in lookup -> ExerciseSessionRecord.EXERCISE_TYPE_BIKING
            "walking" in lookup -> ExerciseSessionRecord.EXERCISE_TYPE_WALKING
            else -> ExerciseSessionRecord.EXERCISE_TYPE_OTHER_WORKOUT
        }
    val log = clock.with(row.day)
    val start =
        if (
            log.plus(duration).toInstant() > Instant.now() ||
                (row.lifts.isEmpty() && row.group != "timer")
        )
            log.minus(duration)
        else log
    val end = start.plus(duration)
    return ExerciseSessionRecord(
        startTime = start.toInstant(),
        startZoneOffset = start.offset,
        endTime = end.toInstant(),
        endZoneOffset = end.offset,
        exerciseType = type,
        title = row.label,
        metadata =
            Metadata.manualEntry(clientRecordId = "nouri-${row.id}", clientRecordVersion = version),
    )
}

private fun Journal.writeWorkout(row: Entry) {
    task("Saving workout") {
        val client = HealthConnectClient.getOrCreate(getApplication<Application>())
        client.insertRecords(listOf(exerciseRecord(row, System.currentTimeMillis())))
        done()
        message("Workout sent to Health Connect")
    }
}

@Composable
fun ConnectPanel() {
    val b = journal
    val ctx = LocalContext.current
    val available = remember {
        HealthConnectClient.getSdkStatus(ctx) == HealthConnectClient.SDK_AVAILABLE
    }
    var kind by rememberSaveable { mutableStateOf(Kind.Steps) }
    var days by rememberSaveable { mutableIntStateOf(1) }
    var date by rememberSaveable { mutableStateOf(b.date.toString()) }
    val end = runCatching { LocalDate.parse(date) }.getOrNull()
    var selection by rememberSaveable { mutableStateOf("") }
    val write = HealthPermission.getWritePermission(ExerciseSessionRecord::class)
    val request =
        rememberLauncherForActivityResult(
            PermissionController.createRequestPermissionResultContract()
        ) { granted ->
            val pending = b.entries.firstOrNull { it.id == selection && it.kind == Kind.Workout }
            when {
                selection.isNotEmpty() && write in granted && pending != null ->
                    b.writeWorkout(pending)
                selection.isEmpty() && permissionFor(kind) in granted && end != null ->
                    b.readHealth(kind, end, days)
                else -> b.message("Health Connect access was not granted.")
            }
        }
    SheetTop("Health Connect")
    Hint(
        "Choose a category to read. Review before saving to your local diary. Health entries are included in your backups. Manage permissions in Health Connect."
    )
    Link("Privacy policy") { b.open(Panel.Privacy) }
    if (!available) {
        Hint("Health Connect isn’t available on this device.")
        return
    }
    val stepsPermission =
        rememberLauncherForActivityResult(
            PermissionController.createRequestPermissionResultContract()
        ) { granted ->
            b.followSteps(permissionFor(Kind.Steps) in granted)
        }
    SwitchLine("Refresh steps when Nouri opens", b.automaticSteps) { on ->
        if (on) stepsPermission.launch(setOf(permissionFor(Kind.Steps))) else b.followSteps(false)
    }
    Hint("Today’s step count updates on your device. Manual entries count separately.")
    val options =
        mapOf(
            Kind.Steps to "Steps",
            Kind.Workout to "Workouts",
            Kind.Weight to "Weight",
            Kind.Meal to "Meals",
            Kind.Water to "Water",
        )
    Choices(options.values.toList(), options.getValue(kind)) { name ->
        kind = options.entries.first { it.value == name }.key
    }
    Field("Through (YYYY-MM-DD)", date) { date = it }
    Choices(
        listOf("1 day", "7 days", "14 days", "30 days"),
        if (days == 1) "1 day" else "$days days",
    ) {
        days = it.substringBefore(" ").toInt()
    }
    Action(
        "Preview import",
        Icons.Rounded.Download,
        Modifier.fillMaxWidth(),
        enabled = end != null && end <= b.today && b.busy.isEmpty(),
    ) {
        selection = ""
        request.launch(setOf(permissionFor(kind)))
    }
    Heading("Send a workout")
    Hint(
        "Only the chosen session’s title, activity type and times are shared. Check the date on Home first. Health Connect keeps a separate copy when you delete the local session."
    )
    val sessions =
        b.dayRows.filter {
            it.kind == Kind.Workout && !it.id.startsWith("session-") && it.amount > 0
        }
    if (sessions.isEmpty()) Hint("No local workouts on ${b.date.format(shortDate)}.")
    sessions.forEach { row ->
        Cell(
            Icons.Rounded.FitnessCenter,
            row.label,
            "${row.amount.pretty()} min · ${row.day.format(shortDate)}",
        ) {
            selection = row.id
        }
        if (selection == row.id) {
            val session = exerciseRecord(row, 1)
            val zone = ZoneId.systemDefault()
            Hint(
                "${session.startTime.atZone(zone).toLocalDateTime().withNano(0)} – ${session.endTime.atZone(zone).toLocalDateTime().withNano(0)}"
            )
            Action("Send this workout", Icons.Rounded.Upload, Modifier.fillMaxWidth(), false) {
                request.launch(setOf(write))
            }
        }
    }
}

@Composable
fun HealthReview() {
    val b = journal
    val all = b.healthBatch
    val origins = all.map { it.note.substringAfter(" · ").ifBlank { "Health Connect" } }.distinct()
    var selected by remember { mutableStateOf(origins.firstOrNull().orEmpty()) }
    val rows = all.filter { it.note.substringAfter(" · ").ifBlank { "Health Connect" } == selected }
    val existing = remember(b.entries) { b.entries.map { it.id }.toSet() }
    SheetTop("Review health import")
    if (origins.size > 1) Choices(origins, selected) { selected = it } else Hint(selected)
    Glass(Modifier.fillMaxWidth(), tint = accent) {
        Txt("${rows.size} entries", 24, ink, bold)
        Hint(
            "${rows.count {it.id in existing}} matching records will be updated. Manual logs stay separate and can overlap."
        )
    }
    rows.take(15).forEach { row ->
        val metric =
            when (row.kind) {
                Kind.Weight -> Metric.Weight
                Kind.Meal -> Metric.Energy
                Kind.Workout -> Metric.Training
                Kind.Water -> Metric.Water
                else -> Metric.Steps
            }
        val total = listOf(row).value(metric)
        Cell(
            Icons.Rounded.Favorite,
            row.label,
            "${row.day.format(shortDate)}  ·  ${b.profile.show(metric,total)} ${b.profile.unit(metric)}",
            readable(rose),
        )
    }
    if (rows.size > 15) Hint("And ${rows.size-15} more")
    Action(
        "Import selected source",
        Icons.Rounded.Check,
        Modifier.fillMaxWidth(),
        enabled = rows.isNotEmpty(),
    ) {
        b.applyHealth(rows)
    }
    Link("Cancel") {
        b.healthBatch = emptyList()
        b.done()
    }
}
