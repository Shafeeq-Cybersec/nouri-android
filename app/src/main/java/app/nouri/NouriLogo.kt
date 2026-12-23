package app.nouri

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import androidx.core.graphics.PathParser
import androidx.core.graphics.withSave

/** Shared Ocean Fork artwork for previews and full-resolution exports. */
internal class NouriLogo(context: Context) {
    private val fork = requireNotNull(PathParser.createPathFromPathData(context.getString(R.string.nouri_fork_path)))
    private val wordmark = requireNotNull(PathParser.createPathFromPathData(context.getString(R.string.nouri_wordmark_path))).apply {
        fillType = Path.FillType.EVEN_ODD
    }
    private val ocean = context.getColor(R.color.nouri_ocean)

    // On pale paper use blue. Keep the template's contrasting ink on photos, dark cards and stickers.
    fun draw(canvas: Canvas, left: Float, baseline: Float, size: Float, ink: Int,
        solid: Boolean = false, shadow: Int = 0) {
        val brush = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (solid && Color.luminance(ink) < .5f) ocean else ink
            if (shadow != 0) setShadowLayer(size * .18f, 0f, size * .055f, shadow)
        }
        // The outlined name has its baseline at y=124 in the 149-unit design grid.
        canvas.withSave {
            translate(left, baseline)
            scale(size / 149f, size / 149f)
            translate(0f, -124f)
            withSave {
                translate(-1f, -5.5f)
                scale(.84f, .84f)
                drawPath(fork, brush)
            }
            translate(191f, 0f)
            drawPath(wordmark, brush)
        }
    }
}
