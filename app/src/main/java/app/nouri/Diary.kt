package app.nouri

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

enum class Kind {
    Meal,
    Water,
    Weight,
    Steps,
    Workout,
    Fast,
    Photo,
    Routine,
    Exercise,
    Favorite,
    Chat,
    Training,
    Measurement,
}

enum class Metric(val title: String, val unit: String) {
    Energy("Calories", "kcal"),
    Protein("Protein", "g"),
    Carbs("Carbs", "g"),
    Fat("Fat", "g"),
    Fiber("Fiber", "g"),
    Sugar("Sugar", "g"),
    Sodium("Sodium", "mg"),
    Water("Water", "ml"),
    Weight("Weight", "kg"),
    Steps("Steps", "steps"),
    Training("Training", "min"),
    AddedSugar("Added sugar", "g"),
    SaturatedFat("Saturated fat", "g"),
    MonounsaturatedFat("Monounsaturated fat", "g"),
    PolyunsaturatedFat("Polyunsaturated fat", "g"),
    TransFat("Trans fat", "g"),
    Cholesterol("Cholesterol", "mg"),
    Caffeine("Caffeine", "mg"),
    Potassium("Potassium", "mg"),
    Calcium("Calcium", "mg"),
    Iron("Iron", "mg"),
    Magnesium("Magnesium", "mg"),
    Zinc("Zinc", "mg"),
    VitaminA("Vitamin A", "mcg"),
    VitaminC("Vitamin C", "mg"),
    VitaminD("Vitamin D", "mcg"),
    VitaminB12("Vitamin B12", "mcg"),
    VitaminE("Vitamin E", "mg"),
    VitaminK("Vitamin K", "mcg"),
    Folate("Folate", "mcg"),
    Omega3("Omega 3", "g"),
}

val macros = listOf(Metric.Protein, Metric.Carbs, Metric.Fat)
// Ordinals are stable in the v1 archive. Slots 7 through 10 are reserved for activity goals.
val foodMetrics = Metric.entries.take(7) + Metric.entries.drop(11)

fun nutrientVector(block: (Metric) -> Double) =
    Metric.entries.map { if (it in foodMetrics) block(it) else 0.0 }

val categories = listOf("Breakfast", "Lunch", "Dinner", "Snack")

fun Double.pretty(): String =
    if (this == toLong().toDouble()) toLong().toString() else String.format(Locale.US, "%.1f", this)

// Remove arithmetic noise from scaled portions (e.g. 193.49999999999997 kcal)
// only for whole-number display. Keep full precision in the diary.
fun Double.grouped(): String =
    String.format(Locale.US, "%,d", (kotlin.math.round(this * 1e9) / 1e9).roundToInt())

fun String.validAmount() =
    replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it in 0.0..999999.0 }

fun String.amount() = validAmount() ?: 0.0

fun dayAt(time: Long): LocalDate =
    Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).toLocalDate()

fun clockText(seconds: Long): String {
    val n = seconds.coerceAtLeast(0)
    val h = n / 3600
    return (if (h > 0) "$h:" else "") + "%02d:%02d".format(Locale.US, n / 60 % 60, n % 60)
}

data class Lift(
    val move: String,
    val reps: Int = 0,
    val kg: Double = 0.0,
    val done: Boolean = false,
    val effort: Int = 0,
    val seconds: Int = 0,
)

data class Portion(
    val name: String,
    val grams: Double,
    val facts: List<Double>,
    val known: Set<Int> = facts.indices.toSet(),
)

data class Entry(
    val kind: Kind,
    val day: LocalDate = LocalDate.now(),
    val label: String = kind.name,
    val amount: Double = 0.0,
    val nutrients: List<Double> = emptyList(),
    val group: String = "",
    val note: String = "",
    val photo: String = "",
    val code: String = "",
    val lifts: List<Lift> = emptyList(),
    val started: Long = System.currentTimeMillis(),
    val id: String = UUID.randomUUID().toString(),
    val parts: List<Portion> = emptyList(),
    val grams: Double = 0.0,
    // Complete nutrient positions. The numeric vector remains compatible with nouri-1.
    val known: Set<Int> = nutrients.indices.toSet(),
    val source: String = "",
    val distanceKm: Double? = null,
    val bundle: String = "",
) {
    fun has(m: Metric) = m.ordinal in known && m.ordinal in nutrients.indices

    fun nutrient(metric: Metric) = nutrients.getOrNull(metric.ordinal) ?: 0.0

    fun fresh(date: LocalDate, type: Kind = kind) =
        copy(
            day = date,
            kind = type,
            id = UUID.randomUUID().toString(),
            started = System.currentTimeMillis(),
            bundle = if(type==Kind.Favorite) bundle else "",
        )
}

val defaultProductFields = listOf("brands", "ingredients_text", "allergens")
val productOptions =
    defaultProductFields + listOf("quantity", "serving_size", "countries", "labels", "traces")

// Accent indices are persisted in profiles and backups. Keep the palette order stable.
internal const val OCEAN_BLUE_ACCENT = 16

data class Profile(
    val name: String = "",
    val goals: List<Double> =
        listOf(2000.0, 100.0, 250.0, 65.0, 25.0, 0.0, 0.0, 2000.0, 0.0, 8000.0, 30.0) +
            List(Metric.entries.size - 11) { 0.0 },
    val accent: Int = OCEAN_BLUE_ACCENT,
    val style: String = "Dark",
    val pounds: Boolean = false,
    val ounces: Boolean = false,
    val joules: Boolean = false,
    val sunday: Boolean = false,
    val hydration: Boolean = true,
    val allergies: String = "",
    val rest: Int = 90,
    val fastHours: Int = 16,
    val reminder: Int = -1,
    val configured: Boolean = false,
    val model: String = "",
    val endpoint: String = "",
    val tabs: List<Int> = (0..4).toList(),
    val tiles: List<Metric> = macros,
    val shortcuts: List<Int> = (0..11).toList(),
    val glassMl: Int = 0,
    val aim: String = "Consistency",
    val challenge: String = "Meal days",
    val targetDays: Int = 5,
    val targetWeight: Double = 0.0,
    val alerts: List<Int> = emptyList(),
    val alertDays: List<Int> = (1..7).toList(),
    val reducedMotion: Boolean = false,
    val productFields: List<String> = defaultProductFields,
    val flexDays: Set<LocalDate> = emptySet(),
    val cuisine: String = "Worldwide",
    val personalized: Boolean = false,
    val plan: PlanInputs? = null,
    val reminderTypes: Map<Int, ReminderType> = emptyMap(),
    val quietStart: Int = -1,
    val quietEnd: Int = -1,
) {
    fun quickGlass() =
        if (glassMl > 0) glassMl.toDouble() else if (ounces) 8.0 / factor(Metric.Water) else 250.0

    fun goal(m: Metric) = goals.getOrNull(m.ordinal) ?: 0.0

    // Avoid changing a stored target on a round trip through a rounded display unit.
    fun updatedGoal(m: Metric, input: String): Double =
        if (input == (goal(m) * factor(m)).pretty()) goal(m) else input.amount() / factor(m)

    fun factor(m: Metric): Double =
        when {
            m == Metric.Water && ounces -> 1.0 / 29.57353
            m == Metric.Weight && pounds -> 2.20462262
            m == Metric.Energy && joules -> 4.184
            else -> 1.0
        }

    fun unit(m: Metric) =
        when {
            m == Metric.Water && ounces -> "fl oz"
            m == Metric.Weight && pounds -> "lb"
            m == Metric.Energy && joules -> "kJ"
            else -> m.unit
        }

    fun show(m: Metric, value: Double) =
        when (m) {
            Metric.Energy,
            Metric.Steps -> (factor(m) * value).grouped()
            else -> (factor(m) * value).pretty()
        }
}

fun List<Entry>.value(metric: Metric): Double =
    when (metric) {
        Metric.Water -> filter { it.kind == Kind.Water }.sumOf { it.amount }
        Metric.Steps -> filter { it.kind == Kind.Steps }.sumOf { it.amount }
        Metric.Weight -> filter { it.kind == Kind.Weight }.maxByOrNull { it.started }?.amount ?: 0.0
        Metric.Training -> filter { it.kind == Kind.Workout }.sumOf { it.amount }
        else -> filter { it.kind == Kind.Meal }.sumOf { it.nutrient(metric) }
    }

fun List<Entry>.runDays(today: LocalDate, flex: Set<LocalDate> = emptySet()): Int {
    val dates =
        asSequence()
            .filter { it.kind in listOf(Kind.Workout, Kind.Meal, Kind.Photo) }
            .map { it.day }
            .toSet()
    var date = if (today in dates) today else today.minusDays(1)
    var length = 0
    // An empty break bridges logged dates without counting as a recorded day.
    while (date in dates || date in flex) {
        if (date in dates) length++
        date = date.minusDays(1)
    }
    return length
}

fun goalFraction(actual: Double, target: Double) =
    if (target > 0) (actual / target).coerceIn(0.0, 1.0).toFloat() else 0f

/** Backfilled records belong to their diary date, even when entered later. */
val diaryOrder =
    compareByDescending<Entry> { it.day }.thenByDescending { it.started }.thenBy { it.id }
