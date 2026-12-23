package app.nouri

import android.app.*
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import java.time.LocalDate
import java.time.ZonedDateTime

const val SHOW_WATER = "app.nouri.WATER"
const val SHOW_PROTEIN = "app.nouri.PROTEIN"
const val SHOW_VOICE = "app.nouri.VOICE"

private fun quickLog(context: Context, action: String = "app.nouri.ADD") =
    PendingIntent.getActivity(
        context,
        10,
        Intent(context, MainActivity::class.java)
            .setAction(action)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

fun widgetSummary(
    context: Context,
    kind: Class<out AppWidgetProvider>,
    p: Profile,
    data: List<Entry>,
): RemoteViews {
    val view = RemoteViews(context.packageName, R.layout.today)
    fun goalLine(m: Metric): String {
        val goal = p.goal(m)
        return p.show(m, data.value(m)) +
            (if (goal > 0) " / " + p.show(m, goal) else "") +
            " " +
            p.unit(m)
    }
    val name = context.getString(R.string.n_today)
    val (title, value, hint, action) =
        when (kind) {
            WaterTile::class.java ->
                WidgetText(
                    context.getString(R.string.n_water),
                    goalLine(Metric.Water),
                    "+ ${p.show(Metric.Water,p.quickGlass())} ${p.unit(Metric.Water)}",
                    SHOW_WATER,
                )
            ProteinTile::class.java ->
                WidgetText(
                    context.getString(R.string.n_protein),
                    goalLine(Metric.Protein),
                    context.getString(R.string.n_nutrition) + "  ›",
                    SHOW_PROTEIN,
                )
            VoiceTile::class.java ->
                WidgetText(
                    "Nouri",
                    context.getString(R.string.n_coach),
                    "Voice conversation  ›",
                    SHOW_VOICE,
                )
            else ->
                WidgetText(
                    name,
                    goalLine(Metric.Energy),
                    p.tiles.joinToString("   ") {
                        "${it.title} ${data.value(it).pretty()} ${it.unit}"
                    },
                    "app.nouri.ADD",
                )
        }
    view.setTextViewText(R.id.widget_title, if (title == "Nouri") title else "Nouri   ·   $title")
    view.setTextViewText(R.id.energy, value)
    view.setTextViewText(R.id.macros, hint)
    view.setOnClickPendingIntent(R.id.shell, quickLog(context, action))
    return view
}

private data class WidgetText(
    val title: String,
    val value: String,
    val hint: String,
    val action: String,
)

fun refreshWidget(context: Context) {
    val manager = AppWidgetManager.getInstance(context) ?: return
    val snapshot by lazy { Archive(context).read() }
    val today by lazy { snapshot.entries.filter { it.day == LocalDate.now() } }
    for (type in
        listOf(
            DailyTile::class.java,
            WaterTile::class.java,
            ProteinTile::class.java,
            VoiceTile::class.java,
        )) {
        val ids = manager.getAppWidgetIds(ComponentName(context, type))
        if (ids.isNotEmpty())
            manager.updateAppWidget(ids, widgetSummary(context, type, snapshot.profile, today))
    }
}

open class DailyTile : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, manager: AppWidgetManager, ids: IntArray) {
        refreshWidget(ctx)
    }
}

class WaterTile : DailyTile()

class ProteinTile : DailyTile()

class VoiceTile : DailyTile()

fun Profile.checks() =
    alerts.ifEmpty { if (reminder in 0..23) listOf(reminder * 60) else emptyList() }

fun nextAlert(p: Profile, now: ZonedDateTime): ZonedDateTime? {
    for (i in 0L..7L) {
        val day = now.toLocalDate().plusDays(i)
        if (day.dayOfWeek.value !in p.alertDays) continue
        for (minute in p.checks().sorted()) {
            val at = day.atTime(minute / 60, minute % 60).atZone(now.zone)
            if (at.isAfter(now)) return at
        }
    }
    return null
}

fun scheduleCheckIn(ctx: Context, profile: Profile) {
    val alarms = ctx.getSystemService(AlarmManager::class.java)
    val op =
        PendingIntent.getBroadcast(
            ctx,
            51,
            Intent(ctx, CheckIn::class.java).setAction("app.nouri.REMIND"),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    alarms.cancel(op)
    val next = nextAlert(profile, ZonedDateTime.now()) ?: return
    alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.toInstant().toEpochMilli(), op)
}

class CheckIn : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val snapshot = Archive(context).read()
        val fast = snapshot.entries.firstOrNull { it.kind == Kind.Fast && it.amount == 0.0 }
        if (intent.action == ALARM_FAST) {
            fastDue(context, fast)
            return
        }
        if (intent.action != "app.nouri.REMIND") updateFastAlarm(context, fast)
        val profile = snapshot.profile
        if (profile.checks().isEmpty()) return
        scheduleCheckIn(context, profile)
        if (intent.action != "app.nouri.REMIND") return
        val m = context.getSystemService(NotificationManager::class.java)
        m.createNotificationChannel(
            NotificationChannel("diary", "Daily check-in", NotificationManager.IMPORTANCE_DEFAULT)
        )
        if (m.areNotificationsEnabled())
            m.notify(
                19,
                Notification.Builder(context, "diary")
                    .setContentTitle("Nouri")
                    .setContentText("Take a moment to update your diary.")
                    .setSmallIcon(R.drawable.nouri_silhouette)
                    .setContentIntent(quickLog(context))
                    .setAutoCancel(true)
                    .build(),
            )
    }
}

@Composable
fun ReminderSettings() {
    val p = journal.profile
    val ctx = LocalContext.current
    val tools = LocalTools.current
    var times by remember { mutableStateOf(p.checks()) }
    var days by remember { mutableStateOf(p.alertDays) }
    SheetTop("Reminders")
    Hint("Choose up to eight check-ins. Android may delay them to save battery.")
    times.sorted().forEach { minute ->
        Cell(
            Icons.Rounded.RemoveCircleOutline,
            java.time.LocalTime.of(minute / 60, minute % 60).toString(),
            "Tap to remove",
            readable(rose),
        ) {
            times = times - minute
        }
    }
    if (times.size < 8)
        Action("Add time", Icons.Rounded.AddAlarm, Modifier.fillMaxWidth(), false) {
            android.app
                .TimePickerDialog(
                    ctx,
                    { _, hour, minute ->
                        times = (times + (hour * 60 + minute)).distinct().sorted()
                    },
                    19,
                    0,
                    android.text.format.DateFormat.is24HourFormat(ctx),
                )
                .show()
        }
    Heading("Repeat")
    java.time.DayOfWeek.entries.forEach { day ->
        SwitchLine(
            day.getDisplayName(java.time.format.TextStyle.FULL, appLocale),
            day.value in days,
        ) {
            days = if (it) days + day.value else days - day.value
        }
    }
    Action(
        "Save reminders",
        Icons.Rounded.Check,
        Modifier.fillMaxWidth(),
        enabled = days.isNotEmpty() && times.isNotEmpty(),
    ) {
        tools.notifyAt(times, days)
    }
    Link("Turn off") { tools.notifyAt(emptyList(), (1..7).toList()) }
}
