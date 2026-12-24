package app.nouri

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun SheetSurface(
    modifier: Modifier,
    dismiss: () -> Unit,
    body: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
    val edge =
        Brush.verticalGradient(listOf(accent.copy(alpha = .38f), Color.Transparent), endY = 155f)
    val surface = if (dark) Color(0xFF1A191E) else tile
    val glow =
        Brush.verticalGradient(
            listOf(accent.copy(alpha = .12f), Color.Transparent),
            endY = with(LocalDensity.current) { 32.dp.toPx() },
        )
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(surface)
            .background(glow)
            .border(1.dp, edge, shape)
            .padding(horizontal = 20.dp)
    ) {
        Box(
            Modifier.fillMaxWidth().height(29.dp).pointerInput(Unit) {
                var distance = 0f
                detectVerticalDragGestures(
                    onDragStart = { distance = 0f },
                    onDragEnd = { if (distance > 50.dp.toPx()) dismiss() },
                ) { event, dy ->
                    event.consume()
                    distance += dy
                }
            },
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(38.dp, 4.dp).background(muted.copy(alpha = .44f), CircleShape))
        }
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)
        ) {
            body()
        }
    }
}

@Composable
internal fun QuickFood(repeat: Boolean) {
    val b = journal
    val tools = LocalTools.current
    val p = b.profile
    var group by rememberSaveable { mutableStateOf(b.route?.entry?.group ?: b.newMeal().group) }
    var query by rememberSaveable { mutableStateOf("") }
    var scope by rememberSaveable { mutableIntStateOf(0) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var limit by rememberSaveable(query, scope) { mutableIntStateOf(12) }
    var repeatLimit by rememberSaveable(tab) { mutableIntStateOf(3) }
    var portion by remember { mutableStateOf<MealPick?>(null) }
    val fresh = remember(group, b.date) { b.newMeal().copy(group = group) }
    val meals =
        remember(b.entries, b.date) {
            b.entries.filter { it.kind == Kind.Meal && it.day <= b.date }
        }
    val saved = remember(b.entries) { b.entries.filter { it.kind == Kind.Favorite } }
    val personal =
        remember(meals, saved) { (saved + meals).distinctBy { it.label.trim().lowercase() } }
    val hero =
        remember(meals, saved, group, b.date) {
            meals.previousMeal(b.date, group)
                ?: meals.firstOrNull()?.let { MealPick(listOf(it)) }
                ?: saved.firstOrNull()?.let { item ->
                    MealPick(
                        if (item.bundle.isBlank()) listOf(item)
                        else saved.filter { it.bundle == item.bundle }
                    )
                }
        }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val scroll = rememberScrollState()
    BackHandler { b.done() }
    LaunchedEffect(query, scope, tab, group) { scroll.scrollTo(0) }
    fun log(choice: MealPick) {
        keyboard?.hide()
        portion = null
        b.logPick(choice, group)
    }
    fun adjust(choice: MealPick) {
        keyboard?.hide()
        portion = choice
    }
    val q = query.trim()
    val amountQuery = remember(q) { FoodQuery.parse(q) }
    val term = amountQuery.text
    // Compose disposes the old search immediately. A slow lookup can't attach
    // yesterday's result to a newly typed term or a different meal group.
    val matches =
        key(q, scope, group, fresh.day) {
            val requestLimit = limit
            // Capture both choices before dispatch. A worker must never read the
            // next query's live Compose state while finishing the previous one.
            val searchScope = scope
            val mealGroup = group
            val result by
                produceState<List<MealPick>?>(null, requestLimit, p.cuisine, personal) {
                    if (repeat) return@produceState
                    val index = if (searchScope == 1) null else FoodLibrary.get(b)
                    value =
                        withContext(Dispatchers.Default) {
                            val clean = searchKey(term)
                            val words = clean.split(' ').filter(String::isNotBlank)
                            val own =
                                if (searchScope == 2) emptyList()
                                else
                                    personal
                                        .asSequence()
                                        .filter { food ->
                                            foodMatches(
                                                words,
                                                searchKey(food.label + " " + food.code),
                                            )
                                        }
                                        .mapNotNull { amountQuery.size(MealPick(listOf(it))) }
                                        .sortedBy {
                                            when {
                                                clean.isEmpty() && it.cover.group == mealGroup -> 0
                                                searchKey(it.name) == clean -> 0
                                                else -> 1
                                            }
                                        }
                                        .take(requestLimit + 1)
                                        .toList()
                            val catalog =
                                index
                                    ?.find(term, p.cuisine, searchScope == 2, requestLimit + 1)
                                    .orEmpty()
                                    .mapNotNull { record ->
                                        amountQuery.size(
                                            MealPick(
                                                listOf(record.entry(fresh.day, mealGroup)),
                                                record.serving,
                                            )
                                        )
                                    }
                            val (exact, more) =
                                own.partition {
                                    searchKey(it.name) == clean &&
                                        it.cover.source.let { source ->
                                            !source.startsWith("USDA") &&
                                                !source.startsWith("Nouri recipe")
                                        }
                                }
                            val combined =
                                if (term.isEmpty()) own + catalog
                                else exact + catalog.take(1) + more + catalog.drop(1)
                            combined.distinctBy { searchKey(it.name) to it.cover.source }
                        }
                }
            result
        }
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 17.dp)) {
        // Use the visible area after IME and system insets, including in split screen.
        val compact = !repeat && maxHeight < 540.dp
        val short = !repeat && maxHeight < 385.dp
        val showHeading = repeat || maxHeight >= 260.dp
        Column(Modifier.fillMaxSize()) {
            if (showHeading)
                MealTitle(if (repeat) "Quick log" else copyText(R.string.a_find_food), group) {
                    group = it
                }
            if (!repeat) {
                TextField(
                    query,
                    { query = it.take(500) },
                    Modifier.fillMaxWidth()
                        .testTag("foodSearch")
                        .border(1.25.dp, accent.copy(.7f), RoundedCornerShape(18.dp)),
                    textStyle =
                        LocalTextStyle.current.copy(
                            color = ink,
                            fontFamily = inter,
                            fontSize = 16.sp,
                        ),
                    placeholder = { Txt("Try 150 g rice or 2 bananas", 15, muted, fit = true) },
                    leadingIcon = {
                        Icon(
                            painterResource(R.drawable.today_search),
                            null,
                            Modifier.size(20.dp),
                            tint = ink,
                        )
                    },
                    trailingIcon = {
                        if (query.isNotEmpty())
                            IconButton({ query = "" }) {
                                Icon(Icons.Rounded.Cancel, "Clear search", tint = muted)
                            }
                        else
                            IconButton({
                                b.mealVoiceGroup = group
                                tools.voice(false)
                            }) {
                                Icon(Icons.Rounded.Mic, "Voice entry", tint = accent)
                            }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    keyboardOptions =
                        androidx.compose.foundation.text.KeyboardOptions(
                            imeAction = androidx.compose.ui.text.input.ImeAction.Search
                        ),
                    keyboardActions =
                        androidx.compose.foundation.text.KeyboardActions(
                            onSearch = { keyboard?.hide() }
                        ),
                    colors =
                        TextFieldDefaults.colors(
                            focusedContainerColor = panelFill,
                            unfocusedContainerColor = panelFill,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                        ),
                )
                if (!short) {
                    Spacer(Modifier.height(12.dp))
                    ChoiceStrip(listOf("All foods", "My foods", "Regional"), scope, true) {
                        scope = it
                        keyboard?.hide()
                    }
                    Spacer(Modifier.height(14.dp))
                } else Spacer(Modifier.height(8.dp))
            }
            Column(Modifier.weight(1f).verticalScroll(scroll)) {
                if (repeat) {
                    if (hero != null) RepeatHero(hero, group, { adjust(hero) }, { log(hero) })
                    else {
                        Column(
                            Modifier.background(panelFill, RoundedCornerShape(22.dp)).padding(20.dp)
                        ) {
                            Txt("Your first meal", 22, ink, bold)
                            Hint("Log a meal to repeat it here next time.")
                            Spacer(Modifier.height(16.dp))
                            Action("Find food", Icons.Rounded.Search, Modifier.fillMaxWidth()) {
                                b.open(Panel.Food, fresh, "quick")
                            }
                        }
                    }
                    FoodHeading("Repeat a meal", "History") { b.open(Panel.Food, fresh) }
                    ChoiceStrip(listOf("Recent", "Saved", "Frequent"), tab) { tab = it }
                    val rows =
                        remember(meals, saved, tab) {
                            when (tab) {
                                1 ->
                                    saved
                                        .groupBy { it.bundle.ifBlank { it.id } }
                                        .values
                                        .map { MealPick(it) }
                                2 ->
                                    meals
                                        .groupBy { it.label.lowercase() }
                                        .values
                                        .sortedByDescending { it.size }
                                        .map { MealPick(listOf(it.first())) }
                                else ->
                                    meals
                                        .distinctBy { it.label.lowercase() }
                                        .map { MealPick(listOf(it)) }
                            }
                        }
                    if (rows.isEmpty())
                        Txt(
                            if (tab == 1) "Bookmark a meal to find it here." else "No meals yet.",
                            15,
                            muted,
                            Modifier.padding(vertical = 18.dp),
                        )
                    rows.take(repeatLimit).forEach { pick ->
                        FoodResult(pick, { adjust(pick) }, { log(pick) })
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Link("Find food") { b.open(Panel.Food, fresh, "quick") }
                        if (rows.size > repeatLimit) Link("Show more") { repeatLimit += 12 }
                    }
                } else {
                    if (q.isEmpty()) {
                        Row(
                            Modifier.fillMaxWidth().padding(bottom = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            listOf("Photo", "Barcode", "Manual", "Repeat").forEachIndexed { i, title
                                ->
                                Column(
                                    Modifier.weight(1f)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(panelFill)
                                        .clickable {
                                            when (i) {
                                                0 -> b.open(Panel.Photos, fresh)
                                                1 -> b.open(Panel.Barcode, fresh)
                                                2 -> b.open(Panel.EditMeal, fresh, "simple")
                                                else -> b.open(Panel.Food, fresh, "repeat")
                                            }
                                        }
                                        .padding(horizontal = 4.dp, vertical = 9.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    if (i < 2) {
                                        val image =
                                            if (i == 0) R.drawable.today_camera
                                            else R.drawable.n_barcode
                                        Icon(
                                            painterResource(image),
                                            null,
                                            Modifier.size(21.dp),
                                            tint = accent,
                                        )
                                    } else {
                                        val image =
                                            if (i == 2) Icons.Outlined.Edit
                                            else Icons.Rounded.Repeat
                                        Icon(image, null, Modifier.size(21.dp), tint = accent)
                                    }
                                    Spacer(Modifier.height(5.dp))
                                    Txt(title, 12, ink, semi, fit = true)
                                }
                            }
                        }
                    }
                    val found = matches
                    when {
                        found == null ->
                            LinearProgressIndicator(
                                Modifier.fillMaxWidth(),
                                color = accent,
                                trackColor = softAccent,
                            )
                        found.isEmpty() ->
                            Column(
                                Modifier.fillMaxWidth()
                                    .background(panelFill, RoundedCornerShape(22.dp))
                                    .padding(20.dp)
                            ) {
                                Txt(
                                    if (amountQuery.weight == 0.0 || amountQuery.servings == 0.0)
                                        "Check the amount"
                                    else if (scope == 1 && q.isBlank()) "No saved foods yet"
                                    else "No matches",
                                    22,
                                    ink,
                                    bold,
                                )
                                Spacer(Modifier.height(6.dp))
                                Hint(
                                    if (amountQuery.weight == 0.0 || amountQuery.servings == 0.0)
                                        "Enter an amount greater than zero."
                                    else if (scope > 0) "Try searching all foods."
                                    else if (amountQuery.weight != null)
                                        "Try the food name alone. Weight is only available for foods with known grams."
                                    else "Add this food with its calories or review a description."
                                )
                                Spacer(Modifier.height(16.dp))
                                if (amountQuery.weight != null || amountQuery.servings != null)
                                    Action("Search for " + term, Modifier.fillMaxWidth()) {
                                        query = term
                                    }
                                else if (scope > 0)
                                    Action("Search all foods", Modifier.fillMaxWidth()) {
                                        scope = 0
                                    }
                                else
                                    Action("Add manually", Modifier.fillMaxWidth()) {
                                        b.open(Panel.EditMeal, fresh.copy(label = q), "simple")
                                    }
                            }
                        else -> {
                            val pick = found.first()
                            BestFood(
                                pick,
                                when {
                                    amountQuery.weight != null -> "By weight"
                                    amountQuery.servings != null -> "By serving"
                                    pick.unit.isEmpty() -> "My foods"
                                    q.isNotEmpty() -> "Best match"
                                    scope == 2 -> "Regional pick"
                                    else -> "Suggested"
                                },
                                compact,
                                { adjust(pick) },
                                { log(pick) },
                            )
                            if (found.size > 1) {
                                if (found.size > 4 && limit == 12)
                                    FoodHeading(
                                        if (q.isEmpty()) "Explore foods" else "More results",
                                        "Browse",
                                    ) {
                                        limit += 12
                                        keyboard?.hide()
                                    }
                                else
                                    Txt(
                                        if (q.isEmpty()) "Explore foods" else "More results",
                                        20,
                                        ink,
                                        bold,
                                        Modifier.padding(top = 16.dp, bottom = 7.dp),
                                    )
                                found.drop(1).take(if (limit == 12) 3 else limit - 1).forEach {
                                    result ->
                                    FoodResult(result, { adjust(result) }, { log(result) })
                                }
                            }
                            if (limit > 12 && found.size > limit) Link("Show more") { limit += 12 }
                        }
                    }
                    if (q.isNotEmpty())
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Link("Manual") {
                                b.open(Panel.EditMeal, fresh.copy(label = q), "simple")
                            }
                            Link("Review description") { b.open(Panel.Scan, fresh, q) }
                        }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (!repeat) Link("Saved") { b.open(Panel.Food, fresh, "Favorites") }
                    Link("Create a recipe") { b.open(Panel.Recipe, fresh) }
                    Link(copyText(R.string.a_add_day)) { b.open(Panel.Add) }
                }
                if (!repeat && scope != 1)
                    Txt(
                        "USDA FoodData Central · Recipe values are estimates",
                        12,
                        muted,
                        Modifier.padding(bottom = 10.dp),
                    )
            }
            if (!compact || b.notice != null || b.busy.isNotEmpty()) MealReceipt(group)
        }
    }
    portion?.let { pick -> PortionSheet(pick, group, { portion = null }, ::log) }
}

@Composable
private fun FoodHeading(name: String, action: String, click: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Txt(name, 20, ink, bold, Modifier.weight(1f), fit = true)
        Row(
            Modifier.clickable(onClick = click).heightIn(min = 44.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Txt(action, 13, accent, semi)
            Icon(
                painterResource(R.drawable.today_chevron_right),
                null,
                Modifier.size(16.dp),
                tint = accent,
            )
        }
    }
}

internal fun foodArt(label: String): Int? {
    val s = label.lowercase()
    return when {
        "pazham pori" in s -> R.drawable.food_frit
        "bread" in s || "toast" in s -> R.drawable.food_toast
        "banana" in s -> R.drawable.food_banana
        "dosa" in s -> R.drawable.food_dos
        "biryani" in s || "kabsa" in s || "arroz" in s -> R.drawable.food_biryani
        "dal tadka" in s || "chana masala" in s || "curry" in s -> R.drawable.food_dal
        "hummus" in s -> R.drawable.food_hummus
        "rice" in s -> R.drawable.food_rice
        "chai" in s || "latte" in s || "coffee" in s || "tea," in s -> R.drawable.food_coffee
        "egg" in s -> R.drawable.food_egg
        else -> null
    }
}

@Composable
internal fun MealNumbers(pick: MealPick) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        macros.forEach { metric ->
            val reading = pick.reading(metric)
            val shade = metric.hue()
            val units =
                reading.value?.let { it.pretty() + if (reading.partial) "+ g" else " g" } ?: "—"
            Column(
                Modifier.weight(1f)
                    .background(shade.copy(.085f), RoundedCornerShape(13.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Txt(metric.title, 11, shade, semi, fit = true)
                Txt(units, 14, ink, semi, fit = true)
            }
        }
    }
}

@Composable
private fun FoodFactsLine(pick: MealPick) {
    val p = journal.profile
    Row(
        Modifier.fillMaxWidth().padding(top = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        macros.forEach { m ->
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(6.dp).background(m.hue(), CircleShape))
                Spacer(Modifier.width(4.dp))
                val reading = pick.reading(m)
                val number = if (reading.value == null) "—" else reading.display(p, m) + "g"
                Txt(
                    "$number ${m.title.lowercase()}",
                    12,
                    ink,
                    semi,
                    Modifier.weight(1f),
                    fit = true,
                )
            }
        }
    }
}

@Composable
private fun BestFood(
    pick: MealPick,
    caption: String,
    compact: Boolean,
    change: () -> Unit,
    add: () -> Unit,
) {
    val p = journal.profile
    val row = pick.cover
    val m = Metric.Energy
    val art = foodArt(row.label)
    val tone = if (art != null) gold else accent
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(panelFill)
            .background(Brush.horizontalGradient(listOf(Color.Transparent, tone.copy(.13f))))
            .padding(if (compact) 12.dp else 17.dp)
    ) {
        Row(
            Modifier.fillMaxWidth()
                .testTag("bestPortion")
                .clickable(onClickLabel = "Change portion", onClick = change),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                if (!compact) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(15.dp), tint = accent)
                        Txt("  " + caption.uppercase(), 11, accent, bold, fit = true)
                    }
                    Spacer(Modifier.height(7.dp))
                }
                Txt(
                    pick.name,
                    if (compact) 18 else if (pick.name.length > 22) 18 else if (uiScale) 21 else 25,
                    ink,
                    bold,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 5.dp),
                ) {
                    Txt(pick.portion, 13, muted, Modifier.weight(1f, false))
                    Icon(Icons.Rounded.ExpandMore, null, Modifier.size(16.dp), tint = muted)
                }
                if (row.source.startsWith("Nouri recipe") || row.label == "Masala dosa")
                    Txt("Recipe estimate", 12, muted)
            }
            if (row.photo.isNotBlank()) Thumbnail(row, if (compact) 58 else 88)
            else if (art != null)
                Image(
                    painterResource(art),
                    null,
                    Modifier.fillMaxWidth(if (compact) .25f else .39f)
                        .height(if (compact) 60.dp else 96.dp),
                )
            else Glyph(Icons.Rounded.Restaurant, tone, if (compact) 46 else 64)
        }
        if (!compact && !stackedDashboard && macros.all { pick.reading(it).value != null })
            FoodFactsLine(pick)
        Spacer(Modifier.height(if (compact) 6.dp else 12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Txt(
                    pick.reading(m).display(p, m),
                    if (compact) 25 else 31,
                    ink,
                    bold,
                    Modifier.weight(1f, false),
                    fit = true,
                )
                Txt(" " + p.unit(m), 13, muted)
            }
            Row(
                Modifier.testTag("bestAdd")
                    .semantics { contentDescription = "Add ${pick.name}" }
                    .clip(CircleShape)
                    .background(swatches[p.accent])
                    .clickable(role = Role.Button, onClick = add)
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 19.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Add, null, Modifier.size(19.dp), tint = Color(0xff191027))
                Txt(" Add", 15, Color(0xff191027), bold)
            }
        }
    }
}

@Composable
private fun FoodResult(pick: MealPick, change: () -> Unit, add: () -> Unit) {
    val p = journal.profile
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).clickable(onClick = change).padding(vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MealImage(pick.cover, if (uiScale) 44 else 50)
            Column(Modifier.weight(1f)) {
                Txt(pick.name, 15, ink, semi)
                Txt(pick.portion, 12, muted)
            }
            Column(horizontalAlignment = Alignment.End) {
                Txt(pick.reading(Metric.Energy).display(p, Metric.Energy), 17, ink, bold)
                Txt(p.unit(Metric.Energy), 11, muted)
            }
        }
        Spacer(Modifier.width(8.dp))
        IconButton(add, Modifier.size(48.dp)) {
            Box(
                Modifier.size(38.dp).background(softAccent, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Add, "Add ${pick.name}", Modifier.size(21.dp), tint = accent)
            }
        }
    }
    HorizontalDivider(color = ink.copy(.1f), thickness = .6.dp)
}

@Composable
private fun RepeatHero(pick: MealPick, group: String, adjust: () -> Unit, log: () -> Unit) {
    val b = journal
    val p = b.profile
    val row = pick.cover
    val date =
        when {
            row.kind == Kind.Favorite -> "Saved meal"
            row.day == b.date.minusDays(1) -> "Yesterday"
            row.day == b.date -> "Today"
            else -> row.day.format(shortDate)
        }
    val saved = remember(b.entries, pick) { b.savedMatch(pick).isNotEmpty() }
    Box(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(25.dp))
            .background(lerp(Color(0xff14101c), swatches[p.accent], .23f))
    ) {
        if (row.photo.isNotBlank()) {
            val file = b.image(row)
            val photo by
                produceState<ImageBitmap?>(null, file) {
                    value =
                        withContext(Dispatchers.IO) {
                            runCatching { readPhoto(file, 1100)?.asImageBitmap() }.getOrNull()
                        }
                }
            photo?.let {
                Image(
                    it,
                    "Meal photo",
                    Modifier.matchParentSize(),
                    contentScale = ContentScale.Crop,
                )
            }
        } else {
            val art = foodArt(row.label)
            if (art != null)
                Image(painterResource(art), null, Modifier.size(170.dp).align(Alignment.TopEnd))
            else
                Icon(
                    painterResource(R.drawable.nouri_silhouette),
                    null,
                    Modifier.align(Alignment.TopEnd).padding(18.dp).size(135.dp),
                    tint = swatches[p.accent].copy(.44f),
                )
        }
        Box(
            Modifier.matchParentSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Black.copy(.18f),
                            Color(0x39000000),
                            Color(0xee100913),
                            Color(0xfa0d0814),
                        )
                    )
                )
        )
        Column(
            Modifier.fillMaxWidth().heightIn(min = 263.dp).padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.background(Color.Black.copy(.68f), CircleShape)
                        .padding(horizontal = 11.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.History, null, Modifier.size(15.dp), tint = Color.White)
                    val source =
                        if (row.group.isNotBlank() && row.group != group) row.group else row.time()
                    Txt("  $date · $source", 12, Color.White, semi, fit = true)
                }
                Spacer(Modifier.weight(1f))
                IconButton(
                    { b.bookmark(pick) },
                    Modifier.size(39.dp).background(Color.Black.copy(.67f), CircleShape),
                ) {
                    Icon(
                        if (saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                        if (saved) "Remove saved meal" else "Save meal",
                        tint = Color.White,
                    )
                }
            }
            Column {
                Row(
                    Modifier.testTag("repeatPortions").clickable(onClick = adjust),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Txt(
                        pick.name,
                        if (uiScale) 20 else 23,
                        Color.White,
                        bold,
                        Modifier.weight(1f, false),
                        fit = pick.name.length <= 32,
                    )
                    Icon(
                        painterResource(R.drawable.today_chevron_right),
                        null,
                        Modifier.size(21.dp),
                        tint = Color.White,
                    )
                }
                val energy = pick.reading(Metric.Energy).display(p, Metric.Energy)
                val protein = pick.reading(Metric.Protein)
                val facts =
                    if (protein.value == null) ""
                    else " · ${protein.display(p,Metric.Protein)} g protein"
                Txt(
                    "${pick.portion} · $energy ${p.unit(Metric.Energy)}$facts",
                    13,
                    Color.White,
                    Modifier.padding(top = 5.dp, bottom = 13.dp),
                )
                Action(
                    if (row.group.isNotBlank() && row.group != group) "Log as ${group.lowercase()}"
                    else "Log ${group.lowercase()}",
                    Icons.Rounded.Add,
                    Modifier.fillMaxWidth().testTag("repeatNow"),
                    onTap = log,
                )
            }
        }
    }
}

@Composable
private fun MealReceipt(group: String) {
    val b = journal
    val notice = b.notice
    val p = b.profile
    val meals = b.dayRows.filter { it.kind == Kind.Meal && it.group == group }
    val energy = Metric.Energy
    val total = if (meals.isEmpty()) "0" else meals.observation(energy).display(p, energy)
    val unit = p.unit(energy)
    if (b.busy.isNotEmpty() || notice != null && notice.mealGroup == null) {
        NoticePill()
        return
    }
    val added = notice?.mealGroup == group
    val color = if (added) lerp(panelFill, readable(mint), .095f) else panelFill
    Row(
        Modifier.fillMaxWidth()
            .padding(vertical = 10.dp)
            .background(color, RoundedCornerShape(19.dp))
            .semantics { liveRegion = LiveRegionMode.Polite }
            .heightIn(min = 68.dp)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (added) {
            Glyph(Icons.Rounded.Check, readable(mint), 30)
            Spacer(Modifier.width(9.dp))
            Column(Modifier.weight(1f).clickable { b.done() }) {
                Txt(notice.text, 14, ink, semi, fit = true)
                Txt("$group · $total $unit", 12, muted)
            }
            Link("Undo") {
                if (b.notice === notice) {
                    b.notice = null
                    notice.undo?.invoke()
                }
            }
        } else {
            Column(Modifier.weight(1f)) {
                Txt("$group total", 13, muted)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Txt(total, 20, ink, bold)
                    Txt(" $unit", 12, muted)
                }
            }
            Link("View diary →") { b.select(0) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PortionSheet(
    pick: MealPick,
    group: String,
    dismiss: () -> Unit,
    log: (MealPick) -> Unit,
) {
    val b = journal
    val p = b.profile
    var amounts by remember(pick) { mutableStateOf(pick.rows.map { 1.0 }) }
    var invalid by remember(pick) { mutableStateOf(emptySet<Int>()) }
    val adjusted =
        pick.rows.mapIndexedNotNull { i, e ->
            if (amounts[i] <= 0 || i in invalid) null else e.multiplyPortion(amounts[i])
        }
    val choice = MealPick(adjusted)
    val energy = Metric.Energy
    ModalBottomSheet(
        onDismissRequest = dismiss,
        containerColor = panelFill,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier.verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Txt(pick.name, 23, ink, bold, Modifier.weight(1f))
                IconButton(dismiss) { Icon(Icons.Rounded.Close, "Close", tint = ink) }
            }
            pick.rows.forEachIndexed { i, row ->
                val factor = amounts[i]
                val count = row.amount.takeIf { it > 0 } ?: 1.0
                var grams by remember(row) { mutableStateOf(pick.byWeight) }
                var input by
                    remember(row) { mutableStateOf((if (grams) row.grams else count).inputText()) }
                val original = if (grams) row.grams else count
                val valid = i !in invalid
                val unit = if (grams) "Grams" else "Servings"
                fun update(s: String) {
                    input = s
                    val value = s.validAmount()
                    val next = (value ?: 0.0) / original
                    val allowed = value != null && (next == 0.0 || row.canScale(next))
                    invalid = if (allowed) invalid - i else invalid + i
                    if (allowed) amounts = amounts.toMutableList().apply { set(i, next) }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(11.dp),
                ) {
                    MealImage(row, 48)
                    Column(Modifier.weight(1f)) {
                        if (pick.rows.size > 1) Txt(row.label, 15, ink, semi)
                        else {
                            val baseWeight =
                                if (row.grams > 0) (row.grams / count).portionLabel() + " g" else ""
                            val database =
                                row.source.startsWith("USDA FoodData Central") ||
                                    row.source.startsWith("Nouri recipe")
                            val equivalent =
                                if (database)
                                    row.note
                                        .substringBefore(" · ")
                                        .takeUnless { it.startsWith("Per ") }
                                        .orEmpty()
                                else ""
                            val basis = equivalent.ifEmpty { "1 serving" }
                            Txt(
                                if (baseWeight.isBlank()) basis else "$basis = $baseWeight",
                                15,
                                ink,
                                semi,
                            )
                            if (!database && row.note.isNotBlank()) Txt(row.note, 13, muted)
                            if (database && row.note.contains(" · "))
                                Txt(row.note.substringAfter(" · "), 12, muted)
                        }
                        if (row.source.isNotBlank()) Txt(row.source, 12, muted)
                    }
                    Txt(
                        if (valid && row.has(energy))
                            "${p.show(energy,row.nutrient(energy)*factor)} ${p.unit(energy)}"
                        else "—",
                        15,
                        ink,
                        bold,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        if (row.grams > 0) {
                            MenuChip(unit, listOf("Servings", "Grams"), "portionUnit$i") { mode ->
                                val newMode = mode == "Grams"
                                if (grams != newMode) {
                                    grams = newMode
                                    input =
                                        ((if (newMode) row.grams else count) * factor).inputText()
                                    invalid = invalid - i
                                }
                            }
                        } else Txt("Servings", 14, muted)
                        if (valid && factor == 0.0)
                            Txt(if (pick.rows.size > 1) "Excluded" else "Enter quantity", 12, muted)
                        else if (valid && row.grams > 0) {
                            val servings = count * factor
                            val equivalent =
                                if (grams)
                                    servings.portionLabel() +
                                        if (servings.portionLabel() == "1") " serving"
                                        else " servings"
                                else (row.grams * factor).portionLabel() + " g total"
                            Txt(equivalent, 12, muted)
                        }
                    }
                    val increment = if (grams) 10.0 else .5
                    Orb(Icons.Rounded.Remove, "Less ${row.label}", 42) {
                        update((input.amount() - increment).coerceAtLeast(0.0).inputText())
                    }
                    androidx.compose.foundation.text.BasicTextField(
                        input,
                        { update(it.take(12)) },
                        Modifier.width(72.dp)
                            .testTag("portionValue$i")
                            .semantics { contentDescription = "$unit of ${row.label}" }
                            .padding(horizontal = 4.dp)
                            .background(subtle, RoundedCornerShape(13.dp))
                            .padding(vertical = 11.dp, horizontal = 3.dp),
                        textStyle =
                            androidx.compose.ui.text.TextStyle(
                                fontSize = 17.sp,
                                fontFamily = inter,
                                fontWeight = semi,
                                color = ink,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            ),
                        singleLine = true,
                        keyboardOptions =
                            androidx.compose.foundation.text.KeyboardOptions(
                                keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal
                            ),
                        cursorBrush = SolidColor(accent),
                    )
                    Orb(Icons.Rounded.Add, "More ${row.label}", 42) {
                        update((input.amount() + increment).inputText())
                    }
                }
                if (!valid) Txt("Enter a valid amount.", 13, readable(rose))
                if (pick.rows.size == 1) {
                    val quick =
                        if (grams) listOf(50.0, 100.0, 150.0, 200.0) else listOf(.5, 1.0, 1.5, 2.0)
                    ChoiceStrip(
                        quick.map { it.pretty() + if (grams) " g" else "×" },
                        quick.indexOf(input.validAmount()),
                        true,
                    ) {
                        update(quick[it].inputText())
                    }
                } else Rule()
            }
            if (adjusted.isNotEmpty() && invalid.isEmpty()) {
                MealNumbers(choice)
                if (pick.rows.size == 1)
                    Link("Edit food details") {
                        b.open(
                            Panel.EditMeal,
                            adjusted
                                .single()
                                .fresh(b.date, Kind.Meal)
                                .copy(group = group, bundle = ""),
                            "form",
                        )
                    }
            }
            val valid = invalid.isEmpty() && adjusted.isNotEmpty()
            val sum =
                if (valid) " · ${choice.reading(energy).display(p,energy)} ${p.unit(energy)}"
                else ""
            Action(
                "Add to ${group.lowercase()}$sum",
                Modifier.fillMaxWidth().testTag("addPortion"),
                enabled = valid,
            ) {
                log(choice)
            }
        }
    }
}
