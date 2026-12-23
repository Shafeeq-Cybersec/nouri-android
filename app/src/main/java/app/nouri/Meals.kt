package app.nouri

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay

@Composable
private fun FoodChoice(row: Entry, group: String, featured: Boolean, showGroup: Boolean = false) {
    val b = journal
    val p = b.profile
    val choice = row.copy(group = group)
    val m = Metric.Energy
    val desc = listOf(if (showGroup) row.group else "", row.foodContext().substringBefore(" · "),
        if (row.has(m)) "${p.show(m, row.nutrient(m))} ${p.unit(m)}" else "Energy missing")
        .filter { it.isNotBlank() }.joinToString("  ·  ")
    Row(Modifier.fillMaxWidth().clickable { b.open(Panel.EditMeal, choice.fresh(b.date, Kind.Meal)) }
        .padding(13.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        MealImage(row, if (featured) 80 else 55)
        Column(Modifier.weight(1f)) {
            Txt(row.label, 17, ink, semi)
            Hint(desc)
            if (featured) Txt(if (row.day == b.date.minusDays(1)) "Logged yesterday" else row.day.format(shortDate), 13, muted)
            if (row.kind == Kind.Favorite) Link("Unfavorite", readable(rose)) { b.favorite(row) }
        }
        Orb(Icons.Rounded.Add, "Add again", 44, featured) { b.repeat(listOf(choice)) }
    }
}

@Composable
fun Pantry() {
    val b = journal
    val tools = LocalTools.current
    var query by rememberSaveable { mutableStateOf("") }
    var group by rememberSaveable { mutableStateOf(b.route?.entry?.group ?: b.newMeal().group) }
    var groupMenu by remember { mutableStateOf(false) }
    var chosen by rememberSaveable { mutableStateOf(b.route?.text?.ifBlank { "Recent" } ?: "Recent") }
    val fresh = remember(group, b.date) { b.newMeal().copy(group = group) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Txt(copyText(R.string.a_find_food), 35, ink, bold, Modifier.weight(1f))
        Orb(Icons.Rounded.Close, "Close", tint = ink) { b.done() }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box {
            Row(Modifier.clickable { groupMenu = true }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Txt(group, 17, accent, semi)
                Icon(Icons.Rounded.ExpandMore, "Choose meal", tint = accent)
            }
            DropdownMenu(groupMenu, { groupMenu = false }, containerColor = tile) {
                categories.forEach { DropdownMenuItem(text = { Txt(it) }, onClick = { group = it; groupMenu = false }) }
            }
        }
        val date = if (b.date == b.today) copyText(R.string.n_today) + ", " +
            b.date.format(java.time.format.DateTimeFormatter.ofPattern("MMM d", appLocale)) else b.date.format(shortDate)
        Txt("  ·  $date", 16, muted)
    }
    TextField(query, { query = it.take(500) }, Modifier.fillMaxWidth().testTag("foodSearch"),
        placeholder = { Txt("Search or describe a meal", 16, muted, fit = true) },
        leadingIcon = { Icon(Icons.Rounded.Search, null, tint = muted) },
        trailingIcon = { IconButton({ tools.voice(false) }) { Icon(Icons.Rounded.Mic, "Voice entry", tint = accent) } },
        singleLine = true, shape = CircleShape, colors = TextFieldDefaults.colors(
            focusedContainerColor = tile, unfocusedContainerColor = tile,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val names = listOf("Photo", "Barcode", "Manual")
        val icons = listOf(Icons.Outlined.PhotoCamera, Icons.Rounded.QrCodeScanner, Icons.Outlined.Edit)
        names.forEachIndexed { index, name ->
            Column(Modifier.weight(1f).clip(RoundedCornerShape(21.dp)).background(tile)
                .clickable {
                    when (index) {
                        0 -> b.open(Panel.Photos, fresh)
                        1 -> b.open(Panel.Scan, fresh, "#barcode")
                        else -> b.open(Panel.EditMeal, fresh.copy(label = query.trim()))
                    }
                }.heightIn(min = 82.dp).padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center) {
                Icon(icons[index], null, Modifier.size(26.dp), tint = accent)
                Spacer(Modifier.height(6.dp))
                Txt(name, 14, ink, semi, center = true)
            }
        }
    }
    if (query.isNotBlank()) {
        Link("Review description") { b.open(Panel.Scan, fresh, query.trim()) }
        Link("Enter “${query.trim()}”") { b.open(Panel.EditMeal, fresh.copy(label = query.trim())) }
    }
    val last = b.entries.firstOrNull { it.kind == Kind.Meal && it.group == group && it.day < b.date }
    if (last != null && chosen == "Recent" && query.isBlank()) {
        Heading("Repeat ${group.lowercase()}")
        Glass(Modifier.fillMaxWidth(), padding = 0) { FoodChoice(last, group, true) }
    }
    val matches = remember(b.entries, chosen, b.date, query) {
        val foods = b.entries.filter { it.kind == Kind.Meal }
        val source = when (chosen) {
            "Favorites" -> b.entries.filter { it.kind == Kind.Favorite }
            "Yesterday" -> foods.filter { it.day == b.date.minusDays(1) }
            "Photo diary" -> b.entries.filter { it.kind == Kind.Photo }
            else -> foods + b.entries.filter { it.kind == Kind.Favorite }
        }
        val filtered = source.filter {
            query.trim().split(' ').all { word ->
                it.label.contains(word, ignoreCase = true) || it.code.contains(word)
            }
        }
        if (chosen == "Recent") filtered.distinctBy {
            listOf(it.label.lowercase(), it.amount, it.grams, it.nutrients, it.known, it.code)
        } else filtered
    }
    val topFoods = chosen == "Recent" && query.isBlank()
    var limit by rememberSaveable(chosen, query) { mutableIntStateOf(if (topFoods) 2 else 12) }
    Heading(if (chosen == "Recent") "Recent foods" else if (chosen == "Yesterday") "Yesterday’s meals" else "Saved entries", if (chosen == "Recent") "Saved" else "All recent") {
        chosen = if (chosen == "Recent") "Favorites" else "Recent"
    }
    if (matches.isEmpty()) Hint(when (chosen) {
        "Favorites" -> "Tap the heart in a meal to save it here."
        "Yesterday" -> "No matching meals on ${b.date.minusDays(1).format(shortDate)}."
        else -> "No matches. Log a meal once to use it again."
    })
    if (chosen == "Yesterday" && matches.size > 1 && query.isBlank())
        Link("Repeat all (${matches.size})") { b.repeat(matches) }
    if (matches.isNotEmpty()) Glass(Modifier.fillMaxWidth(), padding = 0) {
        matches.take(limit).forEachIndexed { i, row ->
            if (i > 0) HorizontalDivider(Modifier.padding(start = 80.dp), color = ink.copy(alpha = .12f))
            if (row.kind == Kind.Photo) DiaryLine(row)
            else if (chosen == "Yesterday") {
                Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).clickable { b.open(Panel.EditMeal, row.fresh(b.date, Kind.Meal)) }) {
                        Txt(row.label, 17, ink, semi)
                        Hint(row.group + " · " + row.foodSummary(b.profile))
                    }
                    Link("Add again") { b.repeat(listOf(row)) }
                }
            } else FoodChoice(row, group, false, chosen == "Favorites")
        }
    }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(tile)
        .clickable { b.open(Panel.Recipe, fresh) }.heightIn(min = 62.dp).padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(Icons.Rounded.Restaurant, null, tint = accent)
        Txt("Create a recipe", 16, accent, semi, Modifier.weight(1f))
        Icon(Icons.Rounded.ChevronRight, null, tint = muted)
    }
    if (matches.size > limit) Link("Show more foods") { limit += 12 }
    Choices(listOf("Recent", "Favorites", "Yesterday", "Photo diary"), chosen) { chosen = it }
    if (b.drafts.items.isNotEmpty()) ResumeMeals()
}

fun Entry.foodSummary(p: Profile): String {
    val energy = Metric.Energy
    val protein = Metric.Protein
    val kcal = if (has(energy)) "${p.show(energy, nutrient(energy))} ${p.unit(energy)}" else "Energy missing"
    val grams = if (has(protein)) "${nutrient(protein).pretty()} g protein" else "Protein missing"
    return "$kcal · $grams"
}

@Composable
fun MealEditor(original: Entry) {
    val b = journal
    val p = b.profile
    val row = remember { original }
    val saved = b.entries.any { it.id == row.id }
    val restored = remember(row) { b.drafts.items.firstOrNull { it.source == row } }
    val initialName = if (row.kind == Kind.Photo && row.label == "Meal photo") "" else row.label
    val initialGroup = remember { row.group.ifBlank { b.newMeal().group } }
    val initialScale = if (row.amount > 0 && row.kind != Kind.Photo) row.amount.inputText() else "1"
    val previousScale = row.amount.takeIf { it > 0 } ?: 1.0
    val initialGrams = if (row.grams > 0) (row.grams / previousScale).inputText() else ""
    val initialValues =
        remember(row, p.joules) {
            Metric.entries.map { m ->
                if (row.has(m) || row.nutrient(m) > 0)
                    (row.nutrient(m) * p.factor(m) / previousScale).pretty()
                else ""
            }
        }
    var name by rememberSaveable { mutableStateOf(restored?.name ?: initialName) }
    var group by rememberSaveable { mutableStateOf(restored?.group ?: initialGroup) }
    var note by rememberSaveable { mutableStateOf(restored?.note ?: row.note) }
    var grams by rememberSaveable { mutableStateOf(restored?.grams ?: initialGrams) }
    var scale by rememberSaveable { mutableStateOf(restored?.scale ?: initialScale) }
    var extended by rememberSaveable { mutableStateOf(false) }
    var values by remember { mutableStateOf(restored?.displayValues(p) ?: initialValues) }
    var scanAvailable = false
    if (!saved || row.kind == Kind.Photo) {
        val state = MealDraft(row, name, group, note, grams, scale, values, p.joules)
        val changed =
            name != initialName ||
                group != initialGroup ||
                note != row.note ||
                grams != initialGrams ||
                scale != initialScale ||
                values != initialValues ||
                row.parts.isNotEmpty() ||
                row.kind == Kind.Meal && row.label.isNotBlank()
        scanAvailable = saved && row.kind == Kind.Photo && !changed
        SideEffect {
            if (b.route?.panel == Panel.EditMeal && b.route?.entry?.id == row.id) {
                if (changed) b.drafts.put(state) else b.drafts.remove(row.id)
            }
        }
    }
    val favorite = b.entries.any { it.kind == Kind.Favorite && it.label.equals(name, true) }
    val tags =
        p.allergies
            .split(",")
            .map { it.trim() }
            .filter {
                it.isNotEmpty() &&
                    "$name $note ${row.parts.joinToString { p -> p.name }}".contains(it, true)
            }
    val total = nutrientVector { m ->
        val previous = row.nutrient(m)
        val serving = row.amount.takeIf { it > 0.0 } ?: 1.0
        if (values[m.ordinal] == (previous * p.factor(m) / serving).pretty())
            previous * scale.amount() / serving
        else values[m.ordinal].amount() * scale.amount() / p.factor(m)
    }
    fun draft() =
        row.copy(
            kind = Kind.Meal,
            label = name.trim(),
            group = group,
            note = note,
            nutrients = total,
            known = values.enteredFields().filterNot { index ->
                // A partial ingredient sum stays partial unless the user supplies a replacement.
                !row.has(Metric.entries[index]) && row.nutrients.getOrNull(index)?.let { it > 0 } == true &&
                    values[index] == initialValues[index]
            }.toSet(),
            source = row.source.ifBlank {
                if (!saved && row.code.isBlank() && row.parts.isEmpty() && row.nutrients.isEmpty()) "Manual" else ""
            },
            grams = grams.amount() * scale.amount(),
            parts =
                row.parts.map { part ->
                    val ratio = scale.amount() / previousScale
                    part.copy(grams = part.grams * ratio, facts = part.facts.map { it * ratio })
                },
            amount = scale.amount(),
        )
    val valid =
        name.isNotBlank() &&
            values[0].validAmount() != null &&
            (values + grams).all { it.isBlank() || it.validAmount() != null } &&
            scale.amount() > 0 &&
            total.all { it in 0.0..999999.0 }
    if (b.route?.text == "simple" && !saved) {
        SimpleMeal(name, group, scale, values, total[0], valid, tags, { name = it }, { group = it },
            { scale = it }, { i, value -> values = values.toMutableList().also { it[i] = value } }) {
            b.logManual(draft(), it)
        }
        return
    }
    SheetTop(if (saved) "Meal details" else copyText(R.string.a_log_meal))
    if (row.source == "Model estimate") ReportLink(estimate = true)
    if (row.photo.isNotEmpty()) {
        var viewing by rememberSaveable { mutableStateOf(false) }
        Box(Modifier.fillMaxWidth().clickable { viewing = true }) { Thumbnail(row, 148) }
        Link("View or export photo") { viewing = true }
        if (viewing) PhotoViewer(row) { viewing = false }
        if (scanAvailable) Link("Scan ingredients") { b.open(Panel.MealScan, row) }
        Link("Estimate from photo") { b.open(Panel.Scan, row) }
    }
    if (row.code.isNotEmpty()) Hint("Barcode  ${row.code}")
    if (row.foodContext().isNotBlank()) Hint(row.foodContext())
    Field(copyText(R.string.a_food_name), name, lines = if (name.length > 27) 2 else 1) { name = it }
    val localizedGroups =
        listOf(R.string.a_breakfast, R.string.a_lunch, R.string.a_dinner, R.string.a_snack).map {
            copyText(it)
        }
    Choices(localizedGroups, localizedGroups.getOrElse(categories.indexOf(group)) { group }) {
        selected ->
        group = categories[localizedGroups.indexOf(selected)]
    }
    if (tags.isNotEmpty())
        Txt("Matches your watch list  ·  ${tags.joinToString()}", 14, readable(gold), semi)
    Hint("Per serving · Leave unknown nutrients blank. Enter 0 only for a known zero.")
    for (pair in nutrientRows(foodMetrics.take(if (extended) foodMetrics.size else 4))) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            pair.forEach { m ->
                val caption = if (m == Metric.Energy && p.joules) "Energy" else m.title
                Field("$caption (${p.unit(m)})", values[m.ordinal], true, Modifier.weight(1f)) {
                    next ->
                    values = values.toMutableList().apply { this[m.ordinal] = next }
                }
            }
        }
    }
    Link(if (extended) "Fewer nutrients" else copyText(R.string.a_more)) { extended = !extended }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Field(copyText(R.string.a_servings), scale, true, Modifier.weight(1f)) { scale = it }
        Txt(
            "${p.show(Metric.Energy,total[0])} ${p.unit(Metric.Energy)}",
            17,
            accent,
            semi,
            Modifier.weight(1f),
            true,
        )
    }
    Field("Grams per serving (optional)", grams, true) { grams = it }
    ServingShortcuts(scale) { scale = it }
    PortionTools(scale, grams) { scale = it }
    if (row.parts.isNotEmpty()) {
        Heading("Ingredients")
        row.parts.forEach { item ->
            Hint("${item.name} · ${(item.grams * scale.amount() / previousScale).pretty()} g")
        }
        if (scale.amount() > 0)
            ItemPortions(draft().parts) { updated ->
                val recalculated = portionMeal(draft(), updated, scale.amount(), scale.amount())
                b.open(Panel.EditMeal, recalculated)
            }
        Link("Edit recipe") { b.open(Panel.Recipe, draft()) }
    }
    Field(copyText(R.string.a_ingredients), note, lines = 2) { note = it }
    if (!valid) Hint(when {
        name.isBlank() -> "Enter a food name."
        values[0].validAmount() == null -> "Enter calories or energy per serving."
        scale.amount() <= 0 -> "Servings must be greater than zero."
        else -> "Check the nutrient values and serving weight."
    })
    Action(
        if (saved) "Save changes" else copyText(R.string.a_add_diary),
        Icons.Rounded.Check,
        Modifier.fillMaxWidth().testTag("saveMeal"),
        enabled = valid,
    ) {
        b.save(draft(), "Meal saved")
    }
    if (saved) Link("Remove", readable(rose)) { b.open(Panel.Confirm, row) }
    if (valid) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Link(if (favorite) "Unfavorite" else "Favorite") { b.favorite(draft()) }
            Link("Share") { b.open(Panel.Share, draft()) }
            if (saved && row.kind == Kind.Meal) Link("Repeat meal") { b.repeat(listOf(row)) }
        }
    }
}

@Composable
fun MetricEditor(row: Entry) {
    val b = journal
    val p = b.profile
    val existing = b.entries.any { it.id == row.id }
    val measures = listOf("Weight") + measurements
    var choice by rememberSaveable {
        mutableStateOf(if (row.kind == Kind.Measurement) row.label else row.kind.name)
    }
    val m = Metric.entries.find { it.name == choice }
    val factor = m?.let(p::factor) ?: 1.0
    val unit = m?.let(p::unit) ?: if (choice == "Body fat") "%" else "cm"
    var amount by
        rememberSaveable(choice) {
            mutableStateOf(if (row.amount > 0) (row.amount * factor).pretty() else "")
        }
    SheetTop(if (existing) "Update entry" else "Log ${choice.lowercase()}")
    if (!existing && row.kind == Kind.Weight) Choices(measures, choice) { choice = it }
    Field("$choice ($unit)", amount, true) { amount = it }
    if (m == Metric.Water) {
        val glasses = if (p.ounces) listOf(4, 8, 12, 16) else listOf(150, 250, 350, 500)
        Choices(
            (listOf((p.quickGlass() * factor).pretty()) + glasses.map { it.toString() })
                .distinct()
                .map { "$it $unit" },
            "$amount $unit",
        ) {
            amount = it.substringBefore(" ")
        }
    }
    Hint(
        "${row.day.format(shortDate)}  ·  ${if(m==Metric.Steps)"Enter the additional steps for this day." else "Saved in your diary."}"
    )
    val value =
        if (row.amount > 0 && amount == (row.amount * factor).pretty() && choice == row.kind.name)
            row.amount
        else amount.amount() / factor
    Action(
        "Save $choice",
        Icons.Rounded.Check,
        Modifier.fillMaxWidth(),
        enabled =
            value > 0 &&
                (choice != "Body fat" || value <= 100) &&
                (m != Metric.Steps || value % 1 == 0.0),
    ) {
        b.save(
            row.copy(
                label = choice,
                kind = if (m == null) Kind.Measurement else Kind.valueOf(choice),
                amount = value,
            ),
            "${choice} saved",
        )
    }
}

@Composable
fun NutritionDetails() {
    val b = journal
    val p = b.profile
    SheetTop("Nutrition")
    if (b.canCompareMacros) {
        Heading(if (p.tiles == macros) "Dashboard macros" else "Dashboard nutrients")
        Choices(listOf("Eaten", "Left"), if (b.showRemainingMacros) "Left" else "Eaten") {
            b.showRemainingMacros = it == "Left"
        }
    }
    Cell(
        Icons.Rounded.Spa,
        "Ingredient intake",
        "Explore the ingredients in your meals",
        readable(mint),
    ) {
        b.open(Panel.Ingredients)
    }
    Hint(b.date.format(shortDate))
    Glass(Modifier.fillMaxWidth()) {
        for (m in
            foodMetrics.filter { it.ordinal < 7 || p.goal(it) > 0 || b.dayRows.value(it) > 0 } +
                Metric.Water) {
            val goal = p.goal(m)
            val n = b.dayRows.value(m)
            val goalLabel = if (goal > 0) " / ${p.show(m,goal)}" else ""
            Row(
                Modifier.fillMaxWidth().padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Txt(
                    if (m == Metric.Energy && p.joules) "Energy" else m.title,
                    16,
                    ink,
                    semi,
                    Modifier.weight(1f),
                )
                Txt(
                    "${b.dayRows.observation(m).display(p, m)}$goalLabel ${p.unit(m)}",
                    14,
                    ink,
                    semi,
                    Modifier.weight(1.5f, fill = false),
                )
            }
            if (goal > 0) Meter(goalFraction(n, goal), m.hue(), 5)
        }
    }
    Hint("— means missing. A + after a value means some foods have missing amounts.")
    Action("Change goals", Icons.Rounded.Tune, Modifier.fillMaxWidth(), false) {
        b.open(Panel.Goals)
    }
    Action("View progress", Icons.AutoMirrored.Rounded.ShowChart, Modifier.fillMaxWidth()) {
        b.select(1)
    }
}

@Composable
fun FastPanel(record: Entry?) {
    val b = journal
    val row = record ?: b.fast
    var hours by rememberSaveable { mutableStateOf(b.profile.fastHours.toString()) }
    SheetTop("Fasting timer")
    if (row == null) {
        Hint("Track an interval you choose. The timer continues when Nouri closes.")
        Field("Hours", hours, true) { hours = it }
        Choices(listOf("12", "14", "16", "18", "20", "24"), hours) { hours = it }
        FastReminder(null)
        Action(
            "Start now",
            Icons.Rounded.PlayArrow,
            Modifier.fillMaxWidth(),
            enabled = hours.toIntOrNull() in 1..48,
        ) {
            b.configure(b.profile.copy(fastHours = hours.toInt()))
            b.save(Entry(Kind.Fast, b.today, "Fasting", group = hours), "Timer started")
        }
    } else {
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        if (row.amount == 0.0)
            LaunchedEffect(row.id) {
                while (true) {
                    delay(1000)
                    now = System.currentTimeMillis()
                }
            }
        val elapsed =
            if (row.amount > 0) (row.amount * 60).toLong()
            else ((now - row.started) / 1000).coerceAtLeast(0)
        val goal = (row.group.toIntOrNull() ?: b.profile.fastHours)
        Txt(clockText(elapsed), 38, ink, bold)
        Hint("Started ${row.day.format(shortDate)} at ${row.time()}  ·  $goal h goal")
        Meter(goalFraction(elapsed.toDouble(), goal * 3600.0))
        if (row.amount == 0.0 && elapsed < goal * 3600) FastReminder(row)
        if (row.amount == 0.0)
            Action("End fast", Icons.Rounded.Stop, Modifier.fillMaxWidth()) {
                b.save(row.copy(amount = elapsed.coerceAtLeast(1) / 60.0), "Interval saved")
            }
        Link("Remove timer", readable(rose)) { b.open(Panel.Confirm, row) }
    }
}
