package app.nouri

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.unit.*
import kotlin.math.*

// Read animation state in the draw phase. No per-frame layout or persistent idle ticker.
@Composable
fun risingLevel(fraction: Float): State<Float> {
    val level = fraction.coerceIn(0f, 1f)
    val reduced = journal.profile.reducedMotion
    val value = remember(reduced) { Animatable(if (reduced) level else 0f) }
    LaunchedEffect(level, reduced) {
        if (reduced) value.snapTo(level)
        else value.animateTo(level, tween(740, easing = FastOutSlowInEasing))
    }
    return value.asState()
}

@Composable
fun ripplePhase(key: Double): State<Float> {
    val reduced = journal.profile.reducedMotion
    val wave = remember { Animatable(1f) }
    LaunchedEffect(key, reduced) {
        if (!reduced) {
            wave.snapTo(0f)
            wave.animateTo(1f, tween(1620, easing = LinearEasing))
        } else wave.snapTo(1f)
    }
    return wave.asState()
}

internal class ButtonTouch(val source: MutableInteractionSource, val scale: Modifier)

@Composable
internal fun rememberButtonTouch(): ButtonTouch {
    val input = remember { MutableInteractionSource() }
    val down by input.collectIsPressedAsState()
    val scale =
        animateFloatAsState(
            if (down && !journal.profile.reducedMotion) .934f else 1f,
            spring(dampingRatio = .56f, stiffness = 550f),
            label = "Button press",
        )
    return ButtonTouch(
        input,
        Modifier.graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
        },
    )
}

@Composable
fun Modifier.glidingSelection(index: Int, count: Int, compact: Boolean): Modifier {
    val reduced = journal.profile.reducedMotion
    val target = index.coerceAtLeast(0).toFloat()
    val head =
        animateFloatAsState(target, if (reduced) snap() else spring(.76f, 370f), label = "Tab lens")
    val tail =
        animateFloatAsState(
            target,
            if (reduced) snap() else spring(.88f, 235f),
            label = "Tab reflection",
        )
    val c = accent
    val night = dark
    return this.drawBehind {
        val unit = size.width / (count + if (compact) 1.35f else 0f)
        val w = unit * if (compact) 2.35f else 1f
        val x = (head.value + tail.value) * .5f * unit
        val stretch = (unit * abs(head.value - tail.value) * .46f).coerceAtMost(w * .40f)
        val left = if (layoutDirection == LayoutDirection.Ltr) x else size.width - x - w
        val pos = Offset(left - stretch, stretch * .07f)
        val bounds = Size(w + 2 * stretch, size.height - stretch * .14f)
        val rounding = CornerRadius(bounds.height * .5f)
        val top = c.copy(alpha = if (night) .24f else .13f)
        drawRoundRect(
            Brush.verticalGradient(listOf(top, c.copy(alpha = .06f), c.copy(alpha = .15f))),
            pos,
            bounds,
            rounding,
        )
        drawRoundRect(
            Brush.linearGradient(
                listOf(Color.White.copy(alpha = .43f), c.copy(alpha = .08f), c.copy(alpha = .28f)),
                pos,
                pos + Offset(bounds.width, bounds.height),
            ),
            pos,
            bounds,
            rounding,
            style = Stroke(.8.dp.toPx()),
        )
    }
}

@Composable
fun Modifier.prismaticEdge(tone: Color): Modifier {
    val night = dark
    return this.drawBehind {
        val light = Offset(size.width * .22f, -2.dp.toPx())
        drawRect(
            Brush.radialGradient(
                listOf(tone.copy(alpha = if (night) .38f else .17f), Color.Transparent),
                light,
                size.width * .34f,
            )
        )
        val end = Offset(size.width * .65f, 0f)
        drawLine(
            Brush.horizontalGradient(
                listOf(Color.Transparent, tone, Color.White, tone, Color.Transparent),
                0f,
                end.x,
            ),
            Offset.Zero,
            end,
            3.dp.toPx(),
        )
    }
}

private fun DrawScope.liquid(
    width: Float,
    level: Float,
    amplitude: Float,
    phase: Float,
    tint: Color,
    night: Boolean,
) {
    val h = size.height
    val y = h * (1f - level)
    repeat(2) { plane ->
        val shift = phase * 6.283f + plane * 2.7f
        val a = amplitude * (1.6f - phase * .85f) * (if (plane == 0) 1.1f else .74f)
        val wave = Path()
        val dy = sin(shift) * a
        wave.moveTo(0f, y + dy)
        val step = width / 3f
        repeat(3) { i ->
            val start = i * step
            val direction = if (i % 2 == 0) 1f else -1f
            val slope = cos(shift) * a * 1.52f * direction
            wave.cubicTo(
                start + step * .35f,
                y + dy * direction + slope,
                start + step * .65f,
                y - dy * direction + slope,
                start + step,
                y - dy * direction,
            )
        }
        val edge = if (plane == 0) tint else lerp(tint, Color.White, .46f)
        drawPath(
            wave,
            edge.copy(alpha = if (night) .68f else .5f),
            style = Stroke(if (plane == 0) 1.dp.toPx() else .65.dp.toPx()),
        )
        wave.lineTo(width, h)
        wave.lineTo(0f, h)
        wave.close()
        val light = if (night) .44f else .23f
        drawPath(
            wave,
            Brush.verticalGradient(
                listOf(
                    tint.copy(alpha = if (plane == 0) light * .7f else light),
                    tint.copy(alpha = .08f),
                ),
                y,
                h + 1f,
            ),
        )
    }
}

fun DrawScope.drawVessel(r: Float, tint: Color, level: Float, phase: Float, night: Boolean) {
    val core = if (night) Color(0xFF101121) else Color.White
    val point = center - Offset(r * .6f, r * .8f)
    drawCircle(
        Brush.radialGradient(
            listOf(lerp(core, tint, .53f), lerp(core, tint, .055f), core),
            point,
            r * 1.75f,
        ),
        r,
    )
    val glass = Path().apply { addOval(Rect(center, r)) }
    if (level > 0)
        clipPath(glass) {
            val actual = .5f + (level - .5f) * r / center.y
            liquid(size.width, actual, r * .09f, phase, tint, night)
            drawCircle(
                Brush.radialGradient(listOf(core.copy(alpha = .79f), Color.Transparent), center, r),
                r,
            )
        }
    drawCircle(
        Brush.linearGradient(
            listOf(Color.White.copy(alpha = .62f), Color.Transparent, tint.copy(alpha = .7f))
        ),
        r,
        style = Stroke(.8.dp.toPx()),
    )
    drawArc(
        Brush.linearGradient(listOf(Color.White.copy(alpha = .72f), Color.Transparent)),
        205f,
        74f,
        false,
        center - Offset(r * .91f, r * .91f),
        Size(r * 1.82f, r * 1.82f),
        style = Stroke(1.3.dp.toPx(), cap = StrokeCap.Round),
    )
}

@Composable
fun Modifier.waterSurface(level: Float, amount: Double): Modifier {
    val progress = risingLevel(level)
    val wave = ripplePhase(amount)
    val night = dark
    val bg = if (night) Color(0xFF081827) else Color(0xFFE6F6FF)
    val tone = if (night) Color(0xFF2794FF) else Color(0xFF389AE2)
    return this.background(bg).drawBehind {
        val h = size.height
        val w = size.width
        val fill = progress.value
        val phase = wave.value
        val origin = Offset(h * .44f, h * .65f)
        drawRect(
            Brush.radialGradient(
                listOf(sky.copy(alpha = .31f), Color.Transparent),
                origin,
                h * 1.22f,
            )
        )
        if (fill > 0f) {
            liquid(w, fill, min(.12f, min(fill, 1f - fill)) * h, phase, tone, night)
            repeat(10) { i ->
                val x =
                    w * (.50f + .29f * ((i * 37) % 11) / 10f) + h * .04f * sin(phase * 6.28f + i)
                val y = h * (1f - fill * ((.11f + (i * 13 % 11) * .077f + phase) % 1f))
                val r = (1 + i % 4 * .62f).dp.toPx()
                val alpha = ((1f - y / h) * 4).coerceIn(0f, 1f)
                drawCircle(
                    Brush.radialGradient(
                        listOf(
                            Color.White.copy(alpha = .55f * alpha),
                            sky.copy(alpha = .18f * alpha),
                        ),
                        Offset(x - r * .45f, y - r * .4f),
                        r * 1.7f,
                    ),
                    r,
                    Offset(x, y),
                )
            }
            drawRect(
                Brush.horizontalGradient(
                    listOf(bg.copy(alpha = .26f), bg.copy(alpha = .52f), Color.Transparent),
                    0f,
                    w * .68f,
                )
            )
        }
        if (phase < 1f && level > 0f)
            drawCircle(
                sky.copy(alpha = .56f * (1 - phase)),
                h * (.34f + phase),
                Offset(w - 36.dp.toPx(), h * .5f),
                style = Stroke(1.6.dp.toPx()),
            )
    }
}
