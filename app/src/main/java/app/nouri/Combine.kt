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

@Composable
fun CombineMeals() {
    val b = journal
    val group = b.route?.text.orEmpty()
    val entries = b.dayRows.filter { it.kind == Kind.Meal && it.group == group }
    var selected by remember { mutableStateOf(entries.map { it.id }.toSet()) }
    val chosen = entries.filter { it.id in selected }
    var name by rememberSaveable { mutableStateOf("") }
    SheetTop("Combine meals")
    Hint("Replace selected items with one entry. Their calories and nutrients are added together.")
    Field("New meal name", name) { name = it }
    entries.forEach { row ->
        SwitchLine(row.label, row.id in selected) { checked ->
            selected = if (checked) selected + row.id else selected - row.id
        }
    }
    val picture = chosen.firstOrNull { it.photo.isNotEmpty() }?.photo.orEmpty()
    if (chosen.count { it.photo.isNotEmpty() } > 1)
        Hint("The first photo stays on the meal. Other photos move to your photo diary.")
    Txt(
        "${chosen.value(Metric.Energy).pretty()} kcal  ·  ${chosen.observation(Metric.Protein).display(b.profile, Metric.Protein)} g protein",
        16,
        ink,
        semi,
    )
    Action(
        "Combine selected",
        Icons.Rounded.Layers,
        Modifier.fillMaxWidth(),
        enabled = chosen.size >= 2 && name.isNotBlank(),
    ) {
        val result =
            Entry(
                Kind.Meal,
                b.date,
                name.trim(),
                nutrients = nutrientVector { chosen.value(it) },
                known = chosen.map { it.known }.reduce { a, b -> a intersect b },
                source = "Combined meal",
                parts = chosen.map { Portion(it.label, it.grams, it.nutrients, it.known) },
                grams = chosen.sumOf { it.grams },
                group = group,
                note =
                    chosen.joinToString("\n") {
                        it.label + if (it.note.isNotBlank()) " — ${it.note}" else ""
                    },
                photo = picture,
            )
        val photos =
            chosen
                .filter { it.photo.isNotBlank() && it.photo != picture }
                .map { it.fresh(it.day, Kind.Photo) }
        b.commit(photos + result, chosen)
        b.done()
        b.message("Combined ${chosen.size} items") { b.commit(chosen, photos + result) }
    }
}
