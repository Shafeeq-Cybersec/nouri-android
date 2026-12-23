package app.nouri

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.*
import java.util.Locale

// Keep editable quantities more precise than the rounded nutrition summary.
fun Double.inputText() = String.format(Locale.US, "%.6f", this).trimEnd('0').trimEnd('.')

private fun servingTerm(raw: String): Double? {
    val text = raw.trim()
    val fraction = Regex("""(?:(\d+)\s+)?(\d+)\s*/\s*(\d+)""").matchEntire(text)
    if (fraction != null) {
        val (whole, top, bottom) = fraction.destructured
        val divisor = bottom.toDoubleOrNull()?.takeIf { it > 0 } ?: return null
        return (whole.toDoubleOrNull() ?: 0.0) + top.toDouble() / divisor
    }
    if (!text.matches(Regex("""(?:\d+(?:\.\d*)?|\.\d+)"""))) return null
    return text.toDoubleOrNull()
}

fun servings(text: String): Double? {
    if (text.length !in 1..70) return null
    val normalized =
        text.replace(',', '.').replace("½", " 1/2").replace("¼", " 1/4").replace("¾", " 3/4")
    var total = 0.0
    for (term in normalized.split('+')) {
        var part = 1.0
        for (factor in term.split('x', 'X', '×', '*')) {
            part *= servingTerm(factor) ?: return null
        }
        total += part
    }
    return total.takeIf { it.isFinite() && it in 0.000001..999999.0 }
}

@Composable
fun PortionTools(scale: String, grams: String, change: (String) -> Unit) {
    var mode by rememberSaveable { mutableStateOf("Servings") }
    var expression by rememberSaveable { mutableStateOf("") }
    var weight by rememberSaveable { mutableStateOf("") }
    var show by rememberSaveable { mutableStateOf(false) }
    Link(if (show) "Close calculator" else "Calculate portion") { show = !show }
    if (show) {
        Glass(Modifier.fillMaxWidth(), padding = 14, tint = accent) {
            Choices(listOf("Servings", "Grams", "Ounces"), mode) { mode = it }
            Spacer(Modifier.height(10.dp))
            val value =
                if (mode == "Servings") {
                    Field("Portion expression", expression) { expression = it.take(70) }
                    Hint("Try 1 1/2, 2 × 3/4 or 1 + ½.")
                    servings(expression)
                } else {
                    Field(if (mode == "Grams") "Grams eaten" else "Ounces eaten", weight, true) {
                        weight = it
                    }
                    if (grams.amount() <= 0) Hint("Enter grams per serving above first.")
                    (weight.amount() * (if (mode == "Ounces") 28.349523125 else 1.0) /
                            grams.amount())
                        .takeIf { it.isFinite() && it in 0.000001..999999.0 }
                }
            Spacer(Modifier.height(10.dp))
            Action(
                if (value == null) "Apply portion" else "Use ${value.inputText()} servings",
                Icons.Rounded.Check,
                Modifier.fillMaxWidth(),
                enabled = value != null,
            ) {
                if (value != null) {
                    change(value.inputText())
                    show = false
                }
            }
        }
    } else if (grams.amount() > 0 && scale.amount() > 0)
        Hint("Total portion  ·  ${(grams.amount()*scale.amount()).pretty()} g")
}

data class TextPlan(val sets: List<Lift>, val invalid: List<Int>)

private val exerciseLine =
    Regex(
        """(.+?)\s+(\d{1,2})\s*[x×]\s*(\d{1,3})\s*(?:(?:@|at)\s*(\d+(?:[.,]\d+)?)\s*(kg|lbs?))?""",
        RegexOption.IGNORE_CASE,
    )

fun readSets(text: String): TextPlan {
    val lifts = mutableListOf<Lift>()
    val errors = mutableListOf<Int>()
    text.lines().forEachIndexed { index, line ->
        if (line.isBlank()) return@forEachIndexed
        val match = exerciseLine.matchEntire(line.trim())?.groupValues
        val count = match?.get(2)?.toIntOrNull() ?: 0
        val reps = match?.get(3)?.toIntOrNull() ?: 0
        val weight = match?.get(4)?.replace(',', '.')?.toDoubleOrNull() ?: 0.0
        if (
            match == null ||
                count !in 1..20 ||
                reps < 1 ||
                weight !in 0.0..9999.0 ||
                lifts.size + count > 100
        ) {
            errors += index + 1
        } else {
            val load = if (match[5].startsWith("lb", true)) weight / 2.20462262 else weight
            repeat(count) { lifts += Lift(match[1].trim(), reps, load) }
        }
    }
    return TextPlan(lifts, errors)
}

@Composable
fun ImportSets(append: (List<Lift>) -> Unit) {
    var show by rememberSaveable { mutableStateOf(false) }
    var notes by rememberSaveable { mutableStateOf("") }
    Link(if (show) "Close text entry" else "Paste exercises") { show = !show }
    if (show) {
        Hint(
            "One exercise per line, up to 20 sets each and 100 in total. Include kg or lb with weights."
        )
        Field("Exercises", notes, lines = 5) { notes = it }
        if (notes.isBlank())
            Link("Try an example") { notes = "Squat 3 x 8\nHammer curl 2 x 12 @ 8 kg" }
        val data = remember(notes) { readSets(notes) }
        if (data.invalid.isNotEmpty())
            Txt(
                "Check lines ${data.invalid.joinToString()}. Example: Squat 3 x 8",
                14,
                readable(gold),
            )
        Action(
            "Add ${data.sets.size} sets",
            Icons.Rounded.Add,
            Modifier.fillMaxWidth(),
            false,
            data.invalid.isEmpty() && data.sets.isNotEmpty(),
        ) {
            append(data.sets)
            notes = ""
            show = false
        }
    }
}
