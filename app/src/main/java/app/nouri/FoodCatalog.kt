package app.nouri

import java.io.BufferedReader
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val cuisines =
    listOf(
        "Worldwide",
        "South Indian",
        "Middle Eastern",
        "East Asian",
        "Mediterranean",
        "Latin American",
    )

// Parse only explicit weights or a leading serving count. Keep barcodes and product
// names like "2% milk" intact. Never assume a weight for a diary food with no grams.
private val weightPrefix =
    Regex("""^(\d+(?:[.,]\d+)?)\s*(kg|grams?|g)\s+(.+)$""", RegexOption.IGNORE_CASE)
private val weightSuffix =
    Regex("""^(.+?)\s+(\d+(?:[.,]\d+)?)\s*(kg|grams?|g)$""", RegexOption.IGNORE_CASE)
private val servingPrefix =
    Regex("""^(\d{1,2}(?:[.,]\d+)?)(?:\s*[x×]\s*|\s+)([\p{L}].*)$""", RegexOption.IGNORE_CASE)

internal data class FoodQuery(
    val text: String,
    val weight: Double? = null,
    val servings: Double? = null,
) {
    fun size(pick: MealPick): MealPick? {
        if (weight == null && servings == null) return pick
        val entry = pick.rows.singleOrNull() ?: return null
        val n = entry.amount.takeIf { it > 0 } ?: 1.0
        val ratio =
            when {
                weight != null && entry.grams > 0 -> weight / entry.grams
                weight != null -> return null
                else -> requireNotNull(servings) / n
            }
        if (!entry.canScale(ratio)) return null
        val food = entry.multiplyPortion(ratio)
        return MealPick(listOf(food), byWeight = weight != null)
    }

    companion object {
        fun parse(raw: String): FoodQuery {
            val q = raw.trim()
            val start = weightPrefix.matchEntire(q)
            val end = if (start == null) weightSuffix.matchEntire(q) else null
            val w = start ?: end
            if (w != null) {
                val groups = w.groupValues
                val count = groups[if (start != null) 1 else 2].amount()
                val unit = groups[if (start != null) 2 else 3]
                val food = groups[if (start != null) 3 else 1]
                return FoodQuery(
                    food.trim(),
                    weight = count * if (unit.equals("kg", true)) 1000 else 1,
                )
            }
            val s = servingPrefix.matchEntire(q)?.groupValues
            return if (s != null && !s[2].equals("up", true))
                FoodQuery(s[2], servings = s[1].amount())
            else FoodQuery(q)
        }
    }
}

internal fun Entry.canScale(factor: Double): Boolean =
    factor.isFinite() &&
        factor > 0 &&
        factor * maxOf(amount, 1.0) <= 999999 &&
        grams * factor <= 999999 &&
        nutrients.all { it * factor in 0.0..999999.0 }

private val separators = Regex("""[^\p{L}\p{M}\p{N}]+""")

internal fun searchKey(s: String): String = s.lowercase().replace(separators, " ").trim()

internal fun foodMatches(words: List<String>, haystack: String) =
    words.all { token ->
        token in haystack ||
            (token.length > 3 && token.endsWith('s') && token.dropLast(1) in haystack)
    }

// Keep the nutrient vector encoded until a result is shown. No search text leaves the phone.
internal class FoodRecord(line: String) {
    private val columns = line.split('\t')
    val title = columns[1]
    val serving = columns[3]
    val region = columns[5]
    val name = searchKey(title)
    val aliases = searchKey(columns[2])
    val tokens = "$name $aliases $region".lowercase()
    val preferred = aliases.isNotEmpty()

    fun entry(day: LocalDate, group: String): Entry {
        val grams = columns[4].toDouble()
        val raw = columns[6].split(',')
        val known =
            foodMetrics.map { it.ordinal }.filter { !raw.getOrNull(it).isNullOrBlank() }.toSet()
        val facts = nutrientVector { m ->
            if (m.ordinal in known) raw[m.ordinal].toDouble() * grams / 100 else 0.0
        }
        val source =
            if (columns[0].startsWith("-")) "Nouri recipe estimate · USDA ingredients"
            else "USDA FoodData Central · ${columns[0]}"
        return Entry(
            Kind.Meal,
            day,
            title,
            1.0,
            facts,
            group,
            grams = grams,
            known = known,
            source = source,
            note =
                serving +
                    if (title == "Masala dosa") " · Estimated using USDA dosa with filling" else "",
        )
    }
}

internal class FoodIndex(reader: BufferedReader) {
    private val records =
        reader.useLines { lines -> lines.filter { it.isNotBlank() }.map(::FoodRecord).toList() }
    // Only an unambiguous normalized title can automatically supply scan nutrients.
    private val unique by lazy {
        val matches = HashMap<String, FoodRecord?>()
        for (record in records) matches[record.name] =
            if (matches.containsKey(record.name)) null else record
        matches
    }

    internal fun uniqueTitle(key: String): FoodRecord? = unique[key]

    fun find(query: String, region: String, regional: Boolean, limit: Int): List<FoodRecord> {
        val key = searchKey(query)
        val words = key.split(' ').filter(String::isNotBlank)
        val ranks = Array(18) { mutableListOf<FoodRecord>() }
        for (row in records) {
            if (regional && row.region.isEmpty()) continue
            if (!foodMatches(words, row.tokens)) continue
            val rank =
                when {
                    key.isEmpty() && row.region == region -> 0
                    key.isEmpty() && row.preferred -> 1
                    key.isEmpty() -> 2
                    row.name == key || row.name + "s" == key -> 0
                    row.preferred && key in row.name -> 1
                    row.preferred && (key in row.aliases || foodMatches(words, row.name)) -> 2
                    row.name.startsWith("$key ") -> 3
                    row.name.startsWith(key) -> 4
                    row.preferred -> 5
                    " $key " in row.name -> 6
                    key in row.name -> 7
                    else -> 8
                }
            val bucket = ranks[2 * rank + if (row.region == region) 0 else 1]
            if (bucket.size < limit) bucket.add(row)
        }
        return ranks.asSequence().flatten().take(limit).toList()
    }
}

internal object FoodLibrary {
    @Volatile private var index: FoodIndex? = null

    suspend fun get(book: Journal): FoodIndex =
        index ?: withContext(Dispatchers.IO) {
            index
                ?: synchronized(this@FoodLibrary) {
                    index
                        ?: FoodIndex(
                                book
                                    .getApplication<android.app.Application>()
                                    .assets
                                    .open("foods.tsv")
                                    .bufferedReader()
                            )
                            .also { index = it }
                }
        }
}

internal fun Double.portionLabel(): String {
    val rounded = kotlin.math.round(this * 100) / 100
    return if (rounded == 0.0 && this > 0.0) "<0.01" else rounded.inputText()
}

internal data class MealPick(
    val rows: List<Entry>,
    val unit: String = "",
    val byWeight: Boolean = false,
) {
    val name
        get() =
            when (rows.size) {
                1 -> rows.first().label
                2 -> rows.joinToString(" & ") { it.label }
                else -> "${rows.first().group.ifBlank { "Meal" }} · ${rows.size} items"
            }

    val cover
        get() = rows.firstOrNull { it.photo.isNotEmpty() } ?: rows.first()

    fun reading(m: Metric) = rows.map { it.copy(kind = Kind.Meal) }.observation(m)

    val portion
        get() =
            if (rows.size > 1) "${rows.size} items"
            else if (byWeight) cover.grams.portionLabel() + " g"
            else
                rows.single().let {
                    val n = it.amount.takeIf { v -> v > 0 } ?: 1.0
                    val size =
                        unit.ifBlank {
                            n.portionLabel() +
                                " " +
                                if (n.portionLabel() == "1") "serving" else "servings"
                        }
                    if (it.grams > 0 && !size.startsWith("Per "))
                        "$size · ${it.grams.portionLabel()} g"
                    else size
                }
}

internal fun Entry.multiplyPortion(ratio: Double): Entry {
    require(ratio.isFinite() && ratio > 0.0)
    return copy(
        amount = (if (amount > 0) amount else 1.0) * ratio,
        grams = grams * ratio,
        nutrients = nutrients.map { it * ratio },
        parts =
            parts.map { it.copy(grams = it.grams * ratio, facts = it.facts.map { n -> n * ratio }) },
    )
}

internal fun List<Entry>.previousMeal(day: LocalDate, group: String): MealPick? {
    val prior = filter { it.kind == Kind.Meal && it.day < day }
    val anchor = prior.firstOrNull { it.group == group } ?: prior.firstOrNull() ?: return null
    return MealPick(prior.filter { it.day == anchor.day && it.group == anchor.group }.reversed())
}

internal fun Journal.logPick(pick: MealPick, target: String) {
    val copies = pick.rows.map { it.fresh(date, Kind.Meal).copy(group = target, bundle = "") }
    if (copies.isEmpty()) return
    commit(copies)
    notice = Notice("${pick.name} added", { commit(emptyList(), copies) }, mealGroup = target)
}

internal fun Journal.savedMatch(pick: MealPick): List<Entry> {
    val names = pick.rows.map { it.label.lowercase() }.sorted()
    return entries
        .filter { it.kind == Kind.Favorite }
        .groupBy { it.bundle.ifBlank { it.id } }
        .values
        .firstOrNull { saved -> saved.map { it.label.lowercase() }.sorted() == names }
        .orEmpty()
}

internal fun Journal.bookmark(pick: MealPick) {
    val old = savedMatch(pick)
    val group = if (pick.rows.size > 1) java.util.UUID.randomUUID().toString() else ""
    val new =
        if (old.isNotEmpty()) emptyList()
        else pick.rows.map { it.fresh(date, Kind.Favorite).copy(bundle = group) }
    commit(new, old)
    message(if (new.isEmpty()) "Removed from saved" else "Meal saved") { commit(old, new) }
}

internal fun Journal.logManual(meal: Entry, keep: Boolean) {
    val old = if (keep) savedMatch(MealPick(listOf(meal))) else emptyList()
    val rows = if (keep) listOf(meal, meal.fresh(meal.day, Kind.Favorite)) else listOf(meal)
    commit(rows, old)
    date = meal.day
    done()
    message("${meal.label} added") { commit(old, rows) }
}
