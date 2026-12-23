package app.nouri

import androidx.core.graphics.withClip

import androidx.core.graphics.withTranslation

import androidx.core.graphics.createBitmap

import android.content.Context
import android.graphics.*
import android.text.TextPaint
import android.text.TextUtils
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.*

internal enum class MealLayout { Mosaic, Stack, Filmstrip }

internal data class CollageTile(val title: String, val energy: String, val image: Bitmap?)
internal data class CollageOptions(
    val title: String = "My day",
    val names: Boolean = true,
    val calories: Boolean = true,
    val macros: Boolean = true,
    val brand: Boolean = true,
)

// Fractional rectangles keep the same order at every export size.
internal fun mealFrames(layout: MealLayout, count: Int): List<RectF> {
    require(count in 1..6)
    val frames = mutableListOf<RectF>()
    fun band(y: Float, end: Float, n: Int) {
        repeat(n) { frames.add(RectF(it.toFloat() / n, y, (it + 1f) / n, end)) }
    }
    when (layout) {
        MealLayout.Mosaic -> when (count) {
            1 -> band(0f, 1f, 1)
            2 -> { band(0f, .56f, 1); band(.56f, 1f, 1) }
            3 -> { band(0f, .626f, 1); band(.626f, 1f, 2) }
            4 -> { band(0f, .5f, 2); band(.5f, 1f, 2) }
            else -> { band(0f, .38f, 2); band(.38f, .69f, count - 4); band(.69f, 1f, 2) }
        }
        MealLayout.Stack -> repeat(count) { band(it.toFloat() / count, (it + 1f) / count, 1) }
        MealLayout.Filmstrip -> if (count <= 3) band(0f, 1f, count)
            else { band(0f, .5f, (count + 1) / 2); band(.5f, 1f, count / 2) }
    }
    return frames
}

internal enum class CardStyle { Spotlight, Editorial, Orbit, Receipt }
internal enum class CardSize(val height: Int, val ratio: String) {
    Story(1920, "9:16"), Portrait(1350, "4:5"), Square(1080, "1:1")
}

internal data class CardDetails(
    val title: String,
    val heading: String,
    val energy: String,
    val unit: String,
    val macros: List<Pair<String, String>>,
    val lines: List<Pair<String, String>>,
)

internal fun cardDetails(
    entries: List<Entry>, day: LocalDate, profile: Profile, meal: Entry?,
    title: String, showDate: Boolean, showMacros: Boolean, breakdown: Boolean,
): CardDetails {
    val rows = if (meal == null) entries.filter { it.kind == Kind.Meal && it.day == day }
        else listOf(meal.copy(kind = Kind.Meal))
    val unit = profile.unit(Metric.Energy)
    val kind = meal?.group?.takeIf { it in categories } ?: if (meal == null) "Daily recap" else "Meal"
    val heading = if (showDate) kind + "   /   " +
        day.format(DateTimeFormatter.ofPattern("MMM d", Locale.getDefault())) else kind
    fun amount(m: Metric) = rows.observation(m).display(profile, m)
    val lines = when {
        !breakdown -> emptyList()
        meal == null -> rows.map {
            it.label to (listOf(it).observation(Metric.Energy).display(profile, Metric.Energy) + " " + unit)
        }
        else -> meal.parts.map { part ->
            val value = part.facts.firstOrNull()?.takeIf { 0 in part.known }
            part.name to ((value?.let { profile.show(Metric.Energy, it) } ?: "—") + " " + unit)
        }
    }
    return CardDetails(
        title.trim().ifEmpty { kind }, heading, amount(Metric.Energy), unit,
        if (showMacros) macros.map { it.title to (amount(it) + " " + profile.unit(it)) } else emptyList(),
        if (lines.size <= 4) lines else lines.take(3) + ("+ ${lines.size - 3} more" to ""),
    )
}

internal data class CardCrop(val zoom: Float = 1f, val x: Float = .5f, val y: Float = .5f)
internal data class CardDesign(val details: CardDetails, val size: CardSize, val crop: CardCrop, val photo: Bitmap?)

// The editor shows the very same bitmap that is encoded for the share target.
internal class StoryArtist(context: Context) {
    private val logo = NouriLogo(context)
    private val display = context.resources.getFont(R.font.dmsans_700)
    private val sans = context.resources.getFont(R.font.inter_600)
    private val italic = Typeface.create("serif", Typeface.ITALIC)
    private val mono = Typeface.create("monospace", Typeface.BOLD)

    fun render(style: CardStyle, design: CardDesign, width: Int = 1080): Bitmap {
        val bitmap = createBitmap(width, design.size.height * width / 1080)
        val canvas = Canvas(bitmap)
        canvas.scale(width / 1080f, width / 1080f)
        with(Artwork(canvas, design)) {
            when (style) {
                CardStyle.Spotlight -> spotlight()
                CardStyle.Editorial -> editorial()
                CardStyle.Orbit -> orbit()
                CardStyle.Receipt -> receipt()
            }
        }
        return bitmap
    }

    fun collage(size: CardSize, layout: MealLayout, tiles: List<CollageTile>, totals: CardDetails,
        settings: CollageOptions): Bitmap {
        val result = createBitmap(1080, size.height)
        Artwork(Canvas(result), CardDesign(totals, size, CardCrop(), null)).collage(layout, tiles, settings)
        return result
    }

    private inner class Artwork(val c: Canvas, val design: CardDesign) {
        val d = design.details
        val h = design.size.height.toFloat()
        val margin = when (design.size) {
            CardSize.Story -> 238f
            CardSize.Portrait -> 82f
            CardSize.Square -> 56f
        }
        val bottom = h - margin
        val white = Color.WHITE
        val chalk = 0xfff9f7ef.toInt()
        val black = 0xff17141c.toInt()
        val violet = 0xffcab1ff.toInt()
        val light = intArrayOf(0xff71e7bf.toInt(), 0xff8acbff.toInt(), 0xffffbf76.toInt())
        val dark = intArrayOf(0xff166550.toInt(), 0xff245877.toInt(), 0xff98411f.toInt())
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val type = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)

        fun label(s: String, x: Float, y: Float, size: Float, color: Int, width: Float,
            font: Typeface = sans, align: Paint.Align = Paint.Align.LEFT, spacing: Float = 0f) {
            type.typeface = font
            type.textSize = size
            type.textAlign = align
            type.letterSpacing = spacing
            type.color = color
            val clean = s.replace('\n', ' ').replace('\r', ' ')
            val measured = type.measureText(clean)
            if (measured > width) type.textSize = max(size * .69f, size * width / measured)
            val line = TextUtils.ellipsize(clean, type, width, TextUtils.TruncateAt.END).toString()
            c.drawText(line, x, y, type)
        }

        fun rect(x: Float, y: Float, w: Float, height: Float, radius: Float, color: Int) {
            paint.color = color
            c.drawRoundRect(x, y, x + w, y + height, radius, radius, paint)
        }

        fun dot(x: Float, y: Float, r: Float, color: Int) {
            paint.color = color
            c.drawCircle(x, y, r, paint)
        }

        fun gradient(top: Float, end: Float, vararg colors: Int) {
            paint.shader = LinearGradient(0f, top, 0f, end, colors, null, Shader.TileMode.CLAMP)
            paint.alpha = 255
            c.drawRect(0f, top, 1080f, end, paint)
            paint.shader = null
        }

        fun star(x: Float, y: Float, r: Float, color: Int) {
            val shape = Path().apply {
                moveTo(x, y - r)
                quadTo(x + r * .12f, y - r * .12f, x + r, y)
                quadTo(x + r * .12f, y + r * .12f, x, y + r)
                quadTo(x - r * .12f, y + r * .12f, x - r, y)
                quadTo(x - r * .12f, y - r * .12f, x, y - r)
                close()
            }
            paint.color = color
            c.drawPath(shape, paint)
        }

        fun brand(x: Float, y: Float, color: Int, solid: Boolean = false) {
            logo.draw(c, x, y, 58f, color, solid = solid, shadow = if (solid) 0 else 0x80000000.toInt())
        }

        fun picture(x: Float, y: Float, width: Float, height: Float, radius: Float, focus: Float = .5f, image: Bitmap? = design.photo) {
            val bounds = RectF(x, y, x + width, y + height)
            c.withClip(Path().apply { addRoundRect(bounds, radius, radius, Path.Direction.CW) }) {
                val photo = image
                if (photo != null) {
                    val crop = design.crop
                    val scale = max(width / photo.width, height / photo.height) * crop.zoom
                    val w = photo.width * scale
                    val hh = photo.height * scale
                    val l = x - (w - width) * crop.x
                    val t = y - (hh - height) * crop.y
                    paint.alpha = 255
                    c.drawBitmap(photo, null, RectF(l, t, l + w, t + hh), paint)
                } else {
                    // An original, abstract fruit print when there is no photo.
                    gradient(y, y + height, 0xff3b2267.toInt(), 0xff7859bf.toInt(), 0xffd6b4fc.toInt())
                    c.withTranslation(x + width / 2, y + height * focus) {
                        val s = min(width, height) / 850f
                        c.scale(s, s)
                        c.rotate(-18f)
                        dot(65f, 82f, 251f, 0x55240d42)
                        dot(0f, 52f, 255f, 0xffff9a47.toInt())
                        dot(0f, 52f, 225f, 0xffffebae.toInt())
                        paint.color = 0xffff7947.toInt()
                        for (i in 0..8) c.drawArc(-209f, -157f, 209f, 261f, 40f * i, 36f, true, paint)
                        dot(0f, 52f, 18f, 0xffffebae.toInt())
                        paint.color = 0xff74d5ad.toInt()
                        c.drawPath(Path().apply {
                            moveTo(0f, -187f)
                            quadTo(34f, -397f, 287f, -309f)
                            quadTo(208f, -139f, 0f, -187f)
                        }, paint)
                        star(-236f, -220f, 47f, chalk)
                        star(280f, 216f, 35f, white)
                    }
                }
            }
        }

        fun nutrients(x: Float, y: Float, width: Float, night: Boolean, centered: Boolean = false) {
            val stride = width / 3
            val align = if (centered) Paint.Align.CENTER else Paint.Align.LEFT
            d.macros.forEachIndexed { i, (name, value) ->
                val xx = x + stride * (i + if (centered) .5f else 0f)
                label(name, xx, y, 32f, (if (night) light else dark)[i], stride - 8, sans, align)
                label(value, xx, y + 57, 48f, if (night) white else black, stride - 8, display, align)
            }
        }

        fun list(x: Float, y: Float, w: Float, night: Boolean) {
            if (d.lines.isEmpty()) return
            val color = if (night) 0xffe8e4ed.toInt() else black
            rect(x, y, w, 2f, 0f, if (night) 0x44ffffff else 0x33000000)
            d.lines.forEachIndexed { i, (name, value) ->
                label(name, x, y + 44f + i * 52f, 32f, color, w - 217f)
                label(value, x + w, y + 44f + i * 52f, 32f, color, 203f, sans, Paint.Align.RIGHT)
            }
        }

        val listHeight = if (d.lines.isEmpty()) 0f else 26f + d.lines.size * 52f
        val macroHeight = if (d.macros.isEmpty()) 0f else 130f

        fun collage(layout: MealLayout, tiles: List<CollageTile>, options: CollageOptions) {
            c.drawColor(0xff130f1c.toInt())
            val compact = design.size != CardSize.Story
            val footer = if (options.macros) (if (compact) 295f else 384f) else (if (compact) 145f else 170f)
            val area = h - footer
            val boxes = mealFrames(layout, tiles.size)
            boxes.forEachIndexed { index, f ->
                val row = tiles[index]
                val x = f.left * 1080 + if (f.left == 0f) 0f else 3f
                val y = f.top * area + if (f.top == 0f) 0f else 3f
                val w = f.right * 1080 - x - if (f.right == 1f) 0f else 3f
                val end = f.bottom * area - if (f.bottom == 1f) 0f else 3f
                val height = end - y
                c.withClip(x, y, x + w, end) {
                    picture(x, y, w, height, 0f, image = row.image)
                    val pad = minOf(53f, w * .076f, height * .12f)
                    val titleSize = minOf(if (w > 600f) 53f else 44f, height * .228f)
                    val amountSize = minOf(if (w > 600f) 69f else 53f, height * .265f)
                    if (options.calories || options.names) {
                        gradient(end - minOf(height, 335f), end, 0x00000000, 0x49000000, 0xcf000000.toInt())
                    }
                    val labelWidth = w - pad * 2 - if (height <= 208f && index == 0 && options.brand) 198f else 0f
                    if (options.names) {
                        val line = if (options.calories) amountSize * 1.18f else 0f
                        label(row.title, x + pad, end - pad - line, titleSize, white, labelWidth, display, spacing = -.025f)
                    }
                    if (options.calories) label(row.energy, x + pad, end - pad, amountSize, white, labelWidth,
                        display, spacing = -.025f)
                    if (options.brand && index == 0 && height <= 208f) {
                        // Short stacked strips leave room to the right of the meal label.
                        logo.draw(c, w - 192f, height * .5f + 15f, 44f, white, shadow = 0xbb000000.toInt())
                    } else if (options.brand && index == 0) {
                        gradient(0f, minOf(260f, height * .5f), 0x85000000.toInt(), 0x00000000)
                        brand(60f, minOf(128f, height * .31f), white)
                    }
                }
            }
            gradient(area, h, 0xff251636.toInt(), 0xff180f25.toInt())
            val baseline = area + if (compact) 100f else 127f
            label(d.title, 59f, baseline, if (compact) 69f else 81f, white, 416f, display, spacing = -.04f)
            label(d.energy + " " + d.unit, 1021f, baseline, if (compact) 76f else 92f, 0xffbc9aff.toInt(),
                526f, display, Paint.Align.RIGHT, -.035f)
            if (options.macros) d.macros.forEachIndexed { i, (name, amount) ->
                val xx = 76f + i * 355f
                label(name, xx, baseline + if (compact) 76f else 97f, if (compact) 39f else 46f,
                    light[i], 269f, display)
                label(amount, xx, baseline + if (compact) 142f else 175f, if (compact) 55f else 65f,
                    white, 271f, display, spacing = -.025f)
            }
        }

        fun spotlight() {
            picture(0f, 0f, 1080f, h, 0f, .36f)
            gradient(0f, margin + 210, 0x97000000.toInt(), 0x00000000)
            gradient(h * .55f, h, 0x00000000, 0x83000000.toInt())
            brand(65f, margin + 12f, white)
            val height = 315f + macroHeight + listHeight
            val y = bottom - height
            paint.setShadowLayer(52f, 0f, 20f, 0x66000000)
            rect(207f, y, 811f, height, 52f, 0xf31c1923.toInt())
            paint.clearShadowLayer()
            rect(254f, y + 49, 14f, 25f, 7f, violet)
            label(d.heading.uppercase(), 286f, y + 74, 29f, violet, 658f, spacing = .09f)
            label(d.title, 251f, y + 153, 62f, white, 716f, display, spacing = -.035f)
            label(d.energy + " " + d.unit, 251f, y + 263, 93f, white, 711f, display, spacing = -.045f)
            nutrients(254f, y + 333f, 723f, true)
            list(254f, y + 286f + macroHeight, 716f, true)
        }

        fun editorial() {
            c.drawColor(0xfffcf6e9.toInt())
            brand(68f, margin + 33f, black, solid = true)
            label(d.heading.uppercase(), 1012f, margin + 27f, 30f, black, 640f, sans, Paint.Align.RIGHT, .1f)
            val y = bottom - 207f - macroHeight - listHeight
            val top = margin + 75f
            picture(64f, top, 952f, y - top, 20f)
            label(d.title, 62f, y + 98, 90f, black, 955f, italic, spacing = -.035f)
            label(d.energy + " " + d.unit, 67f, y + 178f, 63f, 0xffbc4a25.toInt(), 905f, display)
            if (d.macros.isNotEmpty()) rect(68f, y + 207f, 944f, 2f, 0f, 0x4d281914)
            nutrients(70f, y + 267f, 945f, false)
            list(68f, y + 214f + macroHeight, 944f, false)
        }

        fun orbit() {
            gradient(0f, h, 0xff201639.toInt(), 0xff100c1a.toInt(), 0xff19102b.toInt())
            val y = bottom - 238f - macroHeight - listHeight
            val r = min(393f, (y - margin - 132f) * .5f)
            val cy = (margin + 45f + y) / 2f
            brand(65f, margin + 28f, white, solid = true)
            label(d.heading.uppercase(), 1010f, margin + 23f, 30f, violet, 650f, sans, Paint.Align.RIGHT, .09f)
            val glow = RadialGradient(540f, cy, r * 1.65f, 0xff7550c1.toInt(), 0x007550c1, Shader.TileMode.CLAMP)
            paint.shader = glow
            paint.alpha = 255
            c.drawPaint(paint)
            paint.shader = null
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 15f
            paint.strokeCap = Paint.Cap.ROUND
            paint.shader = LinearGradient(540f - r, cy, 540f + r, cy, 0xff8658ff.toInt(), 0xffefa6ff.toInt(), Shader.TileMode.CLAMP)
            c.drawCircle(540f, cy, r + 23, paint)
            paint.shader = null
            paint.style = Paint.Style.FILL
            picture(540f - r, cy - r, r * 2, r * 2, r)
            star(540f + r + 15, cy - r * .68f, 44f, chalk)
            star(540f - r - 65, cy + r * .4f, 28f, violet)
            label(d.title, 540f, y + 68, 72f, white, 960f, display, Paint.Align.CENTER, -.035f)
            label(d.energy + " " + d.unit, 540f, y + 203, 121f, violet, 958f, display, Paint.Align.CENTER, -.05f)
            nutrients(75f, y + 286f, 930f, true, true)
            list(110f, y + 238f + macroHeight, 860f, true)
        }

        fun receipt() {
            val pine = 0xff123e32.toInt()
            c.drawColor(pine)
            val y = bottom - 267f - macroHeight - listHeight
            val top = margin - 5f
            picture(60f, top, 960f, y - top + 155f, 48f, .45f)
            val paper = 0xfffff8de.toInt()
            paint.setShadowLayer(28f, 0f, 14f, 0x51000000)
            rect(114f, y, 852f, bottom - y, 4f, paper)
            paint.clearShadowLayer()
            for (i in 0..21) dot(134f + i * 38.7f, bottom, 19.5f, paper)
            logo.draw(c, 157f, y + 63f, 46f, pine, solid = true)
            label(d.heading.uppercase(), 922f, y + 63f, 31f, pine, 530f, mono, Paint.Align.RIGHT)
            for (i in 0..32) rect(158f + i * 23f, y + 90, 13f, 3f, 0f, pine)
            label(d.title, 157f, y + 163f, 59f, pine, 765f, display, spacing = -.025f)
            list(157f, y + 187f, 765f, false)
            val total = y + 238f + listHeight
            label("TOTAL", 157f, total, 36f, pine, 184f, mono)
            label(d.energy + " " + d.unit, 921f, total, 62f, pine, 570f, mono, Paint.Align.RIGHT)
            nutrients(157f, total + 75f, 772f, false)
        }
    }
}
