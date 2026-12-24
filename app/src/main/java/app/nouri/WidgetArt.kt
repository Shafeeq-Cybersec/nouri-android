package app.nouri

import android.appwidget.AppWidgetProvider
import android.content.Context
import android.graphics.*
import androidx.annotation.FontRes
import androidx.core.graphics.createBitmap
import androidx.core.content.ContextCompat
import java.time.LocalDate
import java.time.format.TextStyle
import kotlin.math.*

internal enum class TileKind(val title: String, val provider: Class<out AppWidgetProvider>,
    val metric: Metric?, val action: String, val cta: String, val night: Int, val day: Int) {
    Balance("Daily Balance", BalanceTile::class.java, null, OPEN_TODAY, "Log meal or capture food", 0x9EDAFF, 0x125DB5),
    Capture("Quick Capture", CaptureTile::class.java, null, OPEN_CAMERA, "Camera, barcode, voice, manual entry", 0x9EDAFF, 0x125DB5),
    Fasting("Fasting Timer", FastingTile::class.java, null, OPEN_TIMER, "Open timer", 0xD7BBFF, 0x6144A8),
    Journey("Weight Journey", JourneyTile::class.java, null, OPEN_WEIGHT, "Log weight", 0x94ECDC, 0x006B60),
    Today("Today", DailyTile::class.java, Metric.Energy, "app.nouri.ADD", "+  Log meal", 0xB5D4FF, 0x1856A0),
    Water("Water", WaterTile::class.java, Metric.Water, SHOW_WATER, "", 0x76DFEF, 0x00677F),
    Protein("Protein", ProteinTile::class.java, Metric.Protein, SHOW_PROTEIN, "", 0xB8E7A6, 0x256847),
    Rhythm("Consistency", RhythmTile::class.java, null, VIEW_PROGRESS, "Progress  ›", 0xFFCB92, 0x944701),
    Coach("Coach", VoiceTile::class.java, null, SHOW_VOICE, "Talk to Coach  ›", 0xD5B8FF, 0x6441AE);

    fun label(ctx: Context) = when (this) {
        Today -> ctx.getString(R.string.n_today)
        Water -> ctx.getString(R.string.n_water)
        Protein -> ctx.getString(R.string.n_protein)
        Coach -> ctx.getString(R.string.n_coach)
        else -> title
    }

    fun actionText(ctx: Context, p: Profile) = when (this) {
        Water -> "+  " + p.waterServing(p.quickGlass())
        Protein -> ctx.getString(R.string.n_nutrition) + "  ›"
        else -> cta
    }
}

internal class TileData(val kind: TileKind, val p: Profile, val rows: List<Entry>, val date: LocalDate,
    val now: Long = System.currentTimeMillis()) {
    val stats by lazy { BalanceStats(p, rows, date) }
    val timer by lazy { TimerState(p, rows, now) }
    val journey by lazy { JourneyStats(p, rows, date) }
    val days by lazy { (6 downTo 0).map { date.minusDays(it.toLong()) } }
    val logged by lazy {
        rows.asSequence().filter { it.kind == Kind.Meal || it.kind == Kind.Photo || it.kind == Kind.Workout }
            .map { it.day }.toSet()
    }
    val count by lazy { days.count { it in logged } }
    val streak by lazy { rows.runDays(date, p.flexDays) }
    private val metric = kind.metric
    val actual by lazy { metric?.let { rows.filter { e -> e.day == date }.value(it) } ?: count.toDouble() }
    val goal = metric?.let(p::goal) ?: 7.0
    val fraction by lazy { goalFraction(actual, goal) }
    val amount by lazy {
        when {
            metric != null -> p.show(metric, actual)
            kind == TileKind.Coach -> "Coach"
            else -> "$streak ${if (streak == 1) "day" else "days"}"
        }
    }
    val target = when {
        metric != null -> (if (goal > 0) "/ " + p.show(metric, goal) + " " else "") + p.unit(metric)
        kind == TileKind.Coach -> "Voice conversation"
        else -> "Current streak"
    }
    val summary = when (kind) {
        TileKind.Balance -> stats.summary
        TileKind.Capture -> "Quick Capture"
        TileKind.Fasting -> timer.summary
        TileKind.Journey -> journey.summary
        TileKind.Coach -> "Coach"
        TileKind.Rhythm -> "$amount in a row, $count of the last 7 days logged"
        else -> "$amount $target"
    }
}

// One renderer keeps the launcher and the in-app preview identical. Use dp for layout
// and limit the bitmap budget even when a tablet launcher supplies unusually large bounds.
internal fun tileArt(ctx: Context, data: TileData, width: Float, height: Float, dark: Boolean,
    theme: WidgetTheme = WidgetTheme.Auto, nativeTimer: Boolean = false): Bitmap {
    val scale = min(ctx.resources.displayMetrics.density, sqrt(320000f / (width * height)))
    val bmp = createBitmap((width * scale).roundToInt(), (height * scale).roundToInt())
    val c = Canvas(bmp)
    c.scale(scale, scale)
    if (data.kind in signatureTiles) {
        WidgetPainter(ctx, data, width, height, dark, theme).draw(c, nativeTimer = nativeTimer)
        return bmp
    }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    fun rgb(n: Int) = n or Color.BLACK
    val accent = rgb(if (dark) data.kind.night else data.kind.day)
    val bg = theme.surface(dark)
    val text = rgb(if (dark) 0xF6FAFF else 0x0E2036)
    val faded = rgb(if (dark) 0xBCCBDB else 0x47586A)
    fun mix(start: Int, end: Int, t: Float) = androidx.core.graphics.ColorUtils.blendARGB(start, end, t)
    val compact = width < 224f
    val tall = height >= (if (compact) 226f else 183f)
    val pad = min(if (compact) 13f else 18f, width * .078f)
    val radius = min(28f, height * .22f)
    val shape = Path().apply { addRoundRect(0f, 0f, width, height, radius, radius, Path.Direction.CW) }
    c.clipPath(shape)
    theme.background(c, width, height, dark, accent)
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = 1f
    paint.color = mix(bg, accent, .22f)
    c.drawPath(shape, paint)
    paint.style = Paint.Style.FILL

    fun label(s: String, x: Float, y: Float, max: Float, size: Float, color: Int,
        @FontRes font: Int = R.font.inter_600, centered: Boolean = false) {
        paint.typeface = ctx.resources.getFont(font)
        paint.textSize = size
        paint.textSize *= min(1f, max / paint.measureText(s).coerceAtLeast(1f))
        paint.color = color
        paint.textAlign = if (centered) Paint.Align.CENTER else Paint.Align.LEFT
        c.drawText(s, x, y - (paint.ascent() + paint.descent()) * .5f, paint)
    }
    val content = if (tall) height - 63f else height
    val smallRing = compact && content < 147f
    val r = when {
        smallRing -> min(15f, content * .134f)
        compact -> min(width * .18f, content * .149f)
        else -> min(width * .153f, content * .31f)
    }
    val cx = width - pad - r - 3f
    val cy = if (smallRing) r + 11f else if (compact) content * .39f else content * .5f
    val leftWidth = cx - r - pad - 11f
    val title = if (compact) data.kind.label(ctx) else "Nouri   /   " + data.kind.label(ctx)
    val ty = if (compact) 19f else max(17f, content * .175f)
    val icon = ContextCompat.getDrawable(ctx, R.drawable.nouri_silhouette)?.mutate()
    val logo = if (compact) 0f else 20f
    if (logo > 0) {
        icon?.setTint(accent)
        icon?.setBounds(pad.toInt(), (ty - 8).toInt(), (pad + 16).toInt(), (ty + 8).toInt())
        icon?.draw(c)
    }
    label(title, pad + logo, ty, (if (compact && !smallRing) width - pad * 2 else leftWidth) - logo,
        if (compact) 12f else 13f, accent)
    val metricWidth = if (smallRing) width - pad * 2 else leftWidth
    val valueY = content * (if (compact) .40f else .431f)
    val valueSize = min(if (compact) 27f else 38f, content * .247f)
    label(data.amount, pad, valueY, metricWidth, valueSize, text, R.font.dmsans_700)
    label(data.target, pad, content * .609f, metricWidth, min(14f, content * .115f), faded, R.font.inter_500)
    val cta = data.kind.actionText(ctx, data.p)
    val buttonHeight = min(39f, content * .255f)
    val y = content * .824f
    val buttonWidth = min(if (compact) width - pad * 2 else leftWidth, if (compact) 210f else 159f)
    paint.color = accent
    c.drawRoundRect(pad, y - buttonHeight / 2, pad + buttonWidth, y + buttonHeight / 2,
        buttonHeight, buttonHeight, paint)
    label(cta, pad + buttonWidth / 2, y, buttonWidth - 13f, min(14f, buttonHeight * .45f),
        if (dark) bg else Color.WHITE, R.font.inter_700, true)
    paint.style = Paint.Style.STROKE
    paint.strokeCap = Paint.Cap.ROUND
    paint.strokeWidth = max(3f, r * .17f)
    paint.color = mix(bg, accent, if (dark) .22f else .18f)
    c.drawCircle(cx, cy, r, paint)
    if (data.fraction > 0) {
        paint.alpha = 255
        paint.shader = LinearGradient(cx - r, cy - r, cx + r, cy + r,
            mix(accent, if (dark) Color.WHITE else Color.BLACK, .2f),
            mix(accent, if (dark) 0xFF60ADFF.toInt() else 0xFF2893DB.toInt(), .34f), Shader.TileMode.CLAMP)
        c.drawArc(cx - r, cy - r, cx + r, cy + r, -90f, 360f * data.fraction, false, paint)
        paint.shader = null
    }
    paint.style = Paint.Style.FILL
    val center = when {
        data.kind.metric == null -> "${data.count}/7"
        data.goal <= 0 -> "•"
        else -> "${(data.fraction * 100).toInt()}%"
    }
    if (!smallRing) label(center, cx, cy, r * 1.52f, r * .53f, text, R.font.dmsans_700, true)
    if (tall) {
        val footer = height - 62f
        paint.color = mix(bg, accent, .18f)
        c.drawRect(pad, footer, width - pad, footer + 1, paint)
        if (!compact) {
            label(if (data.streak > 0) "${data.streak}-day streak" else "Last 7 days",
                pad, footer + 20f, width * .30f, 13f, text)
            label("${data.count} of 7 days", pad, footer + 39f, width * .30f, 11f, faded)
        }
        val offset = if (compact) pad else width * .39f
        val spacing = (width - pad - offset) / 7f
        data.days.forEachIndexed { i, date ->
            val x = offset + (i + .5f) * spacing
            paint.color = if (date in data.logged) accent else mix(bg, accent, .20f)
            c.drawCircle(x, footer + 20f, min(6.5f, spacing * .32f), paint)
            label(date.dayOfWeek.getDisplayName(TextStyle.NARROW, ctx.resources.configuration.locales[0]), x, footer + 40f,
                spacing, 10f, if (i == 6) accent else faded, centered = true)
        }
    }
    return bmp
}
