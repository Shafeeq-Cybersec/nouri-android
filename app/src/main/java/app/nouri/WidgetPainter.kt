package app.nouri

import android.content.Context
import android.graphics.*
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.content.edit
import java.time.format.TextStyle
import kotlin.math.*

internal enum class WidgetTheme(val title: String) {
    Auto("Auto"), Midnight("Midnight"), Light("Light"), Ocean("Ocean"), Transparent("Glass");

    fun night(dark: Boolean) = if (this == Auto) dark else this != Light
    fun surface(dark: Boolean) = when (this) {
        Midnight -> 0xFF100F20.toInt()
        Ocean -> 0xFF052B42.toInt()
        Transparent -> 0xFF101A26.toInt()
        else -> if (dark) 0xFF0C1727.toInt() else 0xFFFAFCFF.toInt()
    }
    fun background(c: Canvas, w: Float, h: Float, dark: Boolean, accent: Int) {
        val bg = surface(dark)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        c.drawColor(if (this == Transparent) 0x99121B2B.toInt() else bg)
        val light = when (this) {
            Ocean -> 0xFF10CAD3.toInt()
            Midnight -> 0xFF7161DF.toInt()
            else -> accent
        }
        val alpha = when (this) {
            Ocean -> 94
            Midnight -> 81
            Transparent -> 28
            else -> if (dark) 54 else 38
        }
        paint.shader = RadialGradient(w * .85f, h * .03f, w * .80f,
            ColorUtils.setAlphaComponent(light, alpha), Color.TRANSPARENT, Shader.TileMode.CLAMP)
        c.drawPaint(paint)
        if (this == Ocean || this == Midnight) {
            paint.shader = null
            paint.color = ColorUtils.setAlphaComponent(light, 32)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = .65f
            repeat(6) { i ->
                val d = i * h * .035f
                val path = Path()
                path.moveTo(w * .32f, -d)
                path.cubicTo(w * .62f, .30f * h - d, w * .75f, -.09f * h + d, w, .29f * h + d)
                c.drawPath(path, paint)
            }
        }
    }
    fun save(ctx: Context) {
        ctx.getSharedPreferences("nouri.widgets", Context.MODE_PRIVATE).edit { putString("theme", name) }
        refreshWidget(ctx)
    }
    companion object {
        fun read(ctx: Context): WidgetTheme {
            val stored = ctx.getSharedPreferences("nouri.widgets", Context.MODE_PRIVATE).getString("theme", "")
            return entries.firstOrNull { it.name == stored } ?: Auto
        }
    }
}

internal const val COMPACT_WIDTH = 224f
internal class WidgetPainter(private val ctx: Context, private val data: TileData, private val w: Float,
    private val h: Float, private val dark: Boolean, private val theme: WidgetTheme) {
    private val small = w < COMPACT_WIDTH
    private val pad = min(16f, w * .067f)
    private val bg = theme.surface(dark)
    val text = if (dark) 0xFFF7FBFF.toInt() else 0xFF0D1D32.toInt()
    private val muted = if (dark) 0xFFD1DFEE.toInt() else 0xFF46596E.toInt()
    private val accent = (if (dark) data.kind.night else data.kind.day) or Color.BLACK
    private val blue = if (dark) 0xFF88D9FF.toInt() else 0xFF0061B5.toInt()
    private val apricot = if (dark) 0xFFFFAD86.toInt() else 0xFFB74118.toInt()
    private val mint = if (dark) 0xFF81E3BE.toInt() else 0xFF007655.toInt()
    private val lavender = if (dark) 0xFFD1B4FF.toInt() else 0xFF6448B3.toInt()
    private val face = if (dark) 0xFF071628.toInt() else Color.WHITE
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val radius = min(28f, min(w,h) * .2f)
    private val locale = ctx.resources.configuration.locales[0]
    private lateinit var c: Canvas
    private var reveal = 1f
    val clockSize = min(min(32f, h * .224f), w * (if (small) .133f else .111f))
    val clockInset = (pad * ctx.resources.displayMetrics.density).roundToInt()

    fun draw(canvas: Canvas, nativeTimer: Boolean = false, progress: Float = 1f) {
        c = canvas
        reveal = progress
        c.save()
        val path = Path().apply { addRoundRect(0f, 0f, w, h, radius, radius, Path.Direction.CW) }
        c.clipPath(path)
        theme.background(c, w, h, dark, accent)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.4f
        paint.color = ColorUtils.setAlphaComponent(accent, 55)
        c.drawPath(path, paint)
        paint.style = Paint.Style.FILL
        when (data.kind) {
            TileKind.Balance -> balance()
            TileKind.Capture -> capture()
            TileKind.Fasting -> fasting(nativeTimer)
            TileKind.Journey -> weight()
            else -> Unit
        }
        c.restore()
    }

    private fun label(s: String, x: Float, y: Float, width: Float, size: Float, color: Int,
        align: Paint.Align = Paint.Align.LEFT, font: Int = R.font.inter_600) {
        paint.typeface = ctx.resources.getFont(font)
        paint.textSize = size
        paint.textSize *= min(1f, width.coerceAtLeast(1f) / paint.measureText(s).coerceAtLeast(1f))
        paint.color = color
        paint.textAlign = align
        c.drawText(s, x, y - (paint.ascent() + paint.descent()) * .5f, paint)
    }
    private fun icon(res: Int, x: Float, y: Float, size: Float, color: Int) {
        val image = ContextCompat.getDrawable(ctx, res)?.mutate() ?: return
        image.setTint(color)
        val d = size / 2
        image.setBounds((x - d).roundToInt(), (y - d).roundToInt(), (x + d).roundToInt(), (y + d).roundToInt())
        image.draw(c)
    }
    private fun pill(x: Float, y: Float, width: Float, height: Float, color: Int) {
        paint.color = color
        c.drawRoundRect(x, y - height / 2, x + width, y + height / 2, height / 2, height / 2, paint)
    }
    private fun ring(x: Float, y: Float, r: Float, pct: Float, color: Int, stroke: Float) {
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = stroke
        paint.color = ColorUtils.setAlphaComponent(color, if (dark) 54 else 48)
        c.drawCircle(x, y, r, paint)
        val angle = 360 * pct * reveal
        if (angle > .01f) {
            paint.alpha = 255
            paint.shader = LinearGradient(x - r, y - r, x + r, y + r, color,
                ColorUtils.blendARGB(color, if (dark) Color.WHITE else Color.BLACK, .24f), Shader.TileMode.CLAMP)
            c.drawArc(x - r, y - r, x + r, y + r, -90f, angle, false, paint)
            paint.shader = null
        }
        paint.style = Paint.Style.FILL
        if (angle in 4f..356f && r > 19f) {
            val a = Math.toRadians(angle.toDouble())
            paint.color = ColorUtils.blendARGB(color, Color.WHITE, .84f)
            c.drawCircle(x + r * sin(a).toFloat(), y - r * cos(a).toFloat(), stroke * .235f, paint)
        }
    }

    private fun balance() {
        val stats = data.stats
        val headY = min(23f, h * .108f)
        val brand = min(headY * .92f, 17f)
        icon(R.drawable.nouri_silhouette, pad + brand * .5f, headY, brand, blue)
        label("Nouri", pad + brand + 4, headY, w * .26f, min(15f, brand), text, font = R.font.dmsans_700)
        val weekday = data.date.dayOfWeek.getDisplayName(if (small) TextStyle.SHORT else TextStyle.FULL, locale)
        label(weekday, w - pad, headY, w * .4f, min(12f, headY * .8f), muted, Paint.Align.RIGHT)
        val detail = h >= 184f && !small
        val ringY = h * (if (detail) .345f else .363f)
        val r = min(w * .114f, h * (if (detail) .137f else .15f))
        val colors = listOf(apricot, mint, blue)
        stats.rings.forEachIndexed { i, item ->
            val x = w * (.196f + i * .304f)
            val delta = (reveal * 1.25f - i * .12f).coerceIn(0f, 1f)
            ring(x, ringY, r, item.fraction * delta, colors[i], max(3f, r * .184f))
            label(item.percent, x, ringY, 1.56f * r, min(21f, r * .67f), text, Paint.Align.CENTER, R.font.dmsans_700)
            label(item.label, x, h * (if (detail) .563f else .619f), w * .28f,
                min(if (small) 11f else 14f, h * .085f), text, Paint.Align.CENTER)
            if (detail) label(item.value, x, h * .654f, w * .275f, min(13f, h * .058f),
                muted, Paint.Align.CENTER, R.font.inter_500)
        }
        val y = h * .85f
        val left = if (small) pad else w * .46f
        val right = w * (if (small) .65f else .79f)
        val size = min(42f, min(h * .205f, w - right - pad))
        if (!small) label(stats.caption, pad, y, left - pad - 6, min(15f, w * .046f), text, font = R.font.dmsans_700)
        pill(left, y, right - left - 3f, size, ColorUtils.setAlphaComponent(blue, if (dark) 40 else 29))
        label("+ Log meal", (right + left - 3) / 2, y, right - left - 13, min(14f, size * .42f),
            blue, Paint.Align.CENTER, R.font.inter_700)
        val cx = (right + w - pad + 3f) / 2
        pill(cx - size / 2, y, size, size, blue)
        icon(R.drawable.today_camera, cx, y, size * .58f, face)
    }

    private fun capture() {
        if (!small) {
            val y = min(24f, h * .156f)
            icon(R.drawable.nouri_silhouette, pad + 7, y, 15f, blue)
            label("Quick Capture", pad + 21, y, w - pad * 2 - 24, min(15f, y * .85f), text)
        }
        val actions = listOf("Camera", "Barcode", "Voice", "Manual")
        val glyphs = listOf(R.drawable.today_camera, R.drawable.n_barcode, R.drawable.today_mic, R.drawable.today_plus)
        val colors = listOf(blue, mint, lavender, apricot)
        val cellW = w / if (small) 2f else 4f
        val cellH = if (small) h / 2f else h * .73f
        actions.forEachIndexed { i, title ->
            val x = cellW * ((if (small) i % 2 else i) + .5f)
            val top = if (small) cellH * (i / 2) else h * .26f
            val y = top + cellH * .385f
            val d = min(min(cellW * .65f, cellH * .55f), 57f)
            val color = colors[i]
            pill(x - d / 2, y, d, d, if (i == 0) color else ColorUtils.setAlphaComponent(color, if (dark) 42 else 26))
            icon(glyphs[i], x, y, d * .49f, if (i == 0) face else color)
            label(title, x, top + cellH * .81f, cellW - 7, min(13f, cellH * .16f), text, Paint.Align.CENTER)
        }
    }

    private fun fasting(nativeTimer: Boolean) {
        val state = data.timer
        val r = min(w * .145f, h * .294f)
        val x = w - pad - r - 1f
        val y = if (small) h * .163f else h / 2
        val area = if (small) w - pad * 2 else x - r - pad - 10f
        val size = if (small) min(r, h * .095f) else r
        val cx = if (small) w - pad - size else x
        ring(cx, y, size, state.fraction, lavender, max(3f, size * .145f))
        if (!small) label("${state.hours} h", cx, y, size * 1.37f, size * .5f, text,
            Paint.Align.CENTER, R.font.dmsans_700)
        label(if (state.running) "Time left" else "Fasting timer", pad, h * .16f,
            if (small) w * .61f else area, min(14f, h * .115f), lavender)
        if (!nativeTimer || !state.running)
            label(state.title, pad, h * .42f, area, if (state.running) clockSize else min(32f, h * .22f),
                text, font = R.font.dmsans_700)
        val time = state.end?.let { android.text.format.DateFormat.getTimeFormat(ctx).format(java.util.Date(it)) }
        val caption = when {
            state.end == null -> "Timer off"
            state.running -> "Ends at $time"
            else -> "Interval elapsed"
        }
        label(caption, pad, h * .62f, area, min(14f, h * .1f), muted)
        val button = min(area, 149f)
        pill(pad, h * .828f, button, min(h * .228f, 40f), lavender)
        label(if (state.end == null) "Set timer" else "View timer", pad + button / 2, h * .828f,
            button - 12, min(14f, h * .105f), face, Paint.Align.CENTER)
    }

    private fun weight() {
        val j = data.journey
        val hasChart = j.points.size >= 2
        val compactGraph = small && hasChart
        val chartW = if (small) w - pad * 2 else w * .39f
        val left = w - pad - chartW
        val right = w - pad
        val area = if (small || !hasChart) w - pad * 2 else left - pad - 11f
        label("Weight Journey", pad, h * .145f, area, min(14f, h * .107f), mint)
        label(j.number, pad, h * (if (compactGraph) .33f else .39f), area,
            min(32f, h * (if (compactGraph) .16f else .218f)), text, font = R.font.dmsans_700)
        label(j.note, pad, h * (if (compactGraph) .474f else .59f), area,
            min(14f, h * (if (compactGraph) .082f else .102f)), muted)
        if (hasChart) {
            val top = h * (if (small) .572f else .28f)
            val bottom = h * (if (small) .681f else .687f)
            val low = j.points.minOf { it.amount }
            val high = j.points.maxOf { it.amount }
            val first = j.points.first().day.toEpochDay()
            val span = (j.points.last().day.toEpochDay() - first).coerceAtLeast(1)
            val line = Path()
            var endY = top
            j.points.forEachIndexed { i, entry ->
                val x = left + chartW * (entry.day.toEpochDay() - first) / span
                val y = if (high == low) (bottom + top) / 2 else
                    bottom - (bottom - top) * ((entry.amount - low) / (high - low)).toFloat()
                if (i == 0) line.moveTo(x, y) else line.lineTo(x, y)
                endY = y
            }
            val fill = Path(line).apply {
                lineTo(right, bottom + 6); lineTo(left, bottom + 6); close()
            }
            paint.alpha = 255
            paint.shader = LinearGradient(0f, top, 0f, bottom + 6,
                ColorUtils.setAlphaComponent(mint, 87), Color.TRANSPARENT, Shader.TileMode.CLAMP)
            c.drawPath(fill, paint)
            paint.shader = null
            paint.color = mint
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = if (small) 1.9f else 2.7f
            paint.strokeJoin = Paint.Join.ROUND
            paint.strokeCap = Paint.Cap.ROUND
            c.drawPath(line, paint)
            paint.style = Paint.Style.FILL
            c.drawCircle(right, endY, 4f, paint)
            if (!small) {
                val goal = j.target?.let { "Goal  " + j.format(it) } ?: "${j.points.size} weigh-ins"
                label(goal, right, h * .844f, chartW, min(13f, h * .095f), muted, Paint.Align.RIGHT)
            }
        }
        val button = min(area, 148f)
        pill(pad, h * .84f, button, min(h * .22f, 38f), mint)
        label("+ Log weight", pad + button / 2, h * .84f, button - 12f, min(14f, h * .09f),
            face, Paint.Align.CENTER)
    }
}
