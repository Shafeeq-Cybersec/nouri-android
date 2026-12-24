package app.nouri

import android.app.*
import androidx.core.content.edit
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.time.Instant
import java.time.ZonedDateTime

const val SHOW_WATER = "app.nouri.WATER"
const val SHOW_PROTEIN = "app.nouri.PROTEIN"
const val SHOW_VOICE = "app.nouri.VOICE"

internal fun quickLog(context: Context, action: String = "app.nouri.ADD") =
    PendingIntent.getActivity(
        context, 10, Intent(context, MainActivity::class.java)
            .setAction(action).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

private const val REMIND = "app.nouri.REMIND"
private const val SNOOZE = "app.nouri.SNOOZE"
private const val LATER = "app.nouri.LATER"
private const val CHECK_ID = 19
private const val MINUTE_MS = 60_000L

private fun Context.alarm(action: String, due: Long, minute: Int) = PendingIntent.getBroadcast(
    this, 51, Intent(this, CheckIn::class.java).setAction(action)
        .putExtra("due", due).putExtra("minute", minute),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
)

internal fun Context.preciseReminders() = Build.VERSION.SDK_INT < 31 ||
    getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

private fun Context.schedulePrefs() = getSharedPreferences("nudge.schedule", Context.MODE_PRIVATE)

// Some ColorOS builds batch even exact alarms. While our process is alive,
// race the system alarm with a single main-loop callback. This never holds a
// wake lock or keeps the process alive. AlarmManager covers sleep/process death.
private val liveReminders by lazy { Handler(Looper.getMainLooper()) }

private fun Context.trackReminder(action: String, due: Long, minute: Int, precise: Boolean) {
    liveReminders.removeCallbacksAndMessages(action)
    if (!precise) return
    val app = applicationContext
    liveReminders.postDelayed({
        if (app.schedulePrefs().getLong(action, 0) == due && System.currentTimeMillis() >= due) {
            app.sendBroadcast(Intent(app, CheckIn::class.java).setAction(action)
                .putExtra("due", due).putExtra("minute", minute))
        }
    }, action, (due - System.currentTimeMillis()).coerceAtLeast(0L))
}

// Only explicit user check-ins and their snoozes need precise timing. Widget and
// maintenance refreshes stay inexact. Keep the same PendingIntent when changing mode.
private fun Context.armReminder(action: String, due: Long, minute: Int) {
    val alarms = getSystemService(AlarmManager::class.java)
    val op = alarm(action, due, minute)
    val precise = if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()) {
        try {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, due, op)
            true
        } catch (_: SecurityException) {
            // Special access can be revoked between checking and scheduling.
            false
        }
    } else false
    if (!precise) alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, due, op)
    schedulePrefs().edit {
        putLong(action, due)
        putInt("$action.minute", minute)
        putBoolean("$action.precise", precise)
    }
    trackReminder(action, due, minute, precise)
}

// Granting special access sends a broadcast. Revoking it kills the process and
// cancels exact alarms, so also recover on next launch, including a pending snooze.
internal fun Context.reconcileReminderTiming(profile: Profile) {
    if (profile.checks().isEmpty()) return
    val prefs = schedulePrefs()
    val precise = preciseReminders()
    val now = System.currentTimeMillis()
    for (action in listOf(REMIND, LATER)) {
        val due = prefs.getLong(action, 0)
        if (due == 0L) {
            if (action == REMIND) scheduleCheckIn(this, profile)
            continue
        }
        val minute = prefs.getInt("$action.minute", -1)
        if (minute in profile.checks() && due >= now - 45 * MINUTE_MS) {
            if (prefs.getBoolean("$action.precise", false) != precise) armReminder(action, due, minute)
            else trackReminder(action, due, minute, precise)
        } else if (action == REMIND) {
            scheduleCheckIn(this, profile)
        } else prefs.edit { remove(LATER) }
    }
}

fun scheduleCheckIn(ctx: Context, profile: Profile, reset: Boolean = false) {
    val alarms = ctx.getSystemService(AlarmManager::class.java)
    if (reset) {
        liveReminders.removeCallbacksAndMessages(LATER)
        alarms.cancel(ctx.alarm(LATER, 0, -1))
        ctx.schedulePrefs().edit { clear() }
        ctx.getSystemService(NotificationManager::class.java).cancel(CHECK_ID)
    }
    val next = nextAlert(profile, ZonedDateTime.now())
    if (next == null) {
        liveReminders.removeCallbacksAndMessages(REMIND)
        alarms.cancel(ctx.alarm(REMIND, 0, -1))
        ctx.schedulePrefs().edit { remove(REMIND) }
        return
    }
    val time = next.toInstant().toEpochMilli()
    ctx.armReminder(REMIND, time, next.hour * 60 + next.minute)
}

class CheckIn : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (Build.VERSION.SDK_INT >= 31 &&
            intent.action == AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED) {
            context.reconcileReminderTiming(Archive(context).readProfile())
            return
        }
        val due = intent.getLongExtra("due", 0)
        // BroadcastReceiver and the callback run on the main looper. The first
        // delivery replaces or consumes its deadline, making the other stale.
        if (intent.action == REMIND || intent.action == LATER) {
            if (due <= 0 || context.schedulePrefs().getLong(intent.action, 0) != due) return
        }
        val snapshot = Archive(context).read()
        val fast = snapshot.entries.firstOrNull { it.kind == Kind.Fast && it.amount == 0.0 }
        val profile = snapshot.profile
        when (intent.action) {
            ALARM_FAST -> return fastDue(context, fast)
            REMIND -> scheduleCheckIn(context, profile)
            SNOOZE -> Unit
            LATER -> {
                liveReminders.removeCallbacksAndMessages(LATER)
                context.getSystemService(AlarmManager::class.java).cancel(context.alarm(LATER, 0, -1))
                context.schedulePrefs().edit { remove(LATER) }
            }
            else -> {
                updateFastAlarm(context, fast)
                scheduleCheckIn(context, profile, reset = true)
                refreshWidget(context, goAsync())
                return
            }
        }
        val manager = context.getSystemService(NotificationManager::class.java)
        val now = ZonedDateTime.now()
        val minute = intent.getIntExtra("minute", -1)
        val time = now.toInstant().toEpochMilli()
        if (intent.action == SNOOZE) manager.cancel(CHECK_ID)
        if (time - due !in 0L..45 * MINUTE_MS ||
            Instant.ofEpochMilli(due).atZone(now.zone).toLocalDate() != now.toLocalDate()) return
        val nudge = nudgeFor(profile, snapshot.entries, minute, now) ?: return
        if (intent.action == SNOOZE) {
            val later = now.plusMinutes(15)
            if (later.toLocalDate() != now.toLocalDate() || profile.quiet(later.hour * 60 + later.minute)) return
            val at = time + 15 * MINUTE_MS
            context.armReminder(LATER, at, minute)
            return
        }
        if (intent.action == LATER && now.hour * 60 + now.minute in profile.checks() &&
            now.hour * 60 + now.minute != minute) return
        val history = context.getSharedPreferences("nudge.history", Context.MODE_PRIVATE)
        val key = "slot.$minute"
        if (intent.action == REMIND && history.getString(key, "") == now.toLocalDate().toString()) return
        manager.createNotificationChannel(
            NotificationChannel("diary", "Daily check-ins", NotificationManager.IMPORTANCE_DEFAULT))
        if (!manager.areNotificationsEnabled() ||
            manager.getNotificationChannel("diary").importance == NotificationManager.IMPORTANCE_NONE) return
        val notification = Notification.Builder(context, "diary")
            .setContentTitle(nudge.title).setContentText(nudge.message)
            .setStyle(Notification.BigTextStyle().bigText(nudge.message))
            .setSmallIcon(R.drawable.nouri_silhouette)
            .setContentIntent(quickLog(context, nudge.action))
            .setTimeoutAfter(30 * MINUTE_MS).setAutoCancel(true)
        val later = now.plusMinutes(15)
        if (later.toLocalDate() == now.toLocalDate() && !profile.quiet(later.hour * 60 + later.minute))
            notification.addAction(Notification.Action.Builder(null, "Snooze 15 min",
                context.alarm(SNOOZE, time, minute)).build())
        manager.notify(CHECK_ID, notification.build())
        history.edit { putString(key, now.toLocalDate().toString()) }
    }
}
