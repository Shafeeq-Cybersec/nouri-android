package app.nouri

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.foundation.shape.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.*
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal suspend fun request(
    url: String,
    body: JSONObject? = null,
    token: String = "",
    publish: (suspend (String) -> Unit)? = null,
    geminiScan: Boolean = false,
) =
    withContext(Dispatchers.IO) {
        val target = URL(url)
        if (target.protocol != "https" || target.userInfo != null || target.host.isBlank())
            throw UserIssue("Enter an HTTPS endpoint.")
        val c = target.openConnection() as HttpsURLConnection
        try {
            c.instanceFollowRedirects = false
            c.useCaches = false
            c.connectTimeout = 12000
            c.readTimeout = if (geminiScan) 60000 else 45000
            c.setRequestProperty("User-Agent", "NouriAndroid/0.19 (app.nouri.journal)")
            if (geminiScan) {
                require(target.host == "generativelanguage.googleapis.com" && target.port == -1)
                c.setRequestProperty("x-goog-api-key", token)
            } else if (token.isNotBlank()) c.setRequestProperty("Authorization", "Bearer $token")
            if (publish != null)
                c.setRequestProperty("Accept", "text/event-stream, application/json")
            if (body != null) {
                c.doOutput = true
                c.requestMethod = "POST"
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            if (c.responseCode !in 200..299) {
                if (geminiScan && c.responseCode == 503) throw GeminiBusy()
                val reason = when {
                    body == null -> "Product service returned ${c.responseCode}. Try manual entry."
                    c.responseCode == 401 || c.responseCode == 403 -> "Check your API key and model permissions."
                    c.responseCode == 429 -> "Provider limit reached. Check quota or retry later."
                    c.responseCode == 402 -> "Check your provider’s billing settings."
                    c.responseCode == 404 || c.responseCode == 400 -> "Check the endpoint, model name and input type."
                    else -> "Provider returned ${c.responseCode}. Try again later."
                }
                throw UserIssue(reason)
            }
            if (publish != null && c.contentType.orEmpty().startsWith("text/event-stream", true))
                return@withContext c.inputStream.bufferedReader().use {
                    if (geminiScan) JSONObject().put("estimate", GeminiMeal.readStream(it, publish))
                    else readReply(it, publish)
                }
            val response = StringBuilder()
            c.inputStream.bufferedReader().use { r ->
                val buf = CharArray(4096)
                while (true) {
                    val n = r.read(buf)
                    if (n < 0) break
                    response.append(buf, 0, n)
                    if (response.length > 2_000_000) throw UserIssue("Response was too large.")
                }
            }
            val parsed = JSONObject(response.toString())
            if (geminiScan) JSONObject().put("estimate", GeminiMeal.result(parsed)) else parsed
        } finally {
            c.disconnect()
        }
    }

private fun Journal.lookup(code: String, row: Entry) =
    task("Finding product") {
        val result =
            request(
                "https://world.openfoodfacts.org/api/v2/product/$code.json?fields=${(listOf("product_name","nutriments")+profile.productFields).joinToString(",")}"
            )
        val product =
            result.optJSONObject("product") ?: throw UserIssue("Product missing. Add it manually.")
        val facts =
            product.optJSONObject("nutriments") ?: throw UserIssue("Nutrition values are missing.")
        val present = mutableSetOf<Int>()
        val values = productNutrition(facts, present)
        val info =
            profile.productFields
                .mapNotNull { key ->
                    val label = productLabels.getValue(key)
                    product
                        .optString(key)
                        .takeIf { it.isNotBlank() && it != "null" }
                        ?.let { "$label  ·  $it" }
                }
                .joinToString("\n")
        open(
            Panel.EditMeal,
            row.copy(
                code = code,
                known = present,
                source = "Open Food Facts · 100 g or ml",
                label = product.optString("product_name"),
                nutrients = values,
                note =
                    "Open Food Facts contributors · ODbL · per 100 g or 100 ml. Check the package.\n$info"
                        .trim(),
            ),
        )
    }

private fun Journal.estimate(text: String, row: Entry, session: ModelSession, use: ModelUse) =
    task("Estimating meal") {
        val raw =
            ask(
                "Estimate nutrition for the entire meal. Output only a JSON object with name, kcal, protein, carbs and fat. Use numeric grams. Never give medical advice. Description: $text",
                if (use == ModelUse.Scan) listOf(row) else emptyList(), session = session, use = use,
            )
        val j =
            JSONObject(
                raw.substringAfter("\u0060\u0060\u0060json", raw)
                    .trim()
                    .removeSuffix("\u0060\u0060\u0060")
            )
        val values =
            listOf("kcal", "protein", "carbs", "fat").map {
                j.getDouble(it).also { v -> require(v in 0.0..100000.0) }
            }
        open(
            Panel.EditMeal,
            row.copy(
                label = j.getString("name"),
                known = values.indices.toSet(),
                source = "Model estimate",
                nutrients = values,
                note = "Estimated from a description or photo. Confirm portions and nutrients.",
            ),
        )
    }

@Composable
fun ScanMeal(route: Route) {
    val b = journal
    val row = route.entry ?: return
    val codeMode = route.text == "#barcode"
    var text by rememberSaveable { mutableStateOf(if (codeMode) row.code else route.text) }
    val saved =
        b.entries.firstOrNull {
            it.kind in listOf(Kind.Meal, Kind.Favorite) &&
                if (codeMode) it.code == text && text.isNotEmpty()
                else it.label.equals(text.trim(), true)
        }
    if (codeMode) {
        SheetTop("Product barcode")
        Link("Barcode details") { b.open(Panel.ProductFields) }
        val tools = LocalTools.current
        Action("Scan with camera", Icons.Rounded.QrCodeScanner, Modifier.fillMaxWidth(), false) {
            tools.camera(true)
        }
        Field("Barcode", text) { text = it.filter(Char::isDigit).take(14) }
        if (saved != null)
            Action("Use ${saved.label}", Icons.Rounded.Replay, Modifier.fillMaxWidth()) {
                b.open(Panel.EditMeal, saved.fresh(b.date, Kind.Meal))
            }
        Hint(
            "Look up this number with Open Food Facts. Values are per 100 g or 100 ml. Confirm against the package."
        )
        Action(
            "Look up product",
            Icons.Rounded.Search,
            Modifier.fillMaxWidth(),
            enabled = text.length in 8..14,
        ) {
            b.lookup(text, row)
        }
        Action("Enter label manually", modifier = Modifier.fillMaxWidth(), primary = false) {
            b.open(Panel.EditMeal, row.copy(code = text))
        }
    } else {
        SheetTop(if (row.photo.isNotEmpty()) "Review photo" else copyText(R.string.a_describe))
        if (row.photo.isNotEmpty()) {
            Thumbnail(row, 148)
            LocalScan(row) { text = it }
        }
        Field(
            if (row.photo.isBlank()) "Food or quick log" else "What did you eat?",
            text,
            lines = 2,
        ) {
            text = it
        }
        if (row.photo.isBlank()) {
            val draft = remember(text, b.date, b.entries) { logRequest(text, b.date, b.entries) }
            if (draft != null) {
                Glass(Modifier.fillMaxWidth(), tint = readable(mint)) {
                    val metric = Metric.entries.firstOrNull { it.name == draft.kind.name }
                    Txt(
                        if (metric == null) draft.label
                        else
                            "${metric.title}  ·  ${b.profile.show(metric,draft.amount)} ${b.profile.unit(metric)}",
                        18,
                        ink,
                        semi,
                    )
                    Hint("${b.date.format(shortDate)}  ·  Check before saving")
                    Spacer(Modifier.height(10.dp))
                    Action("Review entry", Icons.Rounded.Edit, Modifier.fillMaxWidth()) {
                        b.edit(draft)
                    }
                }
                return
            }
            if (text.isBlank())
                Hint(
                    "Try “250 ml water”, “3,000 steps”, “weight 72 kg” or “repeat” followed by a saved meal name."
                )
        }
        if (saved != null)
            Action("Use saved food", Icons.Rounded.Restaurant, Modifier.fillMaxWidth()) {
                val source = saved.fresh(b.date, Kind.Meal)
                b.open(
                    Panel.EditMeal,
                    if (row.photo.isNotEmpty())
                        source.copy(id = row.id, photo = row.photo, day = row.day)
                    else source,
                )
            }
        val plate = remember(text, row, b.entries) { savedPlate(text, row, b.entries) }
        if (plate != null) {
            Glass(Modifier.fillMaxWidth(), tint = readable(mint)) {
                Txt("From your saved meals", 16, readable(mint), semi)
                Hint(
                    "Portions use the latest match for each name. Review the quantities before logging."
                )
                plate.parts.forEach { part ->
                    Txt(
                        "${part.name}  ·  ${b.profile.show(Metric.Energy,part.facts.first())} ${b.profile.unit(Metric.Energy)}",
                        15,
                        ink,
                        semi,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Action("Review portions", Icons.Rounded.Restaurant, Modifier.fillMaxWidth()) {
                    b.open(Panel.EditMeal, plate)
                }
            }
        } else if (
            text.isBlank() && b.entries.any { it.kind == Kind.Meal || it.kind == Kind.Favorite }
        ) {
            Hint(
                "Combine saved foods by name, for example “half a rice bowl and 150 g yogurt”. Gram amounts need saved weights."
            )
        }
        // Keep the explicit text-only estimate action for a Groq Coach without a scanner.
        // No photo is ever attached to a Coach request from this screen.
        val scanner = b.scanConnection
        val use = if (scanner != null) ModelUse.Scan else ModelUse.Coach
        val session = scanner ?: b.connection?.takeUnless { it.supportsScans }
        if (session != null) {
            val textOnly = use == ModelUse.Coach
            Hint(if (textOnly) "Send just the description to ${session.destination} (${session.model}) for a text estimate. Photos stay on your device."
                else "Send this description${if (row.photo.isNotBlank()) " and attached photo" else ""} to ${session.destination} (${session.model}). Check estimates before saving.")
            if (textOnly && row.photo.isNotEmpty()) Link("Choose an image model") { b.open(Panel.Assistant) }
            Action(
                if (textOnly) "Send text to ${session.destination}" else "Send for estimate",
                Icons.Rounded.AutoAwesome,
                Modifier.fillMaxWidth(),
                enabled = text.isNotBlank() || (!textOnly && row.photo.isNotEmpty()),
            ) {
                b.estimate(text, row, session, use)
            }
        } else if (plate == null && saved == null) {
            Hint("Manual entry works offline. To get estimates, connect a model in Settings.")
            Link("Connect a model") { b.open(Panel.Assistant) }
        }
        val match =
            Regex("""(.+?)\s+(\d+)\s*(?:kcal|calories)?$""", RegexOption.IGNORE_CASE)
                .matchEntire(text.trim())
        Action("Continue manually", Icons.Rounded.Edit, Modifier.fillMaxWidth(), false) {
            b.open(
                Panel.EditMeal,
                row.copy(
                    label = match?.groupValues?.get(1) ?: text,
                    known = if (match != null) setOf(0) else emptySet(),
                    nutrients = match?.let { listOf(it.groupValues[2].amount()) }.orEmpty(),
                ),
            )
        }
    }
}

fun Journal.summary(question: String): String {
    val key = question.lowercase()
    val m =
        Metric.entries
            .sortedByDescending { it.title.length }
            .firstOrNull { key.contains(it.title.lowercase()) }
    val rows = dayRows
    fun report(metric: Metric): String {
        val goal = profile.goal(metric)
        val n = rows.value(metric)
        val left = goal - n
        val u = profile.unit(metric)
        val part =
            if (goal <= 0) ""
            else
                " of ${profile.show(metric,goal)} $u. " +
                    if (left > 0) "${profile.show(metric,left)} $u left" else "Goal reached"
        return "${metric.title}  ·  ${profile.show(metric,n)} $u$part"
    }
    return when {
        "challenge" in key || "pace" in key -> {
            val week = profile.weekOf(today)
            val days = entries.groupBy { it.day }
            val completed = week.count { profile.matches(days[it].orEmpty()) }
            val logged = entries.any { it.day in today.minusDays(14)..today.minusDays(1) }
            "${profile.challenge} · $completed of ${profile.targetDays} days this week. " +
                if (logged)
                    "Your last 14 days suggest a pace of ${trackingSuggestion(entries, profile, today)} days per week. You can change your goal in Progress."
                else "Review your challenge in Progress."
        }
        "workout" in key || "exercise" in key -> {
            val last = entries.firstOrNull { it.kind == Kind.Workout }
            if (last == null)
                "Pick a routine in Workouts to start your first session. You can also create your own exercises."
            else
                "Last session  ·  ${last.label}, ${last.amount.pretty()} minutes on ${last.day.format(shortDate)}. Repeat it from your workout history."
        }
        "streak" in key -> "$streak logged days in your streak. Flex days can bridge a gap."
        "week" in key ->
            (0..6).joinToString("\n") { i ->
                val day = date.minusDays(i.toLong())
                val meals = entries.filter { it.day == day && it.kind == Kind.Meal }
                day.format(shortDate) +
                    "  ·  " +
                    if (meals.isEmpty()) "No meals"
                    else "${meals.value(Metric.Energy).pretty()} kcal"
            }
        m != null -> report(m)
        else ->
            "${date.format(shortDate)}\n" +
                (listOf(Metric.Energy) + macros + Metric.Water).joinToString("\n") { report(it) }
    }
}
