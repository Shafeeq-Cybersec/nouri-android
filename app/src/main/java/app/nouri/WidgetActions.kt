package app.nouri

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.TypedValue
import android.widget.RemoteViews

internal const val WIDGET_ENTRY = "app.nouri.WidgetEntry"
internal const val OPEN_CAMERA = "app.nouri.CAPTURE_MEAL"
internal const val OPEN_MEALS = "app.nouri.LOG_MEAL"
internal const val OPEN_BARCODE = "app.nouri.CAPTURE_CODE"
internal const val OPEN_DICTATION = "app.nouri.DICTATE_MEAL"
internal const val OPEN_MANUAL = "app.nouri.ENTER_MEAL"
internal const val OPEN_TODAY = "app.nouri.OPEN_TODAY"
internal const val OPEN_TIMER = "app.nouri.OPEN_TIMER"
internal const val OPEN_WEIGHT = "app.nouri.OPEN_WEIGHT"
private const val CLOCK_END = "app.nouri.TIMER_WIDGET_END"

class BalanceTile : DailyTile()
class CaptureTile : DailyTile()
class JourneyTile : DailyTile()
class FastingTile : DailyTile() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == CLOCK_END) refreshWidget(context, goAsync()) else super.onReceive(context, intent)
    }
    override fun onDisabled(context: Context) = updateClockEnd(context, null)
}

// This refresh has no notification and does not change the user's fasting alarm.
internal fun updateClockEnd(ctx: Context, end: Long?) {
    val alarms = ctx.getSystemService(AlarmManager::class.java)
    val op = PendingIntent.getBroadcast(ctx, 86, Intent(ctx, FastingTile::class.java).setAction(CLOCK_END),
        PendingIntent.FLAG_IMMUTABLE)
    if (end != null && end > System.currentTimeMillis())
        alarms.setAndAllowWhileIdle(AlarmManager.RTC, end, op)
    else alarms.cancel(op)
}

internal fun signatureViews(ctx: Context, face: TileData, w: Float, h: Float, dark: Boolean,
    theme: WidgetTheme): RemoteViews {
    val small = w < COMPACT_WIDTH
    val countdown = face.kind == TileKind.Fasting && face.timer.running
    val layout = when (face.kind) {
        TileKind.Balance -> if (small) R.layout.balance_small else R.layout.balance
        TileKind.Capture -> if (small) R.layout.quick_capture_small else R.layout.quick_capture
        else -> if (countdown) R.layout.fast_clock else R.layout.today
    }
    val view = RemoteViews(ctx.packageName, layout)
    view.setImageViewBitmap(R.id.widget_face, tileArt(ctx, face, w, h, dark, theme, nativeTimer = countdown))
    fun action(id: Int, label: String, target: String) {
        val intent = Intent(target).setComponent(ComponentName(ctx.packageName, WIDGET_ENTRY))
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        view.setContentDescription(id, label)
        view.setOnClickPendingIntent(id, PendingIntent.getActivity(ctx, 91, intent, PendingIntent.FLAG_IMMUTABLE))
    }
    when (face.kind) {
        TileKind.Balance -> {
            action(R.id.open_diary, "Daily Balance. ${face.summary}. Open today", OPEN_TODAY)
            if (!small) action(R.id.open_totals, face.stats.caption, OPEN_TODAY)
            action(R.id.log_meal, "Log meal", OPEN_MEALS)
            action(R.id.food_camera, "Capture food", OPEN_CAMERA)
        }
        TileKind.Capture -> {
            action(R.id.food_camera, "Capture food", OPEN_CAMERA)
            action(R.id.scan_code, "Scan barcode", OPEN_BARCODE)
            action(R.id.speak_meal, "Describe meal by voice", OPEN_DICTATION)
            action(R.id.enter_meal, "Enter meal manually", OPEN_MANUAL)
        }
        else -> {
            view.setContentDescription(R.id.widget_face, face.kind.title)
            action(R.id.shell, face.summary + ". " + face.kind.cta, face.kind.action)
        }
    }
    if (countdown) {
        val painter = WidgetPainter(ctx, face, w, h, dark, theme)
        view.setTextColor(R.id.remaining, painter.text)
        view.setTextViewTextSize(R.id.remaining, TypedValue.COMPLEX_UNIT_DIP, painter.clockSize)
        view.setViewPadding(R.id.remaining, painter.clockInset, 0, 0, 0)
        view.setChronometerCountDown(R.id.remaining, true)
        view.setChronometer(R.id.remaining, SystemClock.elapsedRealtime() + face.timer.left, null, true)
    }
    return view
}
