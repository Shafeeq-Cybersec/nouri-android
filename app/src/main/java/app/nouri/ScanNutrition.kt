package app.nouri

import kotlin.math.min

internal enum class ScanSource(val label: String) {
    Model("AI estimate"),
    Library("USDA"),
    Recipe("Recipe estimate"),
    Personal("Your food"),
}

internal fun Entry.scanSource() =
    when {
        source.startsWith("USDA FoodData Central") -> ScanSource.Library
        source.startsWith("Nouri recipe estimate") -> ScanSource.Recipe
        else -> ScanSource.Personal
    }

// Only equivalent names belong here. A fuzzy search is fine for a picker, but
// shouldn't silently replace "paneer biryani" with chicken biryani.
private fun scanTitle(name: String): String {
    val key = searchKey(name).replace(Regex("\\b(dosai|dosas|dosha|thosai)\\b"), "dosa")
    return when (key) {
        "dosa",
        "cone dosa",
        "plain cone dosa",
        "plain rice dosa",
        "rice dosa",
        "crispy dosa",
        "plain dosa crepe",
        "dosa crepe",
        "dosa plain",
        "dosa south indian crepe" -> "plain dosa"
        "dosa with potato filling",
        "masala dosa with potato filling",
        "dosa with filling",
        "dosa with potato masala",
        "potato masala dosa",
        "filled dosa",
        "dosa masala" -> "masala dosa"
        "sambar",
        "sambhar",
        "sambaar",
        "vegetable sambar",
        "sambar lentil stew",
        "sambar lentil soup",
        "sambar lentil vegetable stew" -> "sambar vegetable stew"
        "white coconut chutney",
        "coconut chutney white",
        "coconut chatni",
        "nariyal chutney",
        "south indian coconut chutney",
        "fresh coconut chutney" -> "coconut chutney"
        "red tomato chutney",
        "tomato chutney red",
        "tomato chatni",
        "tomato onion chutney" -> "tomato chutney"
        "chutney",
        "red chutney",
        "green chutney",
        "white chutney" -> ""
        "white rice",
        "cooked white rice",
        "steamed white rice",
        "rice white cooked" -> "steamed rice"
        "avocado",
        "avocado slices",
        "sliced avocado" -> "avocados raw all commercial varieties"
        "edamame",
        "shelled edamame" -> "edamame frozen prepared"
        "idlis",
        "steamed idli",
        "idly" -> "idli"
        "roti",
        "chapathi",
        "plain chapati" -> "chapati"
        "vegetable samosa",
        "samosas" -> "samosa"
        "cooked chicken biryani",
        "chicken biriyani",
        "hyderabadi chicken biryani" -> "chicken biryani"
        "veg biryani",
        "vegetable biriyani" -> "vegetable biryani"
        "ghee",
        "clarified butter" -> "butter clarified butter ghee"
        else -> key
    }
}

internal fun FoodIndex.resolveMeal(meal: DetectedMeal, row: Entry): DetectedMeal =
    meal.copy(
        foods =
            meal.foods.map { item ->
                val target = scanTitle(item.original.name)
                if (target.isEmpty()) return@map item
                val record = uniqueTitle(target) ?: return@map item
                val base = record.entry(row.day, row.group)
                if (base.grams <= 0 || !base.has(Metric.Energy) || !macros.all(base::has))
                    return@map item
                // Keep the model's visible amount, name and pin. Replace the whole nutrient vector.
                val scaled = base.nutrients.map { it * item.grams / base.grams }
                if (scaled.any { !it.isFinite() || it !in 0.0..999999.0 }) return@map item
                item.copy(
                    original = Portion(item.original.name, item.grams, scaled, base.known),
                    source = base.scanSource(),
                    reference = base.label,
                )
            }
    )

internal enum class ScanSize(val title: String, val scale: Double) {
    Small("Small", .75),
    Medium("Medium", 1.0),
    Large("Large", 1.25),
}

internal enum class ScanCooking(val title: String) {
    Light("Less oil"),
    Regular("Regular"),
    Ghee("Extra ghee"),
}

internal fun List<DetectedFood>.atSize(size: ScanSize): List<DetectedFood>? {
    val next = map { it.copy(grams = it.grams * size.scale) }
    if (next.any { it.grams !in .01..10000.0 } || next.sumOf { it.grams } > 10000.0) return null
    if (
        foodMetrics.any { m ->
            next.sumOf {
                (it.original.facts.getOrNull(m.ordinal) ?: 0.0) * it.grams / it.original.grams
            } > 999999.0
        }
    )
        return null
    return next
}

// A correction to cooking fat in the main serving. A 5 g increment is
// 45 kcal (FoodData Central 171314, clarified butter). Keep the entered
// serving weight fixed. Don't claim to know the adjusted fatty-acid profile.
internal fun List<DetectedFood>.fatChange(mode: ScanCooking): Double {
    val main = maxByOrNull { it.grams }?.portion() ?: return 0.0
    val fat = main.facts[Metric.Fat.ordinal]
    val kcal = main.facts[Metric.Energy.ordinal]
    return when (mode) {
        ScanCooking.Regular -> 0.0
        ScanCooking.Ghee ->
            if (main.grams - macros.sumOf { main.facts[it.ordinal] } >= 5.0) 5.0 else 0.0
        ScanCooking.Light -> -min(5.0, min(fat, kcal / 9)).coerceAtLeast(0.0)
    }
}

internal fun List<DetectedFood>.prepared(mode: ScanCooking): List<Portion> {
    val delta = fatChange(mode)
    val largest = indices.maxByOrNull { this[it].grams }
    return mapIndexed { i, item ->
        val part = item.portion()
        if (i != largest || delta == 0.0) part
        else {
            val adjusted = part.facts.toMutableList()
            adjusted[0] = (adjusted[0] + delta * 9).coerceAtLeast(0.0)
            adjusted[3] = (adjusted[3] + delta).coerceAtLeast(0.0)
            val unknown =
                setOf(
                        Metric.SaturatedFat,
                        Metric.MonounsaturatedFat,
                        Metric.PolyunsaturatedFat,
                        Metric.TransFat,
                        Metric.Cholesterol,
                    )
                    .map { it.ordinal }
            unknown.forEach { if (it in adjusted.indices) adjusted[it] = 0.0 }
            part.copy(facts = adjusted, known = part.known - unknown.toSet())
        }
    }
}
