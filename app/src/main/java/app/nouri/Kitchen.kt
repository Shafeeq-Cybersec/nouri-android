package app.nouri

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.*

private data class Shortcut(
    val icon: ImageVector,
    val name: String,
    val hint: String,
    val tint: Color,
    val tap: () -> Unit,
)

@Composable
private fun shortcuts(): List<Shortcut> {
    val b = journal
    return listOf(
        Shortcut(
            Icons.Rounded.Edit,
            copyText(R.string.a_manual),
            copyText(R.string.hint_manual),
            readable(mint),
        ) {
            b.open(Panel.EditMeal, b.newMeal(), "simple")
        },
        Shortcut(
            Icons.Rounded.Search,
            copyText(R.string.a_find_food),
            copyText(R.string.hint_find),
            accent,
        ) {
            b.open(Panel.Food, text = "quick")
        },
        Shortcut(
            Icons.Rounded.PhotoCamera,
            copyText(R.string.a_snap),
            copyText(R.string.hint_snap),
            readable(gold),
        ) {
            b.open(Panel.Photos)
        },
        Shortcut(
            Icons.Rounded.Mic,
            copyText(R.string.a_describe),
            copyText(R.string.hint_describe),
            readable(rose),
        ) {
            b.open(Panel.Scan, b.newMeal())
        },
        Shortcut(
            Icons.Rounded.QrCodeScanner,
            copyText(R.string.a_barcode),
            copyText(R.string.hint_barcode),
            readable(sky),
        ) {
            b.open(Panel.Scan, b.newMeal(), "#barcode")
        },
        Shortcut(Icons.Rounded.WaterDrop, copyText(R.string.n_water), "", readable(sky)) {
            b.open(Panel.Number, Entry(Kind.Water, b.date))
        },
        Shortcut(Icons.Rounded.MonitorWeight, copyText(R.string.a_weight), "", readable(mint)) {
            b.open(Panel.Number, Entry(Kind.Weight, b.date))
        },
        Shortcut(
            Icons.AutoMirrored.Rounded.DirectionsWalk,
            copyText(R.string.a_steps),
            "",
            readable(gold),
        ) {
            b.open(Panel.Number, Entry(Kind.Steps, b.date))
        },
        Shortcut(Icons.Rounded.HourglassTop, copyText(R.string.a_fasting), "", accent) {
            b.open(Panel.Fasting)
        },
        Shortcut(Icons.Rounded.FitnessCenter, copyText(R.string.a_workout), "", readable(rose)) {
            b.select(4)
        },
        Shortcut(
            Icons.Rounded.Restaurant,
            copyText(R.string.a_recipe),
            copyText(R.string.hint_recipe),
            readable(mint),
        ) {
            b.open(Panel.Recipe)
        },
        Shortcut(Icons.Rounded.Link, copyText(R.string.a_link), "", accent) {
            b.sharedMeals = emptyList()
            b.open(Panel.Links)
        },
    )
}

@Composable
fun AddMenu() {
    val b = journal
    SheetTop(copyText(R.string.a_add_day))
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Hint(b.date.format(shortDate))
        Link(copyText(R.string.a_customize)) { b.open(Panel.Layout) }
    }
    val actions = shortcuts()
    val order = b.profile.shortcuts.map { actions[it] }
    val ruler = androidx.compose.ui.text.rememberTextMeasurer()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val longest =
        order
            .take(6)
            .flatMap { it.name.split(" ") }
            .maxOf { word ->
                ruler
                    .measure(
                        word,
                        style =
                            androidx.compose.ui.text.TextStyle(fontWeight = semi, fontSize = 14.sp),
                        softWrap = false,
                    )
                    .size
                    .width
            }
    val minTile = with(density) { longest.toDp() } + 19.dp
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val count =
            when {
                density.fontScale > 1.32f -> 1
                maxWidth >= 310.dp &&
                    density.fontScale <= 1.18f &&
                    minTile * 3 + 16.dp <= maxWidth -> 3
                minTile * 2 + 8.dp <= maxWidth -> 2
                else -> 1
            }
        if (count == 1) {
            Glass(Modifier.fillMaxWidth(), padding = 9) {
                order.take(6).forEach { item ->
                    Cell(item.icon, item.name, color = item.tint, tap = item.tap)
                }
            }
        } else
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                order.take(6).chunked(count).forEach { group ->
                    Row(
                        Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        group.forEach { item ->
                            Column(
                                Modifier.weight(1f)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(ink.copy(alpha = .047f))
                                    .clickable(onClick = item.tap)
                                    .heightIn(min = 102.dp)
                                    .padding(horizontal = 6.dp, vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Glyph(item.icon, item.tint, 46)
                                Spacer(Modifier.height(8.dp))
                                Txt(item.name, 14, ink, semi, center = true)
                            }
                        }
                    }
                }
            }
    }
    Glass(Modifier.fillMaxWidth(), padding = 10) {
        order.drop(6).forEachIndexed { i, item ->
            if (i != 0)
                HorizontalDivider(Modifier.padding(start = 49.dp), color = ink.copy(alpha = .06f))
            Cell(item.icon, item.name, item.hint, item.tint, tap = item.tap)
        }
    }
}

@Composable
fun LayoutSettings() {
    val b = journal
    val p = b.profile
    val actions = shortcuts()
    SheetTop("Make it yours")
    Heading("Dashboard nutrients")
    Hint("Choose three nutrients to show on Today.")
    p.tiles.forEachIndexed { i, current ->
        val options = foodMetrics.drop(1).filter { it !in p.tiles || it == current }
        Choices(options.map { it.title }, current.title) { name ->
            val updated = p.tiles.toMutableList()
            updated[i] = options.first { it.title == name }
            b.configure(p.copy(tiles = updated))
        }
    }
    Heading("Quick water")
    Hint("The + button on Home adds this amount.")
    val m = Metric.Water
    val volumes = if (p.ounces) listOf(4, 8, 12, 16, 20) else listOf(150, 200, 250, 350, 500, 750)
    Choices(volumes.map { "$it ${p.unit(m)}" }, "${p.show(m,p.quickGlass())} ${p.unit(m)}") {
        b.configure(
            p.copy(
                glassMl =
                    kotlin.math.round(it.substringBefore(" ").toDouble() / p.factor(m)).toInt()
            )
        )
    }
    Heading("Add menu")
    Glass(Modifier.fillMaxWidth(), padding = 10) {
        p.shortcuts.forEachIndexed { i, id ->
            val action = actions[id]
            fun move(to: Int) {
                val order = p.shortcuts.toMutableList()
                order.add(to, order.removeAt(i))
                b.configure(p.copy(shortcuts = order))
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Glyph(action.icon, action.tint, 32)
                Txt(action.name, 15, ink, semi, Modifier.weight(1f).padding(start = 8.dp))
                IconButton({ move(i - 1) }, enabled = i > 0) {
                    Icon(Icons.Rounded.ArrowUpward, "Move ${action.name} up")
                }
                IconButton({ move(i + 1) }, enabled = i < p.shortcuts.lastIndex) {
                    Icon(Icons.Rounded.ArrowDownward, "Move ${action.name} down")
                }
            }
        }
    }
    Link("Restore defaults") {
        b.configure(p.copy(tiles = macros, shortcuts = Profile().shortcuts, glassMl = 0))
    }
}

@Composable
fun SharedFood() {
    val b = journal
    var raw by rememberSaveable { mutableStateOf("") }
    SheetTop(copyText(R.string.a_link))
    if (b.sharedMeals.isEmpty()) {
        OutlinedTextField(
            raw,
            { raw = it.take(65000) },
            Modifier.fillMaxWidth(),
            label = { Text("Paste a Nouri link") },
            maxLines = 4,
            shape = RoundedCornerShape(18.dp),
        )
        Action(
            "Preview",
            Icons.Rounded.Visibility,
            Modifier.fillMaxWidth(),
            enabled = raw.isNotBlank(),
        ) {
            b.previewMeal(raw)
        }
    } else {
        Hint(
            "Review before adding to ${b.date.format(shortDate)}. Tap a single meal to edit its portions."
        )
        b.sharedMeals.forEach {
            Cell(
                Icons.Rounded.Restaurant,
                it.label,
                "${it.nutrient(Metric.Energy).pretty()} kcal · ${it.group}",
            ) {
                b.edit(it)
            }
        }
        Action("Add to diary", Icons.Rounded.Add, Modifier.fillMaxWidth()) {
            b.repeat(b.sharedMeals)
            b.sharedMeals = emptyList()
        }
    }
}

fun portionMeal(base: Entry, parts: List<Portion>, yield: Double, portion: Double): Entry {
    require(parts.isNotEmpty() && yield > 0 && portion > 0)
    val scale = portion / yield
    val totals = nutrientVector { m ->
        parts.sumOf { it.facts.getOrNull(m.ordinal) ?: 0.0 } * scale
    }
    require(totals.all { it in 0.0..999999.0 })
    return base.copy(
        amount = portion,
        nutrients = totals,
        known = parts.completeFields(),
        source = "Recipe",
        grams = parts.sumOf { it.grams } * scale,
        parts =
            parts.map { part ->
                part.copy(grams = part.grams * scale, facts = part.facts.map { it * scale })
            },
    )
}

@Composable
fun Recipe(existing: Entry?) {
    val b = journal
    val base = remember { existing ?: b.newMeal() }
    var title by rememberSaveable { mutableStateOf(base.label) }
    var parts by remember { mutableStateOf(base.parts) }
    var batch by rememberSaveable {
        mutableStateOf((base.amount.takeIf { it > 0 } ?: 1.0).pretty())
    }
    var servings by rememberSaveable { mutableStateOf(batch) }
    var name by rememberSaveable { mutableStateOf("") }
    var grams by rememberSaveable { mutableStateOf("") }
    var facts by remember { mutableStateOf(List(Metric.entries.size) { "" }) }
    var details by rememberSaveable { mutableStateOf(false) }
    val p = b.profile
    var selected by remember { mutableIntStateOf(-1) }
    val result =
        remember(parts, batch, servings) {
            runCatching { portionMeal(base, parts, batch.amount(), servings.amount()) }.getOrNull()
        }
    SheetTop("Recipe builder")
    Field("Recipe name", title) { title = it }
    Glass(Modifier.fillMaxWidth(), tint = accent) {
        Txt(
            "${p.show(Metric.Energy,result?.nutrient(Metric.Energy) ?: 0.0)} ${p.unit(Metric.Energy)}",
            30,
            ink,
            bold,
        )
        Hint("${parts.size} ingredients  ·  ${result?.grams?.pretty() ?: "0"} g in your portion")
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Field("Servings made", batch, true, Modifier.weight(1f)) { batch = it }
            Field("My servings", servings, true, Modifier.weight(1f)) { servings = it }
        }
    }
    if (parts.isNotEmpty()) Heading("Ingredients")
    parts.forEachIndexed { i, item ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier.weight(1f).clickable {
                    name = item.name
                    grams = item.grams.inputText()
                    facts =
                        Metric.entries.map { m ->
                            item.facts
                                .getOrNull(m.ordinal)
                                ?.takeIf { m.ordinal in item.known }
                                ?.let { (it * p.factor(m)).inputText() }
                                .orEmpty()
                        }
                    selected = i
                }
            ) {
                Txt(item.name, 16, ink, semi)
                Hint(
                    "${item.grams.pretty()} g · ${p.show(Metric.Energy,item.facts.firstOrNull() ?: 0.0)} ${p.unit(Metric.Energy)}"
                )
            }
            IconButton({
                parts = parts.filterIndexed { j, _ -> i != j }
                selected = -1
            }) {
                Icon(
                    Icons.Rounded.RemoveCircleOutline,
                    "Remove ${item.name}",
                    tint = readable(rose),
                )
            }
        }
    }
    Heading(if (selected < 0) "Add ingredient" else "Edit ingredient")
    Hint("Enter totals for this ingredient in the whole recipe.")
    Field("Ingredient name", name) { name = it }
    Field("Weight in grams", grams, true) { grams = it }
    for (pair in nutrientRows(if (details) foodMetrics else foodMetrics.take(4))) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            pair.forEach { m ->
                val caption = if (m == Metric.Energy && p.joules) "Energy" else m.title
                Field("$caption (${p.unit(m)})", facts[m.ordinal], true, Modifier.weight(1f)) { v ->
                    facts = facts.toMutableList().apply { set(m.ordinal, v) }
                }
            }
        }
    }
    Link(if (details) "Fewer nutrients" else copyText(R.string.a_more)) { details = !details }
    Action(
        if (selected < 0) "Add ingredient" else "Update ingredient",
        Icons.Rounded.Add,
        Modifier.fillMaxWidth(),
        false,
        name.isNotBlank() && facts[0].validAmount() != null &&
            (facts + grams).all { it.isBlank() || it.validAmount() != null },
    ) {
        val prior = parts.getOrNull(selected)?.facts.orEmpty()
        val inputs = nutrientVector { m ->
            val value = facts[m.ordinal]
            val old = prior.getOrNull(m.ordinal)
            if (old != null && value == (old * p.factor(m)).inputText()) old
            else value.amount() / p.factor(m)
        }
        val item = Portion(name.trim(), grams.amount(), inputs + prior.drop(inputs.size), facts.enteredFields())
        parts =
            if (selected < 0) parts + item else parts.toMutableList().apply { set(selected, item) }
        selected = -1
        name = ""
        grams = ""
        facts = List(Metric.entries.size) { "" }
        details = false
    }
    val saved =
        b.entries
            .filter { it.kind == Kind.Favorite || it.kind == Kind.Meal }
            .distinctBy { it.label.lowercase() }
    var query by rememberSaveable { mutableStateOf("") }
    if (saved.isNotEmpty()) {
        Field("Search saved ingredients", query) { query = it }
        if (query.isNotBlank())
            saved
                .filter { it.label.contains(query, true) }
                .take(5)
                .forEach {
                    Cell(
                        Icons.Rounded.AddCircle,
                        it.label,
                        "${it.nutrient(Metric.Energy).pretty()} kcal",
                    ) {
                        parts = parts + Portion(it.label, it.grams, it.nutrients, it.known)
                        query = ""
                    }
                }
    }
    Action(
        "Review meal",
        Icons.Rounded.Check,
        Modifier.fillMaxWidth(),
        enabled = result != null && title.isNotBlank() && name.isBlank(),
    ) {
        result?.let { b.open(Panel.EditMeal, it.copy(label = title.trim())) }
    }
}
