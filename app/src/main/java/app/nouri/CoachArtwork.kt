package app.nouri

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// The reference artwork mixes channels in sRGB. Compose's perceptual lerp shifts saturated accents.
internal fun coachMix(start: Color, end: Color, t: Float): Color = Color(
    start.red + (end.red - start.red) * t,
    start.green + (end.green - start.green) * t,
    start.blue + (end.blue - start.blue) * t,
)

@Composable
private fun forkPath(): Path {
    val data = stringResource(R.string.nouri_fork_path)
    return remember(data) { PathParser().parsePathString(data).toPath() }
}

@Composable
internal fun CoachMark() {
    val color = accent
    val fork = forkPath()
    Canvas(Modifier.size(24.dp)) {
        scale(size.width / 180f, pivot = Offset.Zero) { drawPath(fork, color) }
    }
}

// Keep the same 150-unit artwork as the design. The outlines never depend on theme or diary state.
private val contours by lazy {
    List(48) { i ->
        val k = i / 47f
        Path().apply {
            for (j in 0..180) {
                val t = PI * j / 90
                val radius = 42 + 24 * k + 6.6 * sin(3 * (t + k * 1.05) - 3 * k) +
                    3.9 * cos(2 * t + 2 * k) + 3.7 * sin(4 * t + k * 2.2)
                val x = (radius * cos(t)).toFloat()
                val y = (radius * sin(t)).toFloat()
                if (j == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }
    }
}

@Composable
internal fun CoachEmblem(modifier: Modifier) {
    val tone = accent
    val hue = swatches[journal.profile.accent]
    val night = dark
    val fork = forkPath()
    Spacer(modifier.drawWithCache {
        val threads = contours.mapIndexed { i, outline ->
            val k = i / 47f
            outline to Brush.linearGradient(
                listOf(.09f + .42f*k, .72f - .47f*k, .058f + .18f*k, .94f - .6f*k, .1f + .7f*k)
                    .map { tone.copy(alpha = it) }, Offset(-70f, -55f), Offset(66f, 65f))
        }
        val symbol = if (night) Brush.linearGradient(listOf(Color.White, coachMix(tone, Color.White, .47f), tone),
            Offset(20f, 0f), Offset(145f, 180f)) else SolidColor(tone)
        fun halo(r: Float, strength: Float) = Brush.radialGradient(
            listOf(hue.copy(alpha = strength), hue.copy(alpha = strength*.38f), hue.copy(alpha = 0f)),
            Offset.Zero, r)
        val outside = halo(84f, if (night) .145f else .23f)
        val inside = halo(66f, if (night) .095f else .13f)
        onDrawBehind {
            translate(center.x, center.y) {
                scale(size.minDimension / 150f, pivot = Offset.Zero) {
                    drawCircle(outside, 135f, Offset.Zero)
                    drawCircle(inside, 66f, Offset.Zero)
                    threads.forEach { (outline, gradient) -> drawPath(outline, gradient, style = Stroke(.52f)) }
                    translate(-23.5f, -23.5f) {
                        scale(47f / 180f, pivot = Offset.Zero) { drawPath(fork, symbol) }
                    }
                }
            }
        }
    })
}

@Composable
internal fun CoachGlasses(count: Int, fraction: Float) {
    val blue = waterBlue
    val night = dark
    val glass = remember { PathParser().parsePathString(
        "M1 3 Q1 1 3 1 H31 Q33 1 33 3 L29 44 Q28.8 47 26 47 H8 Q5 47 4.8 44Z").toPath() }
    Canvas(Modifier.fillMaxWidth().height(49.dp)) {
        val pitch = size.width / count
        val zoom = minOf(pitch / 40f, size.height / 48f)
        repeat(count) { i ->
            val level = (fraction * count - i).coerceIn(0f, 1f)
            translate((i + .5f)*pitch - zoom*17, center.y - 24*zoom) {
                scale(zoom, pivot = Offset.Zero) {
                    drawPath(glass, blue.copy(alpha = if (level > 0) .105f else .038f))
                    if (level > 0) clipPath(glass) {
                        val y = 47f - level * 37f
                        val water = Path().apply {
                            moveTo(0f, y)
                            cubicTo(12f, y - 6, 23f, y + 6, 34f, y - 1)
                            lineTo(34f, 49f); lineTo(0f, 49f); close()
                        }
                        drawPath(water, blue.copy(alpha = .5f))
                        val wave = Path().apply {
                            moveTo(0f, y + 1)
                            cubicTo(12f, y + 8, 23f, y - 3, 34f, y + 1)
                            lineTo(34f, 49f); lineTo(0f, 49f); close()
                        }
                        drawPath(wave, Brush.verticalGradient(
                            listOf(blue, if (night) Color(0xFF278CEF) else Color(0xFF1C80BB)), y, 48f))
                        if (level > .65f) {
                            drawCircle(Color(0xFFB5E8FF), 1.25f, Offset(10f, y+10))
                            drawCircle(Color(0xFFB5E8FF), 1.1f, Offset(19f, y+21))
                            drawCircle(Color(0xFFB5E8FF), .8f, Offset(15f, y+15))
                        }
                    }
                    drawPath(glass, blue.copy(alpha = if (level > 0) .87f else .37f), style = Stroke(1.5f))
                }
            }
        }
    }
}
