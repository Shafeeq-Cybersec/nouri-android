package app.nouri

import androidx.core.content.edit

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject

// Raw fields survive an incomplete decimal, an empty serving count and process recreation.
// A draft never becomes an Entry in the diary, exports or goal calculations until Save.
data class MealDraft(
    val source: Entry,
    val name: String,
    val group: String,
    val note: String,
    val grams: String,
    val scale: String,
    val values: List<String>,
    val joules: Boolean,
) {
    fun serialize() =
        JSONObject()
            .put("source", source.encode())
            .put("name", name)
            .put("group", group)
            .put("note", note)
            .put("grams", grams)
            .put("scale", scale)
            .put("values", JSONArray(values))
            .put("joules", joules)
            .toString()

    fun displayValues(p: Profile): List<String> {
        if (p.joules == joules || values[0].isBlank()) return values
        return values.toMutableList().apply {
            this[0] =
                (values[0].amount() * p.factor(Metric.Energy) /
                        Profile(joules = joules).factor(Metric.Energy))
                    .inputText()
        }
    }
}

fun readDraft(json: String): MealDraft {
    val data = JSONObject(json)
    val inputs = data.getJSONArray("values")
    return MealDraft(
        decodeEntry(data.getJSONObject("source")),
        data.getString("name"),
        data.getString("group"),
        data.getString("note"),
        data.getString("grams"),
        data.getString("scale"),
        Metric.entries.map { inputs.optString(it.ordinal, "") },
        data.getBoolean("joules"),
    )
}

class MealDrafts(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("meal-drafts", Context.MODE_PRIVATE)
    var items by
        mutableStateOf(
            prefs.all.values
                .mapNotNull { runCatching { readDraft(it as String) }.getOrNull() }
                .sortedByDescending { it.source.started }
        )
        private set

    fun put(draft: MealDraft) {
        if (items.firstOrNull { it.source.id == draft.source.id } == draft) return
        items = listOf(draft) + items.filterNot { it.source.id == draft.source.id }
        prefs.edit { putString(draft.source.id, draft.serialize()) }
    }

    fun remove(id: String) {
        if (items.none { it.source.id == id }) return
        items = items.filterNot { it.source.id == id }
        prefs.edit { remove(id) }
    }
}

@Composable
fun ResumeMeals() {
    val b = journal
    val drafts = b.drafts.items
    if (drafts.isEmpty()) return
    var all by rememberSaveable { mutableStateOf(false) }
    Glass(Modifier.fillMaxWidth(), padding = 12, tint = accent) {
        drafts.take(if (all) drafts.size else 1).forEach { draft ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    Cell(
                        Icons.Rounded.EditNote,
                        "Resume meal",
                        draft.name.ifBlank { "Untitled meal" } +
                            " · " +
                            draft.source.day.format(shortDate),
                    ) {
                        b.date = draft.source.day
                        b.open(Panel.EditMeal, draft.source)
                    }
                }
                Orb(Icons.Rounded.Close, "Discard draft", 42, tint = muted) {
                    b.drafts.remove(draft.source.id)
                    b.message("Draft discarded") { b.drafts.put(draft) }
                }
            }
        }
        if (drafts.size > 1)
            Link(if (all) "Show fewer drafts" else "All ${drafts.size} drafts") { all = !all }
    }
}

@Composable
fun ServingShortcuts(scale: String, change: (String) -> Unit) {
    val options = linkedMapOf("¼" to "0.25", "½" to "0.5", "¾" to "0.75", "Full" to "1")
    Choices(
        options.keys.toList(),
        options.entries.firstOrNull { it.value.amount() == scale.amount() }?.key.orEmpty(),
    ) {
        change(options.getValue(it))
    }
}

fun adjustedIngredients(parts: List<Portion>, scales: List<Double>): List<Portion> {
    require(parts.size == scales.size)
    return parts.mapIndexed { i, item ->
        val rate = scales[i]
        require(rate.isFinite() && rate > 0.0)
        item.copy(grams = item.grams * rate, facts = item.facts.map { it * rate })
    }
}

@Composable
fun ItemPortions(parts: List<Portion>, apply: (List<Portion>) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Link(if (open) "Cancel portion changes" else "Adjust individual portions") { open = !open }
    if (!open) return
    var scales by remember(parts) { mutableStateOf(List(parts.size) { "1" }) }
    Glass(Modifier.fillMaxWidth(), padding = 13, tint = accent) {
        Hint(
            "Set how much of each ingredient you ate. Applying replaces the meal totals with the sum of these items."
        )
        parts.forEachIndexed { i, part ->
            Spacer(Modifier.height(12.dp))
            Txt(part.name, 17, ink, semi)
            ServingShortcuts(scales[i]) { s -> scales = scales.toMutableList().apply { set(i, s) } }
            Field("Portion multiplier", scales[i], true) { s ->
                scales = scales.toMutableList().apply { set(i, s) }
            }
        }
        val result =
            remember(parts, scales) {
                runCatching { adjustedIngredients(parts, scales.map { it.amount() }) }
                    .getOrNull()
                    ?.takeIf { items ->
                        items.sumOf { it.grams } <= 999999.0 &&
                            foodMetrics.all { m ->
                                items.sumOf { it.facts.getOrNull(m.ordinal) ?: 0.0 } <= 999999.0
                            }
                    }
            }
        Spacer(Modifier.height(8.dp))
        Action(
            "Apply portions",
            Icons.Rounded.Check,
            Modifier.fillMaxWidth(),
            enabled = result != null,
        ) {
            if (result != null) apply(result)
        }
    }
}
