package app.nouri

import android.app.NotificationManager
import android.app.TimePickerDialog
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle

private val ReminderType.glyph get() = when (this) {
    ReminderType.Meal -> Icons.Rounded.Restaurant
    ReminderType.Water -> Icons.Rounded.WaterDrop
    ReminderType.Workout -> Icons.Rounded.FitnessCenter
    ReminderType.Diary -> Icons.Rounded.AutoAwesome
}

@Composable
internal fun ReminderSettings() {
    val b = journal
    val p = b.profile
    val ctx = LocalContext.current
    val clock24 = DateFormat.is24HourFormat(ctx)
    val locale = appLocale
    val formatter = DateTimeFormatter.ofPattern(if (clock24) "HH:mm" else "h:mm a", appLocale)
    fun format(at: Int) = LocalTime.of(at / 60, at % 60).format(formatter)
    fun pick(at: Int, change: (Int) -> Unit) {
        TimePickerDialog(ctx, { _, h, m -> change(h * 60 + m) }, at / 60, at % 60, clock24).show()
    }
    var slots by rememberSaveable { mutableStateOf(p.checks().associateWith(p::typeAt)) }
    var days by rememberSaveable { mutableStateOf(p.alertDays) }
    var quiet by rememberSaveable { mutableStateOf(p.quietStart >= 0 && p.quietEnd >= 0) }
    var start by rememberSaveable { mutableIntStateOf(p.quietStart.takeIf { it >= 0 } ?: 1320) }
    var end by rememberSaveable { mutableIntStateOf(p.quietEnd.takeIf { it >= 0 } ?: 420) }
    val draft = p.copy(reminder = -1, alerts = slots.keys.sorted(), alertDays = days.sorted(),
        reminderTypes = slots, quietStart = if (quiet) start else -1, quietEnd = if (quiet) end else -1)
    fun save(value: Profile) {
        b.configure(value)
        scheduleCheckIn(ctx, value, reset = true)
        b.done()
        b.message(if (value.alerts.isEmpty()) "Reminders off" else "Reminders saved")
    }
    fun enable() {
        val manager = ctx.getSystemService(NotificationManager::class.java)
        if (!manager.areNotificationsEnabled() ||
            manager.getNotificationChannel("diary")?.importance == NotificationManager.IMPORTANCE_NONE)
            b.message("Enable daily check-ins in Android notification settings.")
        else save(draft)
    }
    val grant = rememberLauncherForActivityResult(RequestPermission()) { enable() }
    SheetTop("Reminders")
    Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(planBlue.copy(.14f),
        readable(mint).copy(.07f))), RoundedCornerShape(23.dp)).padding(16.dp)) {
        Txt("Find your rhythm", 20, ink, bold)
        Spacer(Modifier.height(5.dp))
        Txt("Pick a habit and a time. Nouri skips completed check-ins and lets you snooze for 15 minutes.", 14, muted)
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            ReminderType.entries.forEach { type ->
                Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                    .background(tile.copy(.8f)).clickable(enabled = slots.size < 8) {
                        pick(type.suggested) { at ->
                            if (at in slots) b.message("Choose a different time for this reminder.")
                            else slots = slots + (at to type)
                        }
                    }.padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(type.glyph, null, Modifier.size(23.dp), tint = planBlue)
                    Spacer(Modifier.height(6.dp))
                    Txt(type.title, 12, ink, semi, Modifier.fillMaxWidth(), center = true, fit = true)
                }
            }
        }
    }
    if (slots.isNotEmpty()) {
        draft.alerts.forEach { at ->
            val type = slots.getValue(at)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable {
                    pick(at) { next ->
                        if (next != at && next in slots) b.message("That time is already taken.")
                        else slots = (slots - at) + (next to type)
                    }
                }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Glyph(type.glyph, if (draft.quiet(at)) muted else planBlue, 36)
                    Txt(type.title, 16, ink, semi, Modifier.weight(1f).padding(start = 10.dp))
                    Txt(format(at), 16, if (draft.quiet(at)) readable(rose) else ink, semi)
                }
                IconButton({ slots = slots - at }) {
                    Icon(Icons.Rounded.RemoveCircleOutline, "Remove ${type.title} at ${format(at)}", tint = muted)
                }
            }
        }
        if (Build.VERSION.SDK_INT >= 31) {
            var precise by remember { mutableStateOf(ctx.preciseReminders()) }
            LifecycleResumeEffect(ctx) {
                precise = ctx.preciseReminders()
                onPauseOrDispose {}
            }
            Cell(Icons.Rounded.Alarm, if (precise) "Precise timing on" else "Enable precise timing",
                if (precise) "Reminders and snoozes use Alarms & reminders access."
                else "Android may group reminders and deliver them late. Allow Alarms & reminders for closer timing.",
                planBlue) {
                val access = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                    "package:${ctx.packageName}".toUri())
                runCatching { ctx.startActivity(access) }.onFailure {
                    b.message("Open Special app access in Android settings and choose Alarms & reminders.")
                }
            }
        }
    }
    Heading("Repeat")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        val week = DayOfWeek.entries.sortedBy { if (p.sunday) it.value % 7 else it.value }
        week.forEach { day ->
            val selected = day.value in days
            Box(Modifier.weight(1f).height(48.dp).semantics {
                contentDescription = day.getDisplayName(TextStyle.FULL, locale)
                this.selected = selected
            }.clip(CircleShape).clickable {
                days = if (selected) days - day.value else days + day.value
            }, contentAlignment = Alignment.Center) {
                Box(Modifier.size(39.dp).clip(CircleShape).background(if (selected) planBlue.copy(.18f)
                    else muted.copy(.08f)), contentAlignment = Alignment.Center) {
                    Txt(day.getDisplayName(TextStyle.SHORT, appLocale).take(2), 14,
                        if (selected) planBlue else muted, semi)
                }
            }
        }
    }
    SwitchLine("Quiet hours", quiet) { quiet = it }
    if (quiet) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Action("From ${format(start)}", Modifier.weight(1f), false) { pick(start) { start = it } }
        Action("Until ${format(end)}", Modifier.weight(1f), false) { pick(end) { end = it } }
    }
    val issue = when {
        days.isEmpty() -> "Select at least one day."
        quiet && start == end -> "Choose different start and end times."
        slots.keys.any { draft.quiet(it) } -> "Move the highlighted times outside quiet hours."
        else -> null
    }
    if (issue != null) Txt(issue, 14, readable(rose))
    Action("Save reminders", Icons.Rounded.Check, Modifier.fillMaxWidth(),
        enabled = issue == null && slots.isNotEmpty()) {
        if (Build.VERSION.SDK_INT >= 33) grant.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        else enable()
    }
    if (p.checks().isNotEmpty()) Link("Turn off reminders") {
        save(p.copy(reminder = -1, alerts = emptyList(), reminderTypes = emptyMap()))
    }
    Hint("Choose up to eight times. Battery restrictions can still affect delivery.")
}
