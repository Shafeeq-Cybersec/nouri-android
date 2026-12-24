package app.nouri

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.*
import android.content.res.Configuration
import android.os.Bundle
import android.widget.RemoteViews
import android.widget.Toast
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.semantics.*
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

internal const val VIEW_PROGRESS = "app.nouri.PROGRESS"
internal var waterRevision = 0
    private set

// Only the non-exported receiver can commit a serving. Launch intents remain read-only.
class WaterQuickAdd : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val store = Archive(context)
        val profile = store.readProfile()
        val serving = profile.quickGlass()
        store.write(listOf(Entry(Kind.Water, amount = serving)))
        waterRevision++
        refreshWidget(context, goAsync())
        Toast.makeText(context, profile.waterServing(serving) + " added", Toast.LENGTH_SHORT).show()
    }
}

fun widgetSummary(context: Context, kind: Class<out AppWidgetProvider>, p: Profile,
    data: List<Entry>, width: Float = 300f, height: Float = 135f): RemoteViews {
    val type = TileKind.entries.first { it.provider == kind }
    val face = TileData(type, p, data, LocalDate.now())
    val theme = WidgetTheme.read(context)
    val night = theme.night(when (p.style) {
        "Light" -> false
        "System" -> (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        else -> true
    })
    if (type in signatureTiles) return signatureViews(context, face, width, height, night, theme)
    val intent = if (type == TileKind.Water) PendingIntent.getBroadcast(context, 73,
        Intent(context, WaterQuickAdd::class.java), PendingIntent.FLAG_IMMUTABLE)
        else quickLog(context, type.action)
    return RemoteViews(context.packageName, R.layout.today).apply {
        setImageViewBitmap(R.id.widget_face, tileArt(context, face, width, height, night, theme))
        setContentDescription(R.id.widget_face, face.summary)
        setContentDescription(R.id.shell, "Nouri ${type.label(context)}. ${face.summary}. ${type.actionText(context, p)}")
        setOnClickPendingIntent(R.id.shell, intent)
    }
}

// Save each diary edit immediately, but only draw the newest state. Keep the
// broadcast alive until the launcher update has finished or been superseded.
private val widgetExecutor = Executors.newSingleThreadExecutor { job ->
    Thread(job, "NouriWidgets").apply { isDaemon = true }
}
private val widgetRevision = AtomicLong()

fun refreshWidget(context: Context, pending: BroadcastReceiver.PendingResult? = null) {
    val app = context.applicationContext
    val requested = widgetRevision.incrementAndGet()
    widgetExecutor.execute {
        try {
            if (widgetRevision.get() == requested) renderWidgets(app)
        } finally {
            pending?.finish()
        }
    }
}

private fun renderWidgets(context: Context) {
    val manager = AppWidgetManager.getInstance(context) ?: return
    val snapshot by lazy { Archive(context).read() }
    val landscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    for (type in TileKind.entries) {
        val ids = manager.getAppWidgetIds(ComponentName(context, type.provider))
        if (type == TileKind.Fasting && ids.isNotEmpty()) {
            val clock = TimerState(snapshot.profile, snapshot.entries, System.currentTimeMillis())
            updateClockEnd(context, clock.end)
        }
        for (id in ids) {
            val options = manager.getAppWidgetOptions(id)
            val w = options.getInt(if (landscape) AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH
                else AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 300)
            val h = options.getInt(if (landscape) AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT
                else AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 135)
            manager.updateAppWidget(id, widgetSummary(context, type.provider, snapshot.profile, snapshot.entries,
                w.coerceIn(112, 600).toFloat(), h.coerceIn(100, 370).toFloat()))
        }
    }
}

open class DailyTile : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, manager: AppWidgetManager, ids: IntArray) = refreshWidget(ctx, goAsync())
    override fun onAppWidgetOptionsChanged(ctx: Context, manager: AppWidgetManager,
        appWidgetId: Int, newOptions: Bundle) = refreshWidget(ctx, goAsync())
}
class WaterTile : DailyTile()
class ProteinTile : DailyTile()
class VoiceTile : DailyTile()
class RhythmTile : DailyTile()

@Composable
internal fun WidgetGallery() {
    val b = journal
    val ctx = LocalContext.current
    val manager = AppWidgetManager.getInstance(ctx)
    var size by rememberSaveable { mutableIntStateOf(1) }
    var theme by remember { mutableStateOf(WidgetTheme.read(ctx)) }
    val night = theme.night(dark)
    SheetTop("Home screen widgets")
    ThemeOptions(theme) { choice ->
        theme = choice
        choice.save(ctx)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("Small", "Medium", "Large").forEachIndexed { i, title ->
            Action(title, Modifier.weight(1f), primary = size == i) { size = i }
        }
    }
    val width = if (size == 0) 154f else 320f
    val height = listOf(148f, 140f, 210f)[size]
    val canPin = manager?.isRequestPinAppWidgetSupported == true
    if (!canPin) Hint("Touch and hold an empty spot on your home screen, then choose Widgets and find Nouri.")
    TileKind.entries.forEach { type ->
        val face = remember(type, b.profile, b.entries, b.today) { TileData(type, b.profile, b.entries, b.today) }
        val cardHeight = when (type) {
            TileKind.Balance -> listOf(156f, 169f, 220f)[size]
            else -> height
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                if (type == TileKind.Balance) {
                    Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(18.dp), tint = planBlue)
                    Spacer(Modifier.width(7.dp))
                }
                Txt(type.label(ctx), 18, ink, semi)
            }
            if (canPin) Link("Add widget", planBlue) {
                if (!manager.requestPinAppWidget(ComponentName(ctx, type.provider), null, null))
                    b.message("Choose Widgets from your launcher and find Nouri.")
            }
        }
        Box(Modifier.fillMaxWidth(), contentAlignment = androidx.compose.ui.Alignment.Center) {
            val bounds = Modifier.widthIn(max = if (size == 0) 160.dp else 430.dp).fillMaxWidth()
                .aspectRatio(width / cardHeight).semantics {
                    contentDescription = face.summary + ". " + type.actionText(ctx, b.profile)
                }
            if (type in signatureTiles) {
                LivePreview(bounds, face, width, cardHeight, night, theme)
            } else {
                val image = remember(face, size, night, theme) {
                    tileArt(ctx, face, width, cardHeight, night, theme).asImageBitmap()
                }
                Image(image, null, bounds)
            }
        }
        if (type == TileKind.Balance) Hint("Use the camera to scan a meal, or tap Log meal to search your foods.")
        if (type == TileKind.Water) Hint("One tap on the Water widget logs ${b.profile.waterServing(b.profile.quickGlass())}. You can edit it in your diary.")
        if (type == TileKind.Rhythm) Hint("Streaks count days with a meal, photo or workout. The dots show your last seven days.")
    }
}

@Composable
private fun ThemeOptions(current: WidgetTheme, choose: (WidgetTheme) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        WidgetTheme.entries.forEach { theme ->
            val colors = when (theme) {
                WidgetTheme.Auto -> listOf(accent, muted)
                WidgetTheme.Midnight -> listOf(Color(0xFF67569F), Color(0xFF0E0B1D))
                WidgetTheme.Light -> listOf(Color.White, Color(0xFFB8D9F9))
                WidgetTheme.Ocean -> listOf(Color(0xFF32C9D7), Color(0xFF063562))
                WidgetTheme.Transparent -> listOf(muted.copy(.45f), muted.copy(.09f))
            }
            val active = theme == current
            Column(Modifier.weight(1f).clip(RoundedCornerShape(13.dp))
                .semantics { selected = active }.clickable { choose(theme) }.padding(vertical = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(39.dp).border(if (active) 2.dp else 1.dp,
                    if (active) planBlue else muted.copy(.24f), CircleShape).padding(4.dp)
                    .background(Brush.linearGradient(colors), CircleShape), contentAlignment = Alignment.Center) {
                    if (active) Icon(Icons.Rounded.Check, null, Modifier.size(18.dp),
                        tint = if (theme == WidgetTheme.Light) Color.Black else if (theme == WidgetTheme.Transparent) ink else Color.White)
                }
                Spacer(Modifier.height(5.dp))
                Txt(theme.title, 12, if (active) planBlue else muted, semi, Modifier.fillMaxWidth(), center = true, fit = true)
            }
        }
    }
    Hint(when (current) {
        WidgetTheme.Auto -> "All widgets follow Nouri’s light or dark appearance."
        WidgetTheme.Transparent -> "A transparent background lets your wallpaper show through all widgets."
        else -> "${current.title} applies to all your home screen widgets."
    })
}

@Composable
private fun LivePreview(modifier: Modifier, face: TileData, width: Float, height: Float, night: Boolean, theme: WidgetTheme) {
    val ctx = LocalContext.current
    val reduced = face.p.reducedMotion
    val entry = remember(width, height, theme, reduced) {
        Animatable(if (reduced || face.kind != TileKind.Balance) 1f else 0f)
    }
    LaunchedEffect(entry) {
        if (entry.value < 1f) entry.animateTo(1f, tween(750, easing = LinearOutSlowInEasing))
    }
    var live by remember(face) { mutableStateOf(face) }
    LaunchedEffect(face) {
        if (face.kind == TileKind.Fasting) while (live.timer.running) {
            delay(1000)
            live = TileData(face.kind, face.p, face.rows, face.date)
        }
    }
    val painter = remember(live, width, height, night, theme) { WidgetPainter(ctx, live, width, height, night, theme) }
    Canvas(modifier) {
        drawIntoCanvas { canvas ->
            canvas.save()
            canvas.scale(size.width / width, size.height / height)
            painter.draw(canvas.nativeCanvas, progress = entry.value)
            canvas.restore()
        }
    }
}
