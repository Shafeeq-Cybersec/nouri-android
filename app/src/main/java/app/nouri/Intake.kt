package app.nouri

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.unit.*
import java.time.LocalDate

data class IngredientTotal(
    val name: String,
    val grams: Double,
    val facts: List<Double>,
    val meals: List<Entry>,
)

private val spaces = Regex(" +")

// Parts already describe the portion eaten. Scaling again would count the recipe twice.
fun ingredientIntake(entries: List<Entry>, end: LocalDate, days: Int): List<IngredientTotal> {
    val start = end.minusDays(days.toLong() - 1)
    return entries
        .asSequence()
        .filter { it.kind == Kind.Meal && it.day in start..end }
        .flatMap { meal ->
            meal.parts.asSequence().filter { it.name.isNotBlank() }.map { it to meal }
        }
        .groupBy { spaces.replace(it.first.name.trim(), " ").lowercase() }
        .values
        .map { group ->
            val parts = group.map { it.first }
            IngredientTotal(
                spaces.replace(parts.first().name.trim(), " "),
                parts.sumOf { it.grams },
                nutrientVector { m -> parts.sumOf { it.facts.getOrNull(m.ordinal) ?: 0.0 } },
                group.map { it.second }.distinctBy { it.id }.sortedByDescending { it.day },
            )
        }
        .sortedWith(
            compareByDescending<IngredientTotal> { it.meals.size }
                .thenByDescending { it.grams }
                .thenBy { it.name }
        )
}

@Composable
fun IngredientReport() {
    val b = journal
    val p = b.profile
    var days by rememberSaveable { mutableIntStateOf(7) }
    var query by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf("Weight") }
    var selected by rememberSaveable { mutableStateOf("") }
    val all = remember(b.entries, b.date, days) { ingredientIntake(b.entries, b.date, days) }
    val mealCount = remember(all) { all.flatMap { it.meals }.distinctBy { it.id }.size }
    val energy = if (p.joules) "Energy" else "Calories"
    fun amount(item: IngredientTotal) =
        when (sort) {
            "Meals" -> item.meals.size.toDouble()
            "Weight" -> item.grams
            else -> item.facts.first()
        }
    val visible =
        remember(all, query, sort) {
            all.filter { it.name.contains(query.trim(), true) }.sortedByDescending(::amount)
        }
    val max = visible.firstOrNull()?.let(::amount) ?: 0.0
    var limit by remember(query, days, sort) { mutableIntStateOf(20) }
    SheetTop("Ingredient intake")
    Choices(listOf("7 days", "14 days", "30 days"), "$days days") {
        days = it.substringBefore(" ").toInt()
        selected = ""
    }
    Glass(Modifier.fillMaxWidth(), tint = readable(mint)) {
        Txt(
            "${b.date.minusDays(days-1L).format(shortDate)}  –  ${b.date.format(shortDate)}",
            14,
            muted,
            semi,
        )
        Spacer(Modifier.height(5.dp))
        Txt("${all.size} ${if(all.size==1) "ingredient" else "ingredients"}", 27, ink, bold)
        Txt(
            "$mealCount ${if(mealCount==1)"meal" else "meals"} with recipe details",
            15,
            readable(mint),
            semi,
        )
    }
    if (all.isEmpty()) {
        Hint("Add ingredients to a recipe and save a serving in your diary to see it here.")
        Action("Build a recipe", Icons.Rounded.Restaurant, Modifier.fillMaxWidth()) {
            b.open(Panel.Recipe, b.newMeal())
        }
        return
    }
    Field("Find an ingredient", query) {
        query = it
        selected = ""
    }
    Choices(listOf("Meals", "Weight", energy), sort) { sort = it }
    Hint(
        "Tap an ingredient for its meals. Totals use recorded portions only. Missing values contribute zero."
    )
    if (visible.isEmpty()) Hint("No matching ingredient in these meals.")
    visible.take(limit).forEach { item ->
        val open = selected == item.name
        val color =
            if (sort == "Meals") readable(mint) else if (sort == "Weight") readable(sky) else accent
        val n = amount(item)
        Glass(
            Modifier.fillMaxWidth(),
            padding = 15,
            tint = if (open) color else Color.Transparent,
        ) {
            Column(Modifier.fillMaxWidth().clickable { selected = if (open) "" else item.name }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Txt(item.name, 17, ink, semi, Modifier.weight(1f))
                    Icon(
                        if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        "Meal details",
                        tint = color,
                    )
                }
                Txt(
                    "${item.meals.size} ${if(item.meals.size==1)"meal" else "meals"}   ·   ${item.grams.pretty()} g   ·   ${p.show(Metric.Energy,item.facts.first())} ${p.unit(Metric.Energy)}",
                    14,
                    muted,
                )
                Spacer(Modifier.height(9.dp))
                Meter(goalFraction(n, max), color)
            }
            AnimatedVisibility(
                open,
                enter =
                    if (p.reducedMotion) EnterTransition.None else expandVertically() + fadeIn(),
                exit = if (p.reducedMotion) ExitTransition.None else shrinkVertically() + fadeOut(),
            ) {
                Column {
                    Spacer(Modifier.height(12.dp))
                    foodMetrics
                        .drop(1)
                        .filter { it in macros || item.facts[it.ordinal] > 0 }
                        .forEach { m ->
                            Txt(
                                "${m.title}   ${item.facts[m.ordinal].pretty()} ${m.unit}",
                                15,
                                m.hue(),
                                semi,
                            )
                        }
                    Column(Modifier.testTag("ingredientList")) {
                        item.meals.forEach { meal ->
                            Cell(Icons.Rounded.Restaurant, meal.label, meal.day.format(shortDate)) {
                                b.edit(meal)
                            }
                        }
                    }
                }
            }
        }
    }
    if (limit < visible.size) Link("More ingredients") { limit += 20 }
}

val productLabels =
    mapOf(
        "brands" to "Brand",
        "ingredients_text" to "Ingredients",
        "allergens" to "Listed allergens",
        "quantity" to "Pack size",
        "serving_size" to "Serving size",
        "countries" to "Countries sold in",
        "labels" to "Labels",
        "traces" to "Traces",
    )

@Composable
fun ProductPreferences() {
    val b = journal
    val p = b.profile
    SheetTop("Barcode details")
    Hint(
        "Choose which details to include in notes for new Open Food Facts lookups. Name, brand, nutrition, pack size, serving size and product image are used for the preview."
    )
    Glass(Modifier.fillMaxWidth(), padding = 14) {
        productOptions.forEach { field ->
            SwitchLine(productLabels.getValue(field), field in p.productFields) { enabled ->
                val list = if (enabled) p.productFields + field else p.productFields - field
                b.configure(p.copy(productFields = list))
            }
        }
    }
    Hint(
        "Unavailable details are skipped. The watch list only checks visible text. Check the package for ingredients and allergens."
    )
    Link("Restore defaults") { b.configure(p.copy(productFields = defaultProductFields)) }
    Hint("Recent products and thumbnail images stay on this device for up to 30 days. Android may free this space earlier.")
    val context = androidx.compose.ui.platform.LocalContext.current
    Link("Clear barcode cache") {
        b.task("Clearing barcode cache") {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { ProductStore(context).clear() }
            b.message("Barcode cache cleared")
        }
    }
}
