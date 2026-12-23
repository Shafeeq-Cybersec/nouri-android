package app.nouri

import java.time.LocalDate
import java.util.Locale

// Match complete instructions only. Questions, dates and ambiguous units should stay as text.
private val decimal = "([0-9]+(?:[.,][0-9]+)?)"
private val waterUnits = "(ml|millilit(?:er|re)s?|l|lit(?:er|re)s?|fl oz|oz|(?:fluid )?ounces?)"
private val waterBefore = Regex("water $decimal *$waterUnits")
private val waterAfter = Regex("$decimal *$waterUnits (?:of )?water")
private val weight =
    Regex("(?:weight |i weigh |weigh in )?$decimal *(kg|kilograms?|kilos?|lbs?|pounds?)")
private val steps = Regex("(?:walked )?([0-9]+|[0-9]{1,3}(?:,[0-9]{3})+) *steps")
private val prefix = Regex("^(?:log |record |add )")

fun logRequest(input: String, date: LocalDate, saved: List<Entry>): Entry? {
    val clean = input.trim().trimEnd('.', '!').lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
    if (clean.startsWith("repeat ")) {
        val name = clean.removePrefix("repeat ").trim()
        return saved
            .firstOrNull {
                it.kind in listOf(Kind.Meal, Kind.Favorite) &&
                    it.label.isNotBlank() &&
                    it.label.trim().equals(name, true)
            }
            ?.fresh(date, Kind.Meal)
    }
    val value = clean.replaceFirst(prefix, "")
    val waterRequest = value.removePrefix("i drank ").removePrefix("drank ")
    fun entry(kind: Kind, n: Double): Entry? =
        if (n > 0 && n <= 999999) Entry(kind, date, amount = n) else null
    steps.matchEntire(value.removePrefix("i "))?.let {
        return entry(Kind.Steps, it.groupValues[1].replace(",", "").amount())
    }
    (waterBefore.matchEntire(waterRequest) ?: waterAfter.matchEntire(waterRequest))?.let {
        val (volume, unit) = it.destructured
        val ml =
            when {
                unit.startsWith("l") -> 1000.0
                unit.startsWith("m") -> 1.0
                else -> 1.0 / Profile(ounces = true).factor(Metric.Water)
            }
        return entry(Kind.Water, volume.amount() * ml)
    }
    if (clean.startsWith("drank ") || clean.startsWith("i drank ")) return null
    weight.matchEntire(value)?.let {
        val (mass, unit) = it.destructured
        return entry(
            Kind.Weight,
            mass.amount() / Profile(pounds = !unit.startsWith("k")).factor(Metric.Weight),
        )
    }
    return null
}

fun Journal.reviewLog(text: String): Boolean {
    val draft = logRequest(text, date, entries) ?: return false
    edit(draft)
    return true
}

// Quantities refer to one serving of the most recent matching food. No fuzzy substitutions.
private val foodQty =
    Regex(
        """^(half|one|two|three|quarter|a quarter|[¼½¾]|[0-9]+(?:[.,/][0-9]+)?) *(g|grams?|servings?)? (?:of )?(?:a |an )?(.+)$"""
    )
private val separator = Regex("""\s+(?:and|\+)\s+|,\s+""")

fun savedPlate(text: String, base: Entry, entries: List<Entry>): Entry? {
    val clean =
        text
            .trim()
            .lowercase(Locale.ROOT)
            .trimEnd('.', '!')
            .removePrefix("i ate ")
            .removePrefix("log ")
            .trim()
    if (clean.length !in 1..400) return null
    val pantry =
        entries
            .asSequence()
            .filter {
                it.kind in listOf(Kind.Favorite, Kind.Meal) &&
                    it.label.isNotBlank() &&
                    it.nutrients.isNotEmpty()
            }
            .distinctBy { it.label.trim().lowercase() }
            .associateBy { it.label.trim().lowercase() }
    if (pantry.isEmpty() || clean in pantry) return null
    val foods =
        if (foodQty.matchEntire(clean)?.groupValues?.get(3) in pantry) listOf(clean)
        else clean.split(separator)
    if (foods.size > 12) return null
    val parts =
        foods.map { raw ->
            val (amount, unit, name) =
                when {
                    raw in pantry -> Triple(1.0, "", raw)
                    else -> {
                        val (number, u, key) = foodQty.matchEntire(raw)?.destructured ?: return null
                        val n =
                            when (number) {
                                "one" -> 1.0
                                "two" -> 2.0
                                "three" -> 3.0
                                "half" -> .5
                                "quarter",
                                "a quarter" -> .25
                                else -> servings(number) ?: return null
                            }
                        Triple(n, u, key)
                    }
                }
            val food = pantry[name] ?: return null
            val ratio =
                if (unit.startsWith("g")) {
                    if (food.grams <= 0) return null
                    amount / food.grams
                } else amount / (food.amount.takeIf { it > 0 } ?: 1.0)
            Portion(food.label, food.grams * ratio, food.nutrients.map { it * ratio }, food.known)
        }
    if (parts.sumOf { it.grams } > 999999.0) return null
    val title = parts.joinToString(" + ") { it.name }
    return runCatching { portionMeal(base.copy(kind = Kind.Meal, label = title), parts, 1.0, 1.0) }
        .getOrNull()
}
