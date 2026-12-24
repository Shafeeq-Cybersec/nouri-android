package app.nouri

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import kotlin.math.*

internal data class RulerScale(val height: Boolean, val imperial: Boolean) {
    val unit = if (height) (if (imperial) "in" else "cm") else if (imperial) "lb" else "kg"
    val range = if (height) 120.0..230.0 else 30.0..250.0
    private val factor = if (!imperial) 1.0 else if (height) 1 / 2.54 else 2.20462262
    val step = if (height) (if (imperial) .5 else 1.0) else .1
    val major = if (height) (if (imperial) 4 else 5) else 10
    fun display(value: Double) = (value * factor * 10).roundToInt() / 10.0
    fun canonical(value: Double) = value / factor
    fun label(value: Double): String {
        val shown = display(value)
        return if (height && imperial) "${(shown / 12).toInt()}′ ${(shown % 12).pretty()}″"
            else "${shown.pretty()} $unit"
    }
}

@Composable
internal fun PlanRuler(height: Boolean, imperial: Boolean, value: Double, toggle: (Boolean) -> Unit,
                       update: (Double) -> Unit) {
    val scale = RulerScale(height, imperial)
    val shown = scale.display(value)
    val step = scale.step
    val major = scale.major
    val spacing = with(LocalDensity.current) { (if (height) 14.dp else 7.dp).toPx() }
    val line = planBlue
    val type = muted
    val view = LocalView.current
    val label = scale.label(value)
    val position = (shown / step).toFloat()
    var edit by rememberSaveable { mutableStateOf(false) }
    var draft by rememberSaveable { mutableStateOf("") }
    var feet by rememberSaveable { mutableStateOf("") }
    val splitHeight = height && imperial
    val paint = remember(type, view) {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textSize = view.resources.displayMetrics.density * 13
            textAlign = android.graphics.Paint.Align.CENTER
            color = type.toArgb()
        }
    }
    fun move(tick: Float) {
        val next = scale.canonical(tick.roundToInt() * step).coerceIn(scale.range)
        if (scale.display(next) != shown) {
            update(next)
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.widthIn(max = 228.dp)) {
            ChoiceStrip(if (height) listOf("cm", "ft / in") else listOf("kg", "lb"),
                if (imperial) 1 else 0, pills = true) { toggle(it == 1) }
        }
        Spacer(Modifier.height(35.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            IconButton({ move(position - 1) }, Modifier.background(line.copy(.12f), CircleShape),
                enabled = value > scale.range.start) {
                Icon(Icons.Rounded.Remove, "Decrease", tint = line)
            }
            Column(Modifier.testTag("planValue").weight(1f).clip(CircleShape).clickable {
                feet = (shown / 12).toInt().toString()
                draft = (if (splitHeight) shown % 12 else shown).pretty()
                edit = true
            }.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Txt(label, 44, ink, bold, Modifier.fillMaxWidth(), center = true, fit = true)
                Txt("Tap to enter", 13, line, semi)
            }
            IconButton({ move(position + 1) }, Modifier.background(line.copy(.12f), CircleShape),
                enabled = value < scale.range.endInclusive) {
                Icon(Icons.Rounded.Add, "Increase", tint = line)
            }
        }
        Spacer(Modifier.height(26.dp))
        key(scale) {
            var drag by remember { mutableFloatStateOf(position) }
            val state = rememberDraggableState { delta ->
                drag = (drag - delta / spacing).coerceIn(
                    (scale.display(scale.range.start) / step).toFloat(),
                    (scale.display(scale.range.endInclusive) / step).toFloat())
                move(drag)
            }
            Canvas(Modifier.fillMaxWidth().height(112.dp).testTag("planRuler")
                .semantics {
                    contentDescription = "Measurement"
                    stateDescription = label
                    progressBarRangeInfo = ProgressBarRangeInfo(shown.toFloat(),
                        scale.display(scale.range.start).toFloat()..scale.display(scale.range.endInclusive).toFloat())
                    setProgress { move((it / step).toFloat()); true }
                }.draggable(state, Orientation.Horizontal, onDragStarted = { drag = position })) {
                val count = (center.x / spacing).toInt() + 1
                val mid = position.roundToInt()
                for (i in mid - count..mid + count) {
                    if (scale.canonical(i * step) !in scale.range) continue
                    val x = center.x + (i - position) * spacing
                    val alpha = (1 - abs(x - center.x) / center.x).coerceIn(0f, 1f).pow(.55f)
                    val big = i % major == 0
                    val heightPx = (if (big) 44.dp else if (i % 5 == 0) 31.dp else 21.dp).toPx()
                    drawLine(type.copy(alpha * if (big) .95f else .57f),
                        Offset(x, 61.dp.toPx() - heightPx), Offset(x, 61.dp.toPx()),
                        if (big) 2.dp.toPx() else 1.dp.toPx(), StrokeCap.Round)
                    if (big) drawIntoCanvas {
                        paint.alpha = (alpha * 255).toInt()
                        it.nativeCanvas.drawText((i * step).pretty(), x, 88.dp.toPx(), paint)
                    }
                }
                drawLine(line, Offset(center.x, 6.dp.toPx()), Offset(center.x, 65.dp.toPx()),
                    3.5.dp.toPx(), StrokeCap.Round)
                drawCircle(line, 4.dp.toPx(), Offset(center.x, 6.dp.toPx()))
            }
        }
        Txt("Slide the scale to adjust", 14, muted)
    }
    if (edit) {
        val total = draft.validAmount()?.let { raw ->
            if (!splitHeight) raw
            else feet.toIntOrNull()?.takeIf { raw < 12.0 }?.let { it * 12.0 + raw }
        }
        val entered = total?.let(scale::canonical)
        AlertDialog(
            onDismissRequest = { edit = false },
            title = { Txt(if (height) "Enter height" else "Enter weight", 21, ink, bold) },
            text = {
                Column {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (splitHeight) Field("Feet", feet, true, Modifier.weight(1f).testTag("planFeet")) {
                            if (it.length <= 1 && it.all(Char::isDigit)) feet = it
                        }
                        Field(if (splitHeight) "Inches" else "Value (${scale.unit})", draft, true,
                            Modifier.weight(1f).testTag("planNumber")) { draft = it }
                    }
                    if (splitHeight && draft.amount() >= 12) Txt("Inches must be below 12.", 13, readable(rose))
                    if (entered != null && entered !in scale.range)
                        Txt("Enter a value between ${scale.label(scale.range.start)} and ${scale.label(scale.range.endInclusive)}.", 13, readable(rose))
                }
            },
            confirmButton = {
                TextButton({
                    if (entered != null && entered in scale.range) {
                        if (shown != total) update(entered)
                        edit = false
                    }
                }, enabled = entered != null && entered in scale.range) { Text("Done") }
            },
            dismissButton = { TextButton({ edit = false }) { Text("Cancel") } },
        )
    }
}
