package app.nouri

import java.io.BufferedReader
import org.json.JSONArray
import org.json.JSONObject

// The source lists nutrient masses in grams. Convert to each diary field's native unit.
private val productKeys =
    mapOf(
        Metric.Energy to "energy-kcal",
        Metric.Protein to "proteins",
        Metric.Carbs to "carbohydrates",
        Metric.Fat to "fat",
        Metric.Fiber to "fiber",
        Metric.Sugar to "sugars",
        Metric.Sodium to "sodium",
        Metric.AddedSugar to "added-sugars",
        Metric.SaturatedFat to "saturated-fat",
        Metric.MonounsaturatedFat to "monounsaturated-fat",
        Metric.PolyunsaturatedFat to "polyunsaturated-fat",
        Metric.TransFat to "trans-fat",
        Metric.Cholesterol to "cholesterol",
        Metric.Caffeine to "caffeine",
        Metric.Potassium to "potassium",
        Metric.Calcium to "calcium",
        Metric.Iron to "iron",
        Metric.Magnesium to "magnesium",
        Metric.Zinc to "zinc",
        Metric.VitaminA to "vitamin-a",
        Metric.VitaminC to "vitamin-c",
        Metric.VitaminD to "vitamin-d",
        Metric.VitaminB12 to "vitamin-b12",
        Metric.VitaminE to "vitamin-e",
        Metric.VitaminK to "vitamin-k",
        Metric.Folate to "folates",
        Metric.Omega3 to "omega-3-fat",
    )

fun productNutrition(facts: JSONObject, present: MutableSet<Int>? = null, allowMissingEnergy: Boolean = false) = nutrientVector { m ->
    val raw = facts.optDouble(productKeys.getValue(m) + "_100g", Double.NaN)
    val n = if (m == Metric.Energy && raw.isNaN()) facts.optDouble("energy-kj_100g", Double.NaN) / 4.184 else raw
    val factor =
        when (m.unit) {
            "mg" -> 1000.0
            "mcg" -> 1_000_000.0
            else -> 1.0
        }
    (n * factor).takeIf { it in 0.0..999999.0 }?.also { present?.add(m.ordinal) }
        ?: if (m == Metric.Energy && !allowMissingEnergy) throw UserIssue("Calories are missing. Enter the label details.")
        else 0.0
}

// Bound the response before decoding a line. An interrupted event stream must not become
// a permanent, apparently complete answer in the diary.
suspend fun readReply(reader: BufferedReader, publish: suspend (String) -> Unit): JSONObject {
    val output = StringBuilder()
    val line = StringBuilder()
    var done = false
    var received = 0
    var lastUpdate = 0L
    while (!done) {
        val n = reader.read()
        if (++received > 2_000_000) throw UserIssue("Response was too large.")
        if (n >= 0 && n != 10) {
            if (n != 13) line.append(n.toChar())
            continue
        }
        val raw = line.toString().removePrefix("\uFEFF")
        line.clear()
        if (raw.startsWith("data:")) {
            val body = raw.drop(5).trim()
            if (body == "[DONE]") done = true
            else if (body.isNotEmpty()) {
                val event = JSONObject(body)
                if (event.has("error")) throw UserIssue("The connected model stopped. Try again.")
                val choice = event.optJSONArray("choices")?.optJSONObject(0)
                val delta = choice?.optJSONObject("delta")
                if (delta != null && !delta.isNull("content")) {
                    output.append(delta.getString("content"))
                    if (output.length > 64000) throw UserIssue("The response was too long.")
                    if (System.nanoTime() - lastUpdate > 65_000_000L) {
                        publish(output.toString())
                        lastUpdate = System.nanoTime()
                    }
                }
                when (choice?.optString("finish_reason")) {
                    "stop" -> done = true
                    "length",
                    "content_filter" ->
                        throw UserIssue("The provider returned an incomplete answer.")
                }
            }
        }
        if (n < 0) break
    }
    if (!done || output.isBlank())
        throw UserIssue("Incomplete response. Try again with live text off.")
    val result = output.toString().trim()
    publish(result)
    return JSONObject()
        .put(
            "choices",
            JSONArray().put(JSONObject().put("message", JSONObject().put("content", result))),
        )
}
