package app.nouri

import android.app.Application
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.*
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

val imports =
    mapOf(
        Kind.Steps to StepsRecord::class,
        Kind.Workout to ExerciseSessionRecord::class,
        Kind.Weight to WeightRecord::class,
        Kind.Meal to NutritionRecord::class,
        Kind.Water to HydrationRecord::class,
    )

fun permissionFor(kind: Kind) = HealthPermission.getReadPermission(imports.getValue(kind))

private suspend inline fun <reified T : Record> HealthConnectClient.rows(
    range: TimeRangeFilter
): List<T> {
    val result = mutableListOf<T>()
    var token: String? = null
    do {
        val page = readRecords(ReadRecordsRequest(T::class, range, pageToken = token))
        result.addAll(page.records)
        token = page.pageToken
    } while (token != null)
    return result
}

internal suspend fun Journal.healthDay(
    client: HealthConnectClient,
    kind: Kind,
    date: LocalDate,
): List<Entry> {
    val own = getApplication<Application>().packageName
    val zone = ZoneId.systemDefault()
    val range =
        TimeRangeFilter.between(
            date.atStartOfDay(zone).toInstant(),
            minOf(Instant.now(), date.plusDays(1).atStartOfDay(zone).toInstant()),
        )
    return when (kind) {
        Kind.Steps -> {
            val steps =
                client
                    .aggregate(
                        AggregateRequest(
                            metrics = setOf(StepsRecord.COUNT_TOTAL),
                            timeRangeFilter = range,
                        )
                    )[StepsRecord.COUNT_TOTAL]
            if (steps == null) emptyList()
            else listOf(Entry(kind, date, "Health Connect", steps.toDouble(), id = "steps-$date"))
        }
        Kind.Workout ->
            client
                .rows<ExerciseSessionRecord>(range)
                .filter { it.metadata.dataOrigin.packageName != own }
                .map {
                    Entry(
                        kind,
                        date,
                        it.title?.ifBlank { "Workout" } ?: "Workout",
                        Duration.between(it.startTime, it.endTime).seconds / 60.0,
                        note = "Health Connect · ${it.metadata.dataOrigin.packageName}",
                        started = it.startTime.toEpochMilli(),
                        id = "session-${it.metadata.id}",
                    )
                }
        Kind.Weight ->
            client
                .rows<WeightRecord>(range)
                .filter { it.metadata.dataOrigin.packageName != own }
                .map {
                    Entry(
                        kind,
                        date,
                        "Weight",
                        it.weight.inKilograms,
                        note = "Health Connect · ${it.metadata.dataOrigin.packageName}",
                        started = it.time.toEpochMilli(),
                        id = "weight-${it.metadata.id}",
                    )
                }
        Kind.Water ->
            client
                .rows<HydrationRecord>(range)
                .filter { it.metadata.dataOrigin.packageName != own }
                .map {
                    Entry(
                        kind,
                        date,
                        "Water",
                        it.volume.inMilliliters,
                        note = "Health Connect · ${it.metadata.dataOrigin.packageName}",
                        started = it.startTime.toEpochMilli(),
                        id = "water-${it.metadata.id}",
                    )
                }
        Kind.Meal ->
            client
                .rows<NutritionRecord>(range)
                .filter { it.metadata.dataOrigin.packageName != own }
                .map {
                    val facts =
                        listOf(
                            it.energy?.inKilocalories,
                            it.protein?.inGrams,
                            it.totalCarbohydrate?.inGrams,
                            it.totalFat?.inGrams,
                            it.dietaryFiber?.inGrams,
                            it.sugar?.inGrams,
                            it.sodium?.inMilligrams,
                            null,
                            null,
                            null,
                            null,
                            null,
                            it.saturatedFat?.inGrams,
                            it.monounsaturatedFat?.inGrams,
                            it.polyunsaturatedFat?.inGrams,
                            it.transFat?.inGrams,
                            it.cholesterol?.inMilligrams,
                            it.caffeine?.inMilligrams,
                            it.potassium?.inMilligrams,
                            it.calcium?.inMilligrams,
                            it.iron?.inMilligrams,
                            it.magnesium?.inMilligrams,
                            it.zinc?.inMilligrams,
                            it.vitaminA?.inMicrograms,
                            it.vitaminC?.inMilligrams,
                            it.vitaminD?.inMicrograms,
                            it.vitaminB12?.inMicrograms,
                            it.vitaminE?.inMilligrams,
                            it.vitaminK?.inMicrograms,
                            it.folate?.inMicrograms,
                        )
                    val group =
                        when (it.mealType) {
                            MealType.MEAL_TYPE_BREAKFAST -> "Breakfast"
                            MealType.MEAL_TYPE_LUNCH -> "Lunch"
                            MealType.MEAL_TYPE_DINNER -> "Dinner"
                            else -> "Snack"
                        }
                    Entry(
                        kind,
                        date,
                        it.name?.ifBlank { group } ?: group,
                        nutrients = facts.map { n -> n ?: 0.0 },
                        known = facts.indices.filter { i -> facts[i] != null }.toSet(),
                        source = "Health Connect",
                        group = group,
                        note = "Health Connect · ${it.metadata.dataOrigin.packageName}",
                        started = it.startTime.toEpochMilli(),
                        id = "food-${it.metadata.id}",
                    )
                }
        else -> emptyList()
    }
}

fun Journal.readHealth(kind: Kind, ending: LocalDate, days: Int) {
    task("Reading Health Connect") {
        val client = HealthConnectClient.getOrCreate(getApplication<Application>())
        val rows =
            (0 until days)
                .flatMap { healthDay(client, kind, ending.minusDays(it.toLong())) }
                .distinctBy { it.id }
        if (rows.isEmpty()) throw UserIssue("No accessible entries in this period.")
        healthBatch = rows
        open(Panel.HealthReview)
    }
}

fun Journal.applyHealth(records: List<Entry>) {
    val ids = records.map { it.id }.toSet()
    val previous = entries.filter { it.id in ids }
    commit(records)
    healthBatch = emptyList()
    done()
    message("Imported ${records.size} from Health Connect") { commit(previous, records) }
}
