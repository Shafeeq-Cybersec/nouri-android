package app.nouri

import android.util.AtomicFile
import java.io.File
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject

internal data class PreviousScan(val meal: DetectedMeal, val local: Boolean)

// Keep only a bounded set of original estimates in app-private, disposable storage.
// No image copies, notes, request bodies, model credentials or diary IDs.
internal class ScanCache(cacheDir: File) {
    private val dir = File(cacheDir, "meal-estimates-v1")

    fun key(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(16384)
            while (true) {
                val size = input.read(buffer)
                if (size < 0) break
                digest.update(buffer, 0, size)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun file(key: String): File {
        require(key.matches(Regex("[a-f0-9]{64}")))
        return File(dir, "$key.json")
    }

    @Synchronized
    fun lookup(key: String): PreviousScan? {
        val f = file(key)
        if (!f.isFile) return null
        return try {
            require(
                f.length() in 1..131072L && System.currentTimeMillis() - f.lastModified() in 0..TTL
            )
            val json = JSONObject(AtomicFile(f).readFully().toString(Charsets.UTF_8))
            require(json.getString("key") == key)
            val list = json.getJSONArray("foods")
            require(list.length() in 1..24)
            val foods =
                List(list.length()) { i ->
                    val o = list.getJSONObject(i)
                    val grams = o.getDouble("g")
                    val perUnit = o.getDouble("per")
                    require(grams in .01..10000.0 && perUnit in .01..10000.0)
                    val vector = o.getJSONArray("facts")
                    require(vector.length() in 4..Metric.entries.size)
                    val facts = List(vector.length()) { vector.getDouble(it) }
                    require(facts.all { it.isFinite() && it in 0.0..999999.0 })
                    val known = o.getJSONArray("known")
                    val indices = List(known.length()) { known.getInt(it) }.toSet()
                    require(indices.all { it in facts.indices } && (0..3).all { it in indices })
                    val label = o.getString("label")
                    val pin =
                        if (o.has("x"))
                            FoodPin(label, o.getDouble("x").toFloat(), o.getDouble("y").toFloat())
                        else null
                    require(pin == null || (pin.x in 0f..1f && pin.y in 0f..1f))
                    DetectedFood(
                        Portion(label, grams, facts, indices),
                        pin,
                        o.getString("unit"),
                        perUnit,
                        source = ScanSource.valueOf(o.getString("source")),
                        reference = o.getString("ref"),
                    )
                }
            require(foods.sumOf { it.grams } <= 10000 && foods.atSize(ScanSize.Medium) != null)
            PreviousScan(DetectedMeal(json.getString("name"), foods), json.getBoolean("local"))
        } catch (_: Exception) {
            f.delete()
            null
        }
    }

    @Synchronized
    fun save(key: String, estimate: PreviousScan) {
        val foods = JSONArray()
        for (food in estimate.meal.foods) {
            val p = food.portion()
            val record =
                JSONObject()
                    .put("label", p.name)
                    .put("g", p.grams)
                    .put("facts", JSONArray(p.facts))
                    .put("known", JSONArray(p.known))
                    .put("unit", food.unit)
                    .put("per", food.perUnit)
                    .put("source", food.source.name)
                    .put("ref", food.reference)
            food.pin?.let { record.put("x", it.x.toDouble()).put("y", it.y.toDouble()) }
            foods.put(record)
        }
        val data =
            JSONObject()
                .put("key", key)
                .put("name", estimate.meal.name)
                .put("local", estimate.local)
                .put("foods", foods)
                .toString()
                .toByteArray()
        dir.mkdirs()
        val target = file(key)
        val atomic = AtomicFile(target)
        val stream = atomic.startWrite()
        try {
            stream.write(data)
            atomic.finishWrite(stream)
        } catch (e: Exception) {
            atomic.failWrite(stream)
            throw e
        }
        dir.listFiles()
            ?.filter { it.extension == "json" && it != target }
            ?.sortedByDescending { it.lastModified() }
            ?.forEachIndexed { i, f ->
                if (i >= 31 || System.currentTimeMillis() - f.lastModified() > TTL) f.delete()
            }
    }

    @Synchronized fun forget(key: String) = AtomicFile(file(key)).delete()

    companion object {
        private const val TTL = 7L * 24 * 60 * 60 * 1000
    }
}
