package app.nouri

import android.content.Context
import android.net.Uri
import java.io.File
import java.security.DigestInputStream
import java.security.DigestOutputStream
import java.security.MessageDigest
import androidx.core.content.edit
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.json.JSONArray
import org.json.JSONObject

private fun JSONArray.items() = List(length()) { getJSONObject(it) }

private fun JSONArray.values() =
    List(length()) { getDouble(it).also { n -> require(n.isFinite() && n in 0.0..999999.0) } }

// Earlier files padded absent nutrients with zero. Keep every stored number intact,
// but don't claim that ambiguous legacy zeroes were measurements.
private fun JSONObject.knownFacts(): Set<Int> {
    val values = getJSONArray("facts")
    val fields = optJSONArray("known")
    return if (fields != null) List(fields.length()) { fields.getInt(it) }
        .filter { it in 0 until values.length() }.toSet()
    else (0 until values.length()).filter { values.getDouble(it) != 0.0 }.toSet()
}

private val imageName = Regex("[0-9a-f-]{36}\\.jpg")

fun Entry.encode() =
    JSONObject().apply {
        put("id", id)
        put("kind", kind.name)
        put("date", day.toString())
        put("name", label)
        put("value", amount)
        put("facts", JSONArray(nutrients))
        put("known", JSONArray(known.sorted()))
        put("source", source)
        if (bundle.isNotBlank()) put("bundle", bundle)
        distanceKm?.let { put("km", it) }
        put("category", group)
        put("note", note)
        put("picture", photo)
        put("barcode", code)
        put("grams", grams)
        put(
            "parts",
            JSONArray(
                parts.map {
                    JSONObject()
                        .put("name", it.name)
                        .put("g", it.grams)
                        .put("facts", JSONArray(it.facts))
                        .put("known", JSONArray(it.known.sorted()))
                }
            ),
        )
        put("start", started)
        put(
            "sets",
            JSONArray(
                lifts.map {
                    JSONObject()
                        .put("move", it.move)
                        .put("reps", it.reps)
                        .put("kg", it.kg)
                        .put("done", it.done)
                        .put("effort", it.effort)
                        .put("seconds", it.seconds)
                }
            ),
        )
    }

fun decodeEntry(j: JSONObject): Entry {
    val sets =
        j.getJSONArray("sets").items().map {
            Lift(
                it.getString("move"),
                it.getInt("reps"),
                it.getDouble("kg"),
                it.getBoolean("done"),
                it.optInt("effort").coerceIn(0, 10),
                it.optInt("seconds").coerceIn(0, 86400),
            )
        }
    val result =
        Entry(
            Kind.valueOf(j.getString("kind")),
            LocalDate.parse(j.getString("date")),
            j.getString("name"),
            j.getDouble("value"),
            j.getJSONArray("facts").values(),
            j.getString("category"),
            j.getString("note"),
            j.getString("picture"),
            j.getString("barcode"),
            sets,
            j.getLong("start"),
            j.getString("id"),
            j.optJSONArray("parts")?.items().orEmpty().map {
                Portion(it.getString("name"), it.getDouble("g"), it.getJSONArray("facts").values(), it.knownFacts())
            },
            j.optDouble("grams", 0.0),
            known = j.knownFacts(),
            source = j.optString("source"),
            distanceKm = if (j.isNull("km")) null else j.getDouble("km"),
            bundle = j.optString("bundle").take(80),
        )
    require(result.distanceKm == null || result.distanceKm.isFinite() && result.distanceKm > 0)
    require(result.photo.isEmpty() || imageName.matches(result.photo))
    require(result.grams.isFinite() && result.grams >= 0.0)
    require(result.parts.all { it.grams.isFinite() && it.grams >= 0.0 })
    require(result.lifts.all { it.kg.isFinite() && it.kg >= 0.0 && it.reps >= 0 })
    require(result.id.length in 1..80 && result.amount.isFinite() && result.amount >= 0)
    return result
}

fun Profile.encode() =
    JSONObject().apply {
        put("name", name)
        put("goals", JSONArray(goals))
        put("accent", accent)
        put("mode", style)
        put("lb", pounds)
        put("oz", ounces)
        put("kj", joules)
        put("sunday", sunday)
        put("water", hydration)
        put("avoid", allergies)
        put("rest", rest)
        put("fast", fastHours)
        put("alarm", reminder)
        put("ready", configured)
        put("tabs", JSONArray(tabs))
        put("endpoint", endpoint)
        put("model", model)
        put("tiles", JSONArray(tiles.map { it.name }))
        put("shortcuts", JSONArray(shortcuts))
        put("glass", glassMl)
        put("aim", aim)
        put("challenge", challenge)
        put("days", targetDays)
        put("targetWeight", targetWeight)
        put("alerts", JSONArray(alerts))
        put("alertDays", JSONArray(alertDays))
        put("reminderTypes", JSONObject().apply {
            reminderTypes.forEach { (at, type) -> put(at.toString(), type.name) }
        })
        put("quietStart", quietStart)
        put("quietEnd", quietEnd)
        put("reducedMotion", reducedMotion)
        put("productFields", JSONArray(productFields))
        put("flexDays", JSONArray(flexDays.sorted().map { it.toString() }))
        put("cuisine", cuisine)
        put("personalized", personalized)
        plan?.let { inputs ->
            put("plan", JSONObject().apply {
                put("goal", inputs.goal.name)
                put("age", inputs.age)
                put("sex", inputs.sex.name)
                put("cm", inputs.cm)
                put("activity", inputs.activity.name)
                put("pace", inputs.pace.name)
            })
        }
    }

fun decodeProfile(j: JSONObject): Profile {
    val defaults = Profile()
    val goals = j.getJSONArray("goals").values()
    val tabs = j.optJSONArray("tabs")?.let { a -> List(a.length()) { a.getInt(it) } }
    fun ints(key: String) =
        j.optJSONArray(key)?.let { a -> List(a.length()) { a.getInt(it) } }.orEmpty()
    val cards =
        j.optJSONArray("tiles")?.let { a ->
            List(a.length()) { i -> foodMetrics.drop(1).find { it.name == a.getString(i) } }
                .filterNotNull()
                .distinct()
        }
    return Profile(
        j.optString("name"),
        defaults.goals.mapIndexed { i, v -> goals.getOrElse(i) { v } },
        j.optInt("accent", defaults.accent).takeIf { it in swatches.indices } ?: defaults.accent,
        j.optString("mode", "Dark"),
        j.optBoolean("lb"),
        j.optBoolean("oz"),
        j.optBoolean("kj"),
        j.optBoolean("sunday"),
        j.optBoolean("water", true),
        j.optString("avoid"),
        j.optInt("rest", 90).coerceIn(0, 600),
        j.optInt("fast", 16).coerceIn(1, 48),
        j.optInt("alarm", -1).coerceIn(-1, 23),
        j.optBoolean("ready"),
        currentModel(j.optString("endpoint"), j.optString("model")),
        j.optString("endpoint"),
        tabs?.takeIf { it.sorted() == defaults.tabs } ?: defaults.tabs,
        cards?.takeIf { it.size == 3 } ?: defaults.tiles,
        (ints("shortcuts") + defaults.shortcuts).filter { it in defaults.shortcuts }.distinct(),
        j.optInt("glass").coerceIn(0, 3000),
        j.optString("aim", defaults.aim),
        j.optString("challenge", defaults.challenge),
        j.optInt("days", defaults.targetDays).coerceIn(1, 7),
        j.optDouble("targetWeight", 0.0).coerceIn(0.0, 9999.0),
        ints("alerts").filter { it in 0..1439 }.distinct().take(8),
        ints("alertDays").filter { it in 1..7 }.distinct().ifEmpty { defaults.alertDays },
        j.optBoolean("reducedMotion", false),
        j.optJSONArray("productFields")?.let { fields ->
            val saved = (0 until fields.length()).map { fields.optString(it) }
            productOptions.filter { it in saved }
        } ?: defaultProductFields,
        j.optJSONArray("flexDays")
            ?.let { days ->
                (0 until days.length())
                    .mapNotNull { index ->
                        runCatching { java.time.LocalDate.parse(days.getString(index)) }.getOrNull()
                    }
                    .toSet()
            }
            .orEmpty(),
        cuisine = j.optString("cuisine").takeIf { it in cuisines } ?: "Worldwide",
        personalized = j.optBoolean("personalized"),
        reminderTypes = buildMap {
            val types = j.optJSONObject("reminderTypes")
            for (at in ints("alerts").filter { it in 0..1439 }.distinct().take(8)) {
                ReminderType.entries.find { it.name == types?.optString(at.toString()) }?.let { put(at, it) }
            }
        },
        quietStart = j.optInt("quietStart", -1).takeIf { it in 0..1439 } ?: -1,
        quietEnd = j.optInt("quietEnd", -1).takeIf { it in 0..1439 } ?: -1,
        plan = j.optJSONObject("plan")?.let { plan ->
            runCatching {
                PlanInputs(
                    PlanGoal.valueOf(plan.getString("goal")),
                    plan.getInt("age"),
                    PlanSex.valueOf(plan.getString("sex")),
                    plan.getDouble("cm"),
                    PlanActivity.valueOf(plan.getString("activity")),
                    PlanPace.valueOf(plan.getString("pace")),
                ).takeIf { it.supported }
            }.getOrNull()
        },
    )
}

data class Snapshot(
    val profile: Profile,
    val entries: List<Entry>,
    val source: String = "Nouri ZIP",
    val missing: Int = 0,
)

class Archive(private val context: Context) {
    private val prefs = context.getSharedPreferences("nouri-1", Context.MODE_PRIVATE)
    internal val hasProfile get() = prefs.contains("settings")
    val images = File(context.filesDir, "meals").apply { mkdirs() }

    internal fun readProfile(): Profile =
        prefs.getString("settings", null)?.let { decodeProfile(JSONObject(it)) } ?: Profile()

    fun read(): Snapshot {
        val profile = readProfile()
        val rows =
            prefs.all
                .filterKeys { it.startsWith("row:") }
                .values
                .map { decodeEntry(JSONObject(it as String)) }
        return Snapshot(profile, rows.sortedWith(diaryOrder))
    }

    fun write(
        change: Collection<Entry> = emptyList(),
        deleted: Collection<String> = emptyList(),
        profile: Profile? = null,
    ) {
        prefs.edit {
            deleted.forEach { remove("row:$it") }
            change.forEach { putString("row:${it.id}", it.encode().toString()) }
            profile?.let { putString("settings", it.encode().toString()) }
        }
    }

    fun backup(uri: Uri, data: Snapshot) = backup(data) { uri }

    // Validate the whole snapshot before opening a destination for truncation, including
    // for scheduled copies. Spool JSON one record at a time to bound peak heap usage.
    internal fun backup(data: Snapshot, destination: () -> Uri) {
        val limits = BackupLimits()
        val photos = data.entries.map { it.photo }.filter { it.isNotEmpty() }.distinct().associateWith { name ->
            if (!imageName.matches(name)) throw UserIssue("Check the photo names in Photo storage.")
            val image = File(images, name)
            val size = image.length()
            if (!image.isFile || !image.canRead() || size == 0L)
                throw UserIssue("A photo is missing. Review Photo storage before backing up.")
            limits.add(size)
            size
        }
        val manifest = File.createTempFile("nouri-journal-", ".json", context.cacheDir)
        try {
            manifest.outputStream().buffered().use { out ->
                var count = 0L
                fun append(text: String) {
                    val bytes = text.toByteArray()
                    count += bytes.size
                    BackupLimits.checkEntry(count)
                    out.write(bytes)
                }
                append("""{"format":"nouri-1","settings":""")
                val settings = data.profile.encode()
                decodeProfile(settings)
                append(settings.toString())
                append(""","entries":[""")
                data.entries.forEachIndexed { i, entry ->
                    if (i > 0) append(",")
                    val encoded = entry.encode()
                    // Use the same validation as import before opening the destination.
                    decodeEntry(encoded)
                    append(encoded.toString())
                }
                append("]}")
                limits.add(count)
            }
            val digest = MessageDigest.getInstance("SHA-256")
            val uri = destination()
            val stream = requireNotNull(context.contentResolver.openOutputStream(uri, "wt"))
            var written = 0L
            val sink = object : java.io.FilterOutputStream(stream.buffered()) {
                override fun write(b: Int) { out.write(b); written++ }
                override fun write(b: ByteArray, off: Int, len: Int) {
                    out.write(b, off, len)
                    written += len
                }
            }
            ZipOutputStream(DigestOutputStream(sink, digest)).use { zip ->
                fun writePart(name: String, file: File, expected: Long) {
                    zip.putNextEntry(ZipEntry(name))
                    file.inputStream().use { input ->
                        val buffer = ByteArray(32 * 1024)
                        var remaining = expected
                        while (remaining > 0) {
                            val n = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                            if (n <= 0) throw UserIssue("A file changed during backup. Try again.")
                            zip.write(buffer, 0, n)
                            remaining -= n
                        }
                        if (input.read() != -1) throw UserIssue("A file changed during backup. Try again.")
                    }
                    zip.closeEntry()
                }
                writePart("journal.json", manifest, manifest.length())
                photos.forEach { (name, size) -> writePart(name, File(images, name), size) }
            }
            // Include the ZIP directory and trailer in the read-back check. A provider may
            // silently truncate a write, or defer a failed upload until the file is closed.
            val expected = digest.digest()
            val stored = context.contentResolver.openInputStream(uri)
                ?: throw UserIssue("Couldn’t verify the backup. Choose a readable folder.")
            DigestInputStream(stored, digest).use {
                val buffer = ByteArray(32 * 1024)
                var remaining = written
                while (remaining > 0) {
                    val n = it.read(buffer, 0, minOf(remaining, buffer.size.toLong()).toInt())
                    if (n <= 0) throw UserIssue("Saved backup is incomplete. Try another folder.")
                    remaining -= n
                }
                if (it.read() != -1) throw UserIssue("Backup size changed. Try another folder.")
            }
            if (!expected.contentEquals(digest.digest()))
                throw UserIssue("The saved backup is incomplete. Choose another folder and retry.")
        } finally {
            manifest.delete()
        }
    }

    // Decode everything before merging. Never use a path supplied by the archive as a destination.
    fun unpack(uri: Uri): Snapshot {
        val photos = mutableMapOf<String, String>()
        var json: JSONObject? = null
        var previous = false
        val paths = mutableSetOf<String>()
        val pastPhoto =
            Regex("photos/[A-Za-z0-9._-]+[.](jpg|jpeg|png|webp)", RegexOption.IGNORE_CASE)
        val outputs = mutableListOf<File>()
        try {
            ZipInputStream(requireNotNull(context.contentResolver.openInputStream(uri)).buffered())
                .use { zip ->
                    val limits = BackupLimits()
                    while (true) {
                        val name = zip.nextEntry?.name ?: break
                        require(paths.add(name))
                        if (name == "photos/") {
                            limits.add(0)
                            require(zip.read() == -1)
                            continue
                        }
                        val manifest = name == "journal.json" || name == "backup.json"
                        require(manifest || imageName.matches(name) || pastPhoto.matches(name))
                        val data = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        while (true) {
                            val n = zip.read(buffer)
                            if (n <= 0) break
                            limits.checkNext(data.size().toLong() + n)
                            data.write(buffer, 0, n)
                        }
                        limits.add(data.size().toLong())
                        if (manifest) {
                            require(json == null)
                            previous = name == "backup.json"
                            json = JSONObject(data.toString("UTF-8"))
                        } else {
                            val dest = File(images, "${java.util.UUID.randomUUID()}.jpg")
                            outputs.add(dest)
                            dest.outputStream().use { data.writeTo(it) }
                            photos[name.removePrefix("photos/")] = dest.name
                        }
                    }
                }
            val root = requireNotNull(json)
            if (previous) return previousBackup(root, photos)
            require(root.getString("format") == "nouri-1")
            val items =
                root.getJSONArray("entries").items().map {
                    val row = decodeEntry(it)
                    if (row.photo.isEmpty()) row else row.copy(photo = photos.getValue(row.photo))
                }
            return Snapshot(
                decodeProfile(root.getJSONObject("settings")),
                items.distinctBy { it.id },
            )
        } catch (e: Exception) {
            outputs.forEach { it.delete() }
            throw e
        }
    }

    fun csv(uri: Uri, records: List<Entry>) {
        requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).bufferedWriter().use {
            out ->
            out.appendLine(
                "Date,Type,Name,Category,Quantity (ml/kg/min/count)," +
                    foodMetrics.joinToString(",") { "${it.title} (${it.unit})" } +
                    ",Notes,Sets,Grams,Ingredients"
            )
            for (row in records) {
                fun quoted(text: String): String {
                    val safe =
                        if (text.trimStart().firstOrNull() in listOf('=', '+', '-', '@')) "'$text"
                        else text
                    return "\"" + safe.replace("\"", "\"\"") + "\""
                }
                val setText =
                    row.lifts.joinToString(" | ") { "${it.move} ${it.reps} x ${it.kg} kg" }
                out.appendLine(
                    (listOf(row.day, row.kind, quoted(row.label), quoted(row.group), row.amount) +
                            foodMetrics.map(row::nutrient) +
                            listOf(
                                quoted(row.note),
                                quoted(setText),
                                row.grams,
                                quoted(row.parts.joinToString(" | ") { it.name }),
                            ))
                        .joinToString(",")
                )
            }
        }
    }
}
