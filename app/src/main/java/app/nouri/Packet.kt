package app.nouri

import kotlin.math.abs

// Validate the check digit before sending any retail code to the catalogue.
internal fun retailCode(raw: String): String? {
    val s = raw.trim()
    if (s.length !in listOf(8, 12, 13, 14) || s.any { it !in '0'..'9' } || s.all { it == '0' }) return null
    val total = s.reversed().mapIndexed { i, digit -> digit.digitToInt() * if (i % 2 == 0) 1 else 3 }.sum()
    return s.takeIf { total % 10 == 0 }
}

internal fun expandUpce(raw: String): String? {
    if (raw.length != 8 || raw[0] !in "01") return null
    val s = raw.substring(1, 7)
    val middle = when (s.last()) {
        '0','1','2' -> s.take(2) + s.last() + "0000" + s.substring(2,5)
        '3' -> s.take(3) + "00000" + s.substring(3,5)
        '4' -> s.take(4) + "00000" + s[4]
        else -> s.take(5) + "0000" + s.last()
    }
    return retailCode(raw.first() + middle + raw.last())
}

internal class BarcodeLock {
    private var last: String? = null
    private var done = false
    fun observe(code: String?): String? {
        if (done) return null
        val valid = code?.let(::retailCode)
        if (valid != null && valid == last) {
            done = true
            return valid
        }
        last = valid
        return null
    }
}

internal data class PackAmount(val value: Double, val unit: String) {
    val label get() = value.pretty() + " " + unit
}

private val netAmount = Regex(
    """(?i)(?<![0-9.,])([0-9]+(?:[.,][0-9]+)?)\s*(kilograms?|kg|grams?|gms?|g|millilit(?:re|er)s?|ml|cl|lit(?:re|er)s?|ltr|l)\b"""
)
internal fun packAmount(label: String): PackAmount? {
    // A multipack or a label with multiple weights needs a human choice.
    if (Regex("""(?i)\d\s*[x×*]\s*\d|\d\s*(?:g|ml)\s*[x×*]\s*\d""").containsMatchIn(label)) return null
    val m = netAmount.findAll(label).singleOrNull() ?: return null
    val n = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
    val u = m.groupValues[2].lowercase()
    val factor = when {
        u.startsWith("k") || u.startsWith("l") -> 1000
        u == "cl" -> 10
        else -> 1
    }
    val value = n * factor
    if (value !in .1..100000.0) return null
    return PackAmount(value, if (u.startsWith("k") || u.startsWith("g")) "g" else "ml")
}

internal data class Packet(
    val code: String, val name: String, val brand: String,
    val pack: PackAmount?, val serving: PackAmount?,
    val facts: List<Double>, val known: Set<Int>,
    val image: String = "", val fields: Map<String, String> = emptyMap(),
) {
    val unit get() = pack?.unit ?: serving?.unit
    val warning: String? get() {
        if (Metric.Energy.ordinal !in known) return "This listing has no calorie value."
        val energy = facts[0]
        val macros = listOf(Metric.Protein, Metric.Carbs, Metric.Fat)
        val complete = macros.all { it.ordinal in known }
        val estimate = macros.sumOf { facts[it.ordinal] * (if (it == Metric.Fat) 9 else 4) }
        if (energy > 1000 || macros.any { facts[it.ordinal] > 105 } ||
            (complete && abs(estimate - energy) > maxOf(75.0, estimate * .45)))
            return "The listed calories and nutrients don’t agree. Check the printed label."
        return null
    }
    fun portion(n: Double) = facts.map { it * n / 100.0 }

    fun entry(row: Entry, profile: Profile, quantity: PackAmount, group: String): Entry {
        require(quantity.value in .1..100000.0 && warning == null)
        val details = profile.productFields.mapNotNull { key ->
            fields[key]?.let { productLabels.getValue(key) + "  ·  " + it }
        }
        return row.copy(
            kind = Kind.Meal, code = code, label = name, group = group, amount = 1.0,
            nutrients = portion(quantity.value), known = known,
            grams = if (quantity.unit == "g") quantity.value else 0.0,
            source = "Open Food Facts · " + quantity.label,
            note = (listOf("Open Food Facts contributors · ODbL · " + quantity.label) + details).joinToString("\n")
        )
    }
}

internal data class LabelRead(val values: List<Double>, val known: Set<Int>, val basis: PackAmount?)

// ML Kit sometimes returns the names and the values as two separate text blocks.
// Join only lines at the same height, keeping each row in reading order.
internal data class LabelLine(val text: String, val left: Int, val centerY: Int, val height: Int)

internal fun labelRows(lines: List<LabelLine>): String {
    val rows = mutableListOf<MutableList<LabelLine>>()
    for (line in lines.sortedBy { it.centerY }) {
        val first = rows.lastOrNull()?.first()
        if (first == null || line.centerY - first.centerY > minOf(line.height, first.height) * .45)
            rows.add(mutableListOf(line))
        else rows.last().add(line)
    }
    return rows.joinToString("\n") { row -> row.sortedBy { it.left }.joinToString(" ") { it.text } }
}

// A label may give numbers per 100 g, per serving or both. Never infer a
// package weight from the nutrition table. Have the user review the basis.
internal fun readNutritionLabel(raw: String): LabelRead? {
    val header = Regex("""(?i)(?:per|/)\s*100\s*(ml|g)\b""").find(raw)
    val cleaned = raw.replace(Regex("""(?i)(energy|protein|carbohydrates?|total fat|fat|sugars?|sodium)\s*\((kcal|kj|g|mg)\)\s*[:\-]?\s*([0-9]+(?:[.,]\d+)?)""")) {
        it.groupValues[1] + " " + it.groupValues[3] + " " + it.groupValues[2]
    }
    val present = mutableSetOf<Int>()
    val values = packageFacts(cleaned, present)
    if (0 !in present || present.size < 2) return null
    val basis = if (header == null || raw.contains("per serving", true)) null
        else PackAmount(100.0, header.groupValues[1].lowercase())
    return LabelRead(values, present, basis)
}
