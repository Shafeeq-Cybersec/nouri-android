package app.nouri

import android.content.Context
import android.net.Uri
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

private fun JSONObject.rows(key: String): List<JSONObject> {
    if (isNull(key)) return emptyList()
    val array = getJSONArray(key)
    return List(array.length()) { array.getJSONObject(it) }
}

private fun JSONObject.number(key: String): Double =
    if (isNull(key)) 0.0 else getDouble(key).also { require(it.isFinite() && it in 0.0..999999.0) }

private fun JSONObject.text(key: String) = if (isNull(key)) "" else getString(key).trim()

private val localZone
    get() = ZoneId.systemDefault()
private val minute = DateTimeFormatter.ofPattern("HH:mm", java.util.Locale.ROOT)

private fun JSONObject.time(date: LocalDate) =
    date
        .atTime(LocalTime.parse(getString("time"), minute))
        .atZone(localZone)
        .toInstant()
        .toEpochMilli()

// A diary export and a device backup may contain the same records.
private fun JSONObject.key(prefix: String, fallback: String): String {
    val key = text("entry_id").ifEmpty { text("id") }.ifEmpty { fallback }
    if (
        (prefix == "Meal" && key.startsWith("food-") ||
            prefix == "Water" && key.startsWith("water-")) && key.length <= 80
    )
        return key
    if (prefix in listOf("Meal", "Water") && key.matches(Regex("[0-9a-fA-F-]{36}")))
        return key.lowercase()
    return UUID.nameUUIDFromBytes("$prefix/$key".toByteArray()).toString()
}

private fun field(metric: Metric, diary: Boolean): String {
    if (metric == Metric.Energy) return "calories"
    val name = metric.name.replaceFirstChar { it.lowercase() }
    if (!diary) return name
    return name.replace(Regex("[A-Z]")) { "_" + it.value.lowercase() } + "_${metric.unit}"
}

private fun JSONObject.fields(diary: Boolean) =
    foodMetrics.filterNot { isNull(field(it, diary)) }.map { it.ordinal }.toSet()

private fun JSONObject.facts(diary: Boolean): List<Double> {
    require(!isNull("calories"))
    return nutrientVector { number(field(it, diary)) }
}

private fun JSONObject.meal(day: LocalDate, group: String, diary: Boolean): Entry {
    val title = text("name")
    require(title.isNotBlank() && title.length <= 2000)
    val category = categories.find { it.equals(group, true) } ?: "Snack"
    val portions =
        rows("ingredients").map {
            Portion(
                it.text("name"),
                it.number(if (diary) "quantity_g" else "grams"),
                it.facts(diary),
                it.fields(diary),
            )
        }
    return Entry(
        Kind.Meal,
        day,
        title,
        1.0,
        facts(diary),
        category,
        text(if (diary) "note" else "customNote"),
        parts = portions,
        known = fields(diary),
        source = "Imported",
        grams = number(if (diary) "quantity_g" else "servingSizeGrams"),
        code = text("barcode"),
    )
}

fun parseDiary(json: JSONObject): List<Entry> {
    val header = json.getJSONObject("export")
    require(header.getString("app") in listOf("Nouri", "Fud AI"))
    require(header.getString("format_version").substringBefore('.') == "1")
    val range = header.getJSONObject("date_range")
    val first = LocalDate.parse(range.getString("start"))
    val last = LocalDate.parse(range.getString("end"))
    val records = mutableListOf<Entry>()
    for (d in json.rows("days")) {
        val day = LocalDate.parse(d.getString("date"))
        require(day in first..last)
        for ((i, meal) in d.rows("meals").withIndex()) {
            for ((j, item) in meal.rows("items").withIndex()) {
                val time = item.time(day)
                val food = item.meal(day, meal.getString("type"), true)
                records +=
                    food.copy(
                        started = time,
                        id = item.key("Meal", "$day/$time/$i/$j/${food.label}"),
                    )
            }
        }
        d.rows("water_entries").forEachIndexed { i, w ->
            val volume = w.number("milliliters")
            require(volume > 0)
            records +=
                Entry(
                    Kind.Water,
                    day,
                    amount = volume,
                    started = w.time(day),
                    id = w.key("Water", "$day/$i/$volume"),
                )
        }
    }
    require(records.isNotEmpty() && records.distinctBy { it.id }.size == records.size)
    return records
}

private fun JSONObject.epoch(key: String): Long {
    val n = getLong(key)
    require(n in 0L..32503680000000L)
    return n
}

fun previousBackup(json: JSONObject, photos: Map<String, String>): Snapshot {
    require(json.getString("format") == "fudai-cloud-backup" && json.getInt("format_version") == 1)
    val fields = json.getJSONObject("payload").getJSONObject("values")
    fun stored(name: String) = fields.optJSONObject(name)?.optString("s").orEmpty()
    fun list(name: String) =
        JSONObject().put("items", JSONArray(stored(name).ifBlank { "[]" })).rows("items")
    val records = mutableListOf<Entry>()
    var missing = 0
    for ((field, kind) in
        listOf("foodEntries" to Kind.Meal, "favoriteFoodEntries" to Kind.Favorite)) {
        for (item in list(field)) {
            val start = item.epoch("timestamp")
            val day = dayAt(start)
            val photo = item.text("imageFilename")
            if (photo.isNotBlank() && photo !in photos) missing++
            val row = item.meal(day, item.text("mealType"), false)
            records +=
                row.copy(
                    kind = kind,
                    started = start,
                    id = item.key(kind.name, "$start/${row.label}"),
                    photo = photos[photo].orEmpty(),
                )
            item.optJSONArray("additionalImageFilenames")?.let { extras ->
                for (index in 0 until extras.length()) {
                    val ref = photos[extras.getString(index)]
                    if (ref == null) missing++
                    else
                        records +=
                            Entry(
                                Kind.Photo,
                                day,
                                row.label,
                                photo = ref,
                                started = start,
                                id = item.key("Photo-$index", "$start/${row.label}"),
                            )
                }
            }
        }
    }
    fun simple(source: String, property: String, kind: Kind, label: String = kind.name) {
        for (item in list(source)) {
            val value = item.number(property) * if (property == "bodyFatFraction") 100 else 1
            if (value == 0.0) continue
            val time = item.epoch("date")
            records +=
                Entry(
                    kind,
                    dayAt(time),
                    label,
                    value,
                    started = time,
                    id = item.key(label, "$time/$value"),
                )
        }
    }
    simple("waterEntries", "milliliters", Kind.Water)
    simple("weightEntries", "weightKg", Kind.Weight)
    simple("bodyFatEntries", "bodyFatFraction", Kind.Measurement, "Body fat")
    for (label in listOf("Neck", "Waist", "Hips", "Chest", "UpperArm", "Thigh", "Calf", "Wrist")) {
        simple(
            "bodyMeasurements",
            label.replaceFirstChar { it.lowercase() } + "Cm",
            Kind.Measurement,
            if (label == "UpperArm") "Arm" else label,
        )
    }
    for (item in list("fastingSessions")) {
        if (item.isNull("endedAt")) continue
        val time = item.epoch("startedAt")
        val minutes = (item.epoch("endedAt") - time) / 60000.0
        require(minutes > 0)
        records +=
            Entry(
                Kind.Fast,
                dayAt(time),
                "Fasting",
                minutes,
                group = (item.optInt("goalMinutes", 960) / 60).toString(),
                started = time,
                id = item.key("Fast", time.toString()),
            )
    }
    val log = JSONObject(stored("workoutDiaryStateV1").ifBlank { "{}" })
    for (kind in listOf(Kind.Workout, Kind.Routine)) {
        for (session in log.rows(if (kind == Kind.Workout) "completedSessions" else "routines")) {
            val time = session.epoch(if (kind == Kind.Workout) "startedAt" else "createdAt")
            val day =
                runCatching { LocalDate.parse(session.text("diaryDateKey")) }.getOrNull()
                    ?: dayAt(time)
            val moves = session.rows("exercises")
            val sets =
                moves.flatMap { exercise ->
                    exercise.rows("sets").map {
                        val lb = it.text("weightUnit").lowercase().startsWith("lb")
                        Lift(
                            exercise.getString("name"),
                            it.optInt("reps").coerceAtLeast(0),
                            (it.optDouble("weight", 0.0) / if (lb) 2.20462262 else 1.0)
                                .coerceAtLeast(0.0),
                            kind == Kind.Workout,
                            it.optInt("rpe").coerceIn(0, 10),
                        )
                    }
                }
            val title =
                session.text("name").ifBlank {
                    moves.take(2).joinToString(" · ") { it.text("name") }.ifBlank { "Workout" }
                }
            records +=
                Entry(
                    kind,
                    day,
                    title,
                    session.number("durationSeconds") / 60,
                    lifts = sets,
                    started = time,
                    id = session.key(kind.name, "$time/$title"),
                )
        }
    }
    require(records.isNotEmpty())
    return Snapshot(Profile(), records.distinctBy { it.id }, "Earlier device backup", missing)
}

fun readImport(context: Context, uri: Uri): Snapshot {
    val source = requireNotNull(context.contentResolver.openInputStream(uri))
    source.buffered().use { stream ->
        stream.mark(4)
        val zip = stream.read() == 'P'.code && stream.read() == 'K'.code
        stream.reset()
        if (zip) return Archive(context).unpack(uri)
        val bytes = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val n = stream.read(buffer)
            if (n < 0) break
            require(bytes.size() + n <= 24 * 1024 * 1024)
            bytes.write(buffer, 0, n)
        }
        val diary = JSONObject(bytes.toString("UTF-8").removePrefix("\uFEFF"))
        return Snapshot(Profile(), parseDiary(diary), "Food diary")
    }
}

private fun foodObject(name: String, grams: Double, facts: List<Double>, diary: Boolean, known: Set<Int>) =
    JSONObject().apply {
        put("name", name)
        put(if (diary) "quantity_g" else "grams", grams)
        foodMetrics.filter { it.ordinal in known }.forEach { put(field(it, diary), facts.getOrNull(it.ordinal)) }
    }

private fun Entry.toFood(diary: Boolean) =
    foodObject(label, grams, nutrients, diary, known).apply {
        put("ingredients", JSONArray(parts.map { foodObject(it.name, it.grams, it.facts, diary, it.known) }))
        if (diary) {
            put("entry_id", id)
            put("time", minute.format(Instant.ofEpochMilli(started).atZone(localZone)))
            put("source", "manually_edited")
            put("note", note)
        } else {
            put("mealType", group.lowercase())
            put("servingSizeGrams", grams)
        }
    }

fun shareLink(row: Entry): String {
    val json = JSONObject().put("v", 1).put("meals", JSONArray().put(row.toFood(false)))
    return "nouri://add-meal?d=" +
        Base64.getUrlEncoder().withoutPadding().encodeToString(json.toString().toByteArray())
}

fun readLink(text: String, day: LocalDate): List<Entry> {
    val link =
        Regex(
                """(?:nouri|fudai)://add-meal\?d=([a-zA-Z0-9_-]+)|https://(?:www\.)?(?:nouri|fud-ai)\.app/add-meal\?d=([a-zA-Z0-9_-]+)"""
            )
            .find(text.take(65000))
            ?: throw UserIssue("Paste a self-contained meal link with its full data.")
    val body =
        JSONObject(
            String(
                Base64.getUrlDecoder().decode(link.groupValues.drop(1).first { it.isNotBlank() }),
                Charsets.UTF_8,
            )
        )
    require(body.getInt("v") == 1)
    val meals = body.rows("meals")
    require(meals.size in 1..50)
    return meals.map { it.meal(day, it.text("mealType"), false) }
}

fun diaryDocument(rows: List<Entry>, start: LocalDate, end: LocalDate): JSONObject {
    val days = JSONArray()
    rows
        .filter { it.day in start..end && it.kind in listOf(Kind.Meal, Kind.Water) }
        .groupBy { it.day }
        .toSortedMap()
        .forEach { (day, records) ->
            val meals = JSONArray()
            records
                .filter { it.kind == Kind.Meal }
                .groupBy { it.group }
                .forEach { (group, items) ->
                    meals.put(
                        JSONObject()
                            .put("type", group.lowercase())
                            .put("items", JSONArray(items.map { it.toFood(true) }))
                    )
                }
            val water =
                records
                    .filter { it.kind == Kind.Water }
                    .map {
                        JSONObject()
                            .put("entry_id", it.id)
                            .put("milliliters", kotlin.math.round(it.amount).toInt())
                            .put(
                                "time",
                                minute.format(Instant.ofEpochMilli(it.started).atZone(localZone)),
                            )
                    }
            days.put(
                JSONObject()
                    .put("date", day.toString())
                    .put("meals", meals)
                    .put("water_entries", JSONArray(water))
            )
        }
    val range = JSONObject().put("start", start.toString()).put("end", end.toString())
    val header =
        JSONObject().put("app", "Nouri").put("format_version", "1.5").put("date_range", range)
    return JSONObject().put("export", header).put("days", days)
}
