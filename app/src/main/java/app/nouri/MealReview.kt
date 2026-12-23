package app.nouri

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.*

@Composable
fun DiaryScreen(route: Route) {
    val b = journal
    BackHandler { b.done() }
    val scroll = rememberScrollState()
    val protein = route.panel == Panel.Details
    val surface = if (route.panel == Panel.EditMeal && dark) Color(0xFF161618) else base
    val wash = if (protein) mint.copy(alpha = .09f) else Color.Transparent
    val top = WindowInsets.safeDrawing.only(WindowInsetsSides.Top)
    val review = route.panel == Panel.EditMeal
    val edge = if (dark) Color.Black else Color.White
    Box(Modifier.fillMaxSize().background(surface).background(Brush.verticalGradient(listOf(wash, Color.Transparent)))) {
        Column(Modifier.fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
            .then(if (review) Modifier else Modifier.windowInsetsPadding(top))) {
            Column(Modifier.weight(1f).verticalScroll(scroll).then(
                if (route.panel == Panel.EditMeal) Modifier else Modifier.padding(horizontal = 20.dp, vertical = 14.dp)),
                verticalArrangement = Arrangement.spacedBy(if (route.panel == Panel.EditMeal) 0.dp else 15.dp)) {
                when (route.panel) {
                    Panel.Food -> Pantry()
                    Panel.Details -> Sources(Metric.valueOf(route.text))
                    else -> MealReview(requireNotNull(route.entry), surface)
                }
                Spacer(Modifier.height(14.dp))
            }
            NoticePill()
        }
        if (review) {
            Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.safeDrawing)
                .background(Brush.verticalGradient(listOf(edge.copy(alpha = .58f), Color.Transparent))))
        }
    }
}

@Composable
private fun Sources(metric: Metric) {
    val b = journal
    val p = b.profile
    val unit = p.unit(metric)
    val tone = metric.hue()
    val meals = b.dayRows.filter { it.kind == Kind.Meal }.sortedBy { categories.indexOf(it.group) }
    val current = meals.observation(metric)
    val target = if (b.date in p.flexDays) 0.0 else p.goal(metric)
    val total = current.value ?: 0.0
    val max = maxOf(target, total, 1.0)
    var selected by rememberSaveable { mutableStateOf(meals.lastOrNull { it.parts.isNotEmpty() }?.id) }
    var menu by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Orb(Icons.Rounded.ChevronLeft, "Back", tint = ink) { b.done() }
        val date = if (b.date == b.today) copyText(R.string.n_today) + ", " +
            b.date.format(java.time.format.DateTimeFormatter.ofPattern("MMM d", appLocale))
        else b.date.format(shortDate)
        Txt(date, 17, ink, semi, Modifier.weight(1f), true)
        Box {
            Orb(Icons.Rounded.MoreHoriz, "Options", tint = ink) { menu = true }
            DropdownMenu(menu, { menu = false }, containerColor = tile) {
                DropdownMenuItem(text = { Txt("All nutrients") }, onClick = { b.open(Panel.Details) })
                DropdownMenuItem(text = { Txt("Change goals") }, onClick = { b.open(Panel.Goals) })
            }
        }
    }
    Txt(metric.title, 34, ink, bold)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Txt(if (meals.isEmpty()) "0" else current.display(p, metric), 59, tone, bold, Modifier.weight(1f, false), fit = true)
        Txt(if (target > 0) "of ${p.show(metric, target)} $unit" else unit, 20, muted)
    }
    val night = dark
    fun segment(i: Int) = if (i % 2 == 0) mint.takeIf { metric == Metric.Protein } ?: tone
        else if (!night && metric == Metric.Protein) Color(0xFF099972)
        else androidx.compose.ui.graphics.lerp(tone, Color.Black, if (night) .33f else .16f)
    Canvas(Modifier.fillMaxWidth().height(16.dp)) {
        var x = 0f
        fun bar(width: Float, color: Color) {
            val gap = minOf(width * .15f, 1.5.dp.toPx())
            if (width > 0) drawRoundRect(color, androidx.compose.ui.geometry.Offset(x + gap, 0f),
                androidx.compose.ui.geometry.Size(width - 2 * gap, size.height),
                androidx.compose.ui.geometry.CornerRadius(size.height / 2))
            x += width
        }
        meals.forEachIndexed { i, row -> bar(size.width * (row.nutrient(metric) / max).toFloat(), segment(i)) }
        bar(size.width - x, if (night) tone.copy(alpha = .12f) else Color(0xFFDADDE0))
    }
    if (current.partial || current.value == null && meals.isNotEmpty()) Hint("Some meals are missing nutrient values.")
    else if (target > 0) Row {
        val delta = target - total
        Txt("${p.show(metric, kotlin.math.abs(delta))} $unit " + if (delta < 0) "over" else "left",
            16, ink, semi, Modifier.weight(1f))
        Txt("${Math.round(total * 100 / target)}% of goal", 15, muted)
    }
    Heading("By meal")
    if (meals.isEmpty()) Link("Find food") { b.open(Panel.Food) }
    else Glass(Modifier.fillMaxWidth(), padding = 0) {
        meals.forEachIndexed { i, meal ->
            if (i > 0) HorizontalDivider(Modifier.padding(start = 84.dp), color = ink.copy(alpha = .12f))
            Row(Modifier.fillMaxWidth().clickable { b.edit(meal) }.padding(horizontal = 14.dp, vertical = 17.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MealImage(meal, 58)
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(9.dp).background(segment(i), CircleShape))
                        Spacer(Modifier.width(6.dp))
                        Txt(meal.group.ifBlank { "Meal" }, 16, ink, semi)
                    }
                    Spacer(Modifier.height(4.dp))
                    Hint(meal.label)
                }
                Txt(listOf(meal).observation(metric).display(p, metric) + " " + unit, 18, ink, bold)
                Icon(Icons.Rounded.ChevronRight, null, tint = muted, modifier = Modifier.size(17.dp))
            }
        }
    }
    val recipes = meals.filter { it.parts.isNotEmpty() }
    if (recipes.size > 1) Choices(recipes.map { it.label }, recipes.find { it.id == selected }?.label.orEmpty()) { name ->
        selected = recipes.first { it.label == name }.id
    }
    recipes.firstOrNull { it.id == selected }?.let { recipe ->
        Heading(recipe.group.ifBlank { recipe.label } + " breakdown")
        Glass(Modifier.fillMaxWidth(), padding = 0) {
            recipe.parts.forEachIndexed { i, part ->
                if (i > 0) Rule()
                Row(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                    Txt(part.name, 16, ink, modifier = Modifier.weight(1f))
                    Txt(part.amountLabel(metric, p), 16, ink, semi)
                }
            }
        }
    }
    Link("All nutrients") { b.open(Panel.Details) }
}

private fun Portion.amountLabel(metric: Metric, p: Profile): String {
    val n = facts.getOrNull(metric.ordinal) ?: return "—"
    return if (metric.ordinal in known) "${p.show(metric, n)} ${p.unit(metric)}" else "—"
}

@Composable
private fun MealReview(original: Entry, surface: Color) {
    val b = journal
    val p = b.profile
    var multipliers by rememberSaveable { mutableStateOf(List(original.parts.size) { 1.0 }) }
    var category by rememberSaveable { mutableStateOf(original.group) }
    var menu by remember { mutableStateOf(false) }
    var groupMenu by remember { mutableStateOf(false) }
    var editing by rememberSaveable { mutableIntStateOf(-1) }
    var viewing by rememberSaveable { mutableStateOf(false) }
    val row = remember(multipliers, category, original) {
        val base = original.copy(group = category)
        if (multipliers.all { it == 1.0 }) base
        else {
            val servings = original.amount.takeIf { it > 0 } ?: 1.0
            portionMeal(base, adjustedIngredients(original.parts, multipliers), servings, servings)
        }
    }
    val liked = b.entries.any { it.kind == Kind.Favorite && it.label.equals(row.label, true) }
    val photo = row.photo.isNotBlank()
    val safeTop = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()
    val height = if (photo) minOf(windowDp.height * .415f, windowDp.height - 512.dp).coerceIn(194.dp, 368.dp)
        else safeTop + 88.dp
    Box(Modifier.fillMaxWidth().height(height)) {
        if (photo) Box(Modifier.fillMaxSize().clickable { viewing = true }) {
            Thumbnail(row, height.value.toInt(), squareCorners = true)
            Box(Modifier.fillMaxWidth().height(106.dp).background(Brush.verticalGradient(
                listOf(Color.Black.copy(alpha = .45f), Color.Transparent))))
        }
        Row(Modifier.fillMaxWidth().padding(top = safeTop).padding(horizontal = 18.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            @Composable fun Control(icon: androidx.compose.ui.graphics.vector.ImageVector, desc: String, click: () -> Unit) {
                IconButton(onClick = click, modifier = Modifier.background(Color.Black.copy(alpha = .46f), CircleShape)
                    .border(.8.dp, Color.White.copy(alpha = .35f), CircleShape)) {
                    Icon(icon, desc, tint = if (desc == "Unfavorite") rose else Color.White)
                }
            }
            Control(Icons.Rounded.ChevronLeft, "Back") { b.done() }
            Spacer(Modifier.weight(1f))
            Control(Icons.Rounded.IosShare, "Share meal") { b.open(Panel.Share, row) }
            Control(if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                if (liked) "Unfavorite" else "Favorite") { b.favorite(row) }
            Box {
                Control(Icons.Rounded.MoreHoriz, "Meal options") { menu = true }
                DropdownMenu(menu, { menu = false }, containerColor = tile) {
                    DropdownMenuItem(text = { Txt("Meal details") }, onClick = { b.open(Panel.EditMeal, row, "form") })
                    DropdownMenuItem(text = { Txt("Repeat meal") }, onClick = { b.repeat(listOf(row)) })
                    DropdownMenuItem(text = { Txt("Share") }, onClick = { b.open(Panel.Share, row) })
                    DropdownMenuItem(text = { Txt("Nutrition stickers") }, onClick = { b.open(Panel.Stickers, row) })
                    DropdownMenuItem(text = { Txt("Remove", color = readable(rose)) }, onClick = { b.open(Panel.Confirm, original) })
                }
            }
        }
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(30.dp)
            .background(surface, RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))) {
            Box(Modifier.align(Alignment.Center).size(38.dp, 4.dp).background(ink.copy(alpha = .23f), CircleShape))
        }
    }
    if (viewing) PhotoViewer(row) { viewing = false }
    Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp)) {
        Box {
            Row(Modifier.clickable { groupMenu = true }, verticalAlignment = Alignment.CenterVertically) {
                Txt(row.group.ifBlank { "Meal" }, 15, accent, semi)
                Icon(Icons.Rounded.ExpandMore, "Change meal", tint = accent, modifier = Modifier.size(18.dp))
                Txt("  ·  " + row.time(), 15, muted)
            }
            DropdownMenu(groupMenu, { groupMenu = false }, containerColor = tile) {
                categories.forEach { DropdownMenuItem(text = { Txt(it) }, onClick = { category = it; groupMenu = false }) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Txt(row.label, 31, ink, bold, Modifier.weight(1f))
            IconButton({ b.open(Panel.EditMeal, row, "form") }) { Icon(Icons.Rounded.Edit, "Edit meal", tint = muted) }
        }
        Spacer(Modifier.height(14.dp))
        FlowRow(Modifier.fillMaxWidth(), maxItemsInEachRow = if (LocalDensity.current.fontScale > 1.24f) 2 else 4,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            foodMetrics.take(4).forEach { m ->
                Column(Modifier.weight(1f)) {
                    Txt(if (m == Metric.Energy && p.joules) "Energy (kJ)" else m.title, 14, m.hue(), semi, fit = true)
                    val value = listOf(row).observation(m).display(p, m)
                    Txt(if (m == Metric.Energy || value == "—") value else "$value g", 23, ink, bold, fit = true)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Rule()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Txt("Ingredients", 21, ink, bold, Modifier.weight(1f))
            Link("+  Add") { b.open(Panel.Recipe, row) }
        }
        row.parts.forEachIndexed { i, part ->
            if (i > 0) Rule()
            Row(Modifier.fillMaxWidth().heightIn(min = 51.dp).testTag("ingredient$i").clickable { editing = i },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Txt(part.name, 16, ink, modifier = Modifier.weight(1.8f))
                val qty = if (part.grams > 0) "${part.grams.pretty()} g" else "${multipliers[i].pretty()}×"
                Row(Modifier.weight(1f).background(ink.copy(alpha = .09f), CircleShape).padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Txt(qty, 15, accent, semi, Modifier.weight(1f, false), center = true, fit = true)
                    Icon(Icons.Rounded.ExpandMore, null, Modifier.size(16.dp), tint = accent)
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    Txt(part.amountLabel(Metric.Energy, p), 15, muted, fit = true)
                }
            }
        }
        if (row.parts.isEmpty()) Link("Edit nutrients and servings") { b.open(Panel.EditMeal, row, "form") }
        Spacer(Modifier.height(14.dp))
        Action("Save changes", modifier = Modifier.fillMaxWidth().testTag("saveMeal")) { b.save(row, "Meal updated") }
        Spacer(Modifier.height(8.dp))
    }
    if (editing in original.parts.indices) {
        val i = editing
        val part = original.parts[i]
        val weight = part.grams.takeIf { it > 0 } ?: 1.0
        var value by rememberSaveable(i) { mutableStateOf((weight * multipliers[i]).inputText()) }
        val next = multipliers.toMutableList().apply { set(i, value.amount() / weight) }
        val valid = value.amount() > 0 && runCatching {
            val adjusted = adjustedIngredients(original.parts, next)
            portionMeal(original, adjusted, 1.0, 1.0).grams <= 999999
        }.getOrDefault(false)
        AlertDialog(onDismissRequest = { editing = -1 }, containerColor = tile,
            title = { Txt(part.name, 22, ink, bold) },
            text = {
                Column {
                    Field(if (part.grams > 0) "Grams" else "Portion multiplier", value, true) { value = it }
                    Link("Half serving") { value = (weight / 2).inputText() }
                    Link("Full serving") { value = weight.inputText() }
                    Hint("Changing a portion recalculates totals from the listed ingredients.")
                }
            }, confirmButton = {
                TextButton({ multipliers = next; editing = -1 }, enabled = valid) { Text("Apply") }
            }, dismissButton = { TextButton({ editing = -1 }) { Text("Cancel") } })
    }
}
