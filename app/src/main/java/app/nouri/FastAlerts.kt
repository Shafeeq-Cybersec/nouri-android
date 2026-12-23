package app.nouri

import androidx.core.content.edit

import android.app.*
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

const val ALARM_FAST = "app.nouri.FAST_DUE"
const val OPEN_FAST = "app.nouri.SHOW_FAST"
private const val FAST_NOTIFICATION = 52

private fun Context.preferences() = getSharedPreferences("fast.alerts", Context.MODE_PRIVATE)

private fun Context.optedIn() = preferences().getBoolean("enabled", false)

fun Entry.deadline(): Long? {
    if (kind != Kind.Fast || amount != 0.0) return null
    val hours = group.toIntOrNull()?.takeIf { it in 1..48 } ?: return null
    if (started !in 1L..(Long.MAX_VALUE - 48 * 3600000L)) return null
    return started + hours * 3600000L
}

fun updateFastAlarm(context: Context, row: Entry?) {
    val manager = context.getSystemService(AlarmManager::class.java)
    val op =
        PendingIntent.getBroadcast(
            context,
            FAST_NOTIFICATION,
            Intent(context, CheckIn::class.java).setAction(ALARM_FAST),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    manager.cancel(op)
    val due = row?.deadline()
    if (!context.optedIn() || due == null) {
        context.getSystemService(NotificationManager::class.java).cancel(FAST_NOTIFICATION)
        return
    }
    if (due > System.currentTimeMillis())
        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, due, op)
}

fun fastDue(context: Context, row: Entry?) {
    val due = row?.deadline() ?: return
    if (!context.optedIn()) return
    if (due > System.currentTimeMillis()) {
        updateFastAlarm(context, row)
        return
    }
    val manager = context.getSystemService(NotificationManager::class.java)
    manager.createNotificationChannel(
        NotificationChannel("timers", "Fasting timers", NotificationManager.IMPORTANCE_DEFAULT)
    )
    if (!manager.areNotificationsEnabled()) return
    val open =
        PendingIntent.getActivity(
            context,
            FAST_NOTIFICATION,
            Intent(context, MainActivity::class.java)
                .setAction(OPEN_FAST)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    manager.notify(
        FAST_NOTIFICATION,
        Notification.Builder(context, "timers")
            .setSmallIcon(R.drawable.nouri_silhouette)
            .setContentTitle("Nouri timer")
            .setContentText("Your selected interval has elapsed. Tap to review it.")
            .setContentIntent(open)
            .setAutoCancel(true)
            .build(),
    )
}

@Composable
fun FastReminder(row: Entry?) {
    val ctx = LocalContext.current
    var enabled by remember { mutableStateOf(ctx.optedIn()) }
    var denied by remember { mutableStateOf(false) }
    fun set(value: Boolean) {
        enabled = value
        ctx.preferences().edit { putBoolean("enabled", value) }
        updateFastAlarm(ctx, row)
    }
    val prompt =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            denied = !it
            set(it)
        }
    val due = row?.deadline()
    if (due != null) {
        val local = Instant.ofEpochMilli(due).atZone(ZoneId.systemDefault())
        Txt(
            "Target time  ·  " + local.format(DateTimeFormatter.ofPattern("EEE, MMM d  HH:mm")),
            15,
            accent,
            semi,
        )
    }
    SwitchLine("Alert me when a fast reaches its goal", enabled) { on ->
        denied = false
        when {
            !on -> set(false)
            ctx.getSystemService(NotificationManager::class.java).areNotificationsEnabled() ->
                set(true)
            Build.VERSION.SDK_INT >= 33 ->
                prompt.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            else -> denied = true
        }
    }
    if (
        denied ||
            (enabled &&
                !ctx.getSystemService(NotificationManager::class.java).areNotificationsEnabled())
    )
        Hint("Notifications are blocked. You can enable them in Android settings.")
    else if (enabled)
        Hint(
            "Applies to fasting timers on this device. Android may delay alerts. End the timer to record the interval."
        )
}
