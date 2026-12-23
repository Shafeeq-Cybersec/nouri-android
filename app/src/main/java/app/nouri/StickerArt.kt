package app.nouri

import androidx.core.graphics.withSave

import androidx.core.graphics.createBitmap

import android.content.Context
import android.graphics.*
import kotlin.math.min
import kotlin.math.roundToInt

internal enum class StickerStyle { Pop, Minimal, Ring, Ticket }

// Render just the transparent artwork. Clipboard and sticker-only exports always use this layer.
internal class StickerArtist(context: Context) {
    private val identity = NouriLogo(context)
    private val heavy = context.resources.getFont(R.font.inter_700)
    private val display = context.resources.getFont(R.font.dmsans_700)

    fun render(style: StickerStyle, data: CardDetails, brand: Boolean, darkInk: Boolean, width: Int = 1080): Bitmap {
        val macros = data.macros
        val height = when (style) {
            StickerStyle.Pop -> 646 - (if (macros.isEmpty()) 155 else 0) - (if (!brand) 96 else 0)
            StickerStyle.Minimal -> 310 + (if (brand) 103 else 0) + (if (macros.isEmpty()) 0 else 110)
            StickerStyle.Ring -> 1080
            StickerStyle.Ticket -> 580
        }
        val out = createBitmap(width, width * height / 1080)
        val c = Canvas(out)
        c.scale(width / 1080f, width / 1080f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
        val ink = if (darkInk) 0xff191522.toInt() else Color.WHITE
        val shadow: Int = if (darkInk) 0x66ffffff else 0x99000000.toInt()
        val purple = 0xffa36eff.toInt()
        val chipColors = intArrayOf(0xff98f3d2.toInt(), 0xff8ed3ff.toInt(), 0xffffc085.toInt())
        fun text(value: String, x: Float, y: Float, size: Float, maxWidth: Float,
            color: Int = ink, italic: Boolean = false, bold: Boolean = false, shade: Boolean = false) {
            paint.typeface = if (bold) heavy else display
            paint.textSize = size
            paint.textSkewX = if (italic) -.19f else 0f
            paint.letterSpacing = if (italic) -.065f else -.028f
            paint.isFakeBoldText = bold
            paint.textAlign = Paint.Align.CENTER
            paint.color = color
            paint.textSize *= min(1f, maxWidth / paint.measureText(value))
            if (shade) paint.setShadowLayer(18f, 0f, 6f, shadow)
            c.drawText(value, x, y, paint)
            paint.clearShadowLayer()
        }
        fun logo(x: Float, y: Float, color: Int = ink) {
            if (brand) identity.draw(c, x - 33, y + 21, 66f, color,
                shadow = if (style == StickerStyle.Ticket) 0 else shadow)
        }
        fun energy(center: Float, baseline: Float, widthPx: Float, point: Float, color: Int, scale: Float) {
            // One common scale keeps both baselines and the unit in proportion for kJ and partial values.
            paint.typeface = heavy
            paint.textSize = point
            paint.letterSpacing = -.065f
            paint.isFakeBoldText = true
            val number = paint.measureText(data.energy)
            val unit = paint.measureText(data.unit) * scale
            val shrink = min(1f, widthPx / (number + unit + 35))
            val gap = 35 * shrink
            val shade = style != StickerStyle.Ticket
            text(data.energy, center - (unit * shrink + gap) / 2, baseline, point * shrink, widthPx,
                color, italic = true, bold = true, shade = shade)
            text(data.unit, center + (number * shrink + gap) / 2, baseline, point * shrink * scale, widthPx,
                color, italic = true, bold = true, shade = shade)
        }
        fun details(y: Float, color: Int, widthPx: Float) {
            if (macros.isEmpty()) return
            val line = macros.joinToString("   ·   ") { (label, amount) -> amount + " " + label.lowercase() }
            text(line, 540f, y, 53f, widthPx, color, shade = style != StickerStyle.Ticket)
        }
        when (style) {
            StickerStyle.Pop -> {
                if (!brand) c.translate(0f, -96f)
                c.withSave {
                    c.rotate(-3.2f, 540f, 320f)
                    logo(112f, 73f)
                    energy(518f, 354f, 949f, 318f, ink, .63f)
                    paint.color = purple
                    c.drawPath(Path().apply {
                        moveTo(100f, 438f)
                        cubicTo(286f, 389f, 871f, 359f, 986f, 406f)
                        quadTo(1028f, 424f, 969f, 433f)
                        cubicTo(737f, 410f, 356f, 433f, 124f, 457f)
                        quadTo(82f, 456f, 100f, 438f)
                    }, paint)
                    val widths = floatArrayOf(353f, 330f, 262f)
                    var x = 48f
                    macros.forEachIndexed { i, (name, value) ->
                        val w = widths[i]
                        paint.color = chipColors[i]
                        c.drawRoundRect(x, 485f, x + w, 595f, 55f, 55f, paint)
                        text(value + " " + name.lowercase(), x + w / 2, 556f, 50f, w - 46f, 0xff101116.toInt())
                        x += w + 19f
                    }
                }
            }
            StickerStyle.Minimal -> {
                logo(432f, 63f)
                val baseline = if (brand) 365f else 262f
                energy(518f, baseline, 963f, 305f, ink, .53f)
                details(baseline + 104, ink, 972f)
            }
            StickerStyle.Ring -> {
                paint.shader = LinearGradient(100f, 100f, 930f, 930f, purple, 0xffd2acff.toInt(), Shader.TileMode.CLAMP)
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 84f
                c.drawCircle(540f, 540f, 470f, paint)
                paint.shader = null
                paint.style = Paint.Style.FILL
                if (!brand && macros.isEmpty()) c.translate(0f, -28f)
                logo(435f, 246f)
                text(data.energy, 520f, 575f, 329f, 756f, ink, italic = true, bold = true, shade = true)
                text(data.unit, 535f, 726f, 171f, 580f, ink, italic = true, bold = true, shade = true)
                details(826f, ink, 553f)
            }
            StickerStyle.Ticket -> {
                val paper = if (darkInk) 0xff1d152b.toInt() else 0xfffff6e6.toInt()
                val print = if (darkInk) Color.WHITE else 0xff16121d.toInt()
                paint.color = paper
                c.drawPath(Path().apply {
                    moveTo(37f, 42f)
                    lineTo(1043f, 42f)
                    for (i in 0..8) quadTo(988f, 69.5f + 55 * i, 1043f, 97f + 55 * i)
                    lineTo(37f, 537f)
                    for (i in 0..8) quadTo(92f, 509.5f - 55 * i, 37f, 482f - 55 * i)
                    close()
                }, paint)
                logo(430f, 115f, print)
                energy(517f, if (brand) 364f else if (macros.isEmpty()) 377f else 330f, 811f, 241f, print, .58f)
                details(466f, print, 820f)
            }
        }
        return out
    }
}

// The editor and the exported photo share this center crop and shading.
// Editor controls, selection outlines and rounded screen corners live outside the artwork.
internal fun Canvas.drawMealBackdrop(photo: Bitmap, w: Float, h: Float) {
    val scale = maxOf(w / photo.width, h / photo.height)
    val left = (w - photo.width * scale) / 2f
    val top = (h - photo.height * scale) / 2f
    val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    drawBitmap(photo, null, RectF(left, top, w - left, h - top), paint)
    paint.shader = LinearGradient(0f, 0f, 0f, h,
        intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, 0x42000000, 0x24000000),
        floatArrayOf(0f, .47f, .82f, 1f), Shader.TileMode.CLAMP)
    drawRect(0f, 0f, w, h, paint)
}

internal data class StickerPhoto(
    val photo: Bitmap, val viewWidth: Int, val viewHeight: Int, val stickerBounds: Rect,
) {
    fun render(sticker: Bitmap): Bitmap {
        val width = 1080
        val height = (width.toFloat() * viewHeight / viewWidth).roundToInt().coerceAtLeast(1)
        val output = createBitmap(width, height)
        Canvas(output).apply {
            drawColor(0xff19181e.toInt())
            scale(width.toFloat() / viewWidth, height.toFloat() / viewHeight)
            drawMealBackdrop(photo, viewWidth.toFloat(), viewHeight.toFloat())
            drawBitmap(sticker, null, stickerBounds, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        }
        return output
    }
}
