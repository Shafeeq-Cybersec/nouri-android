package app.nouri

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScanSheet(
    title: String,
    tag: String,
    dismiss: () -> Unit,
    body: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = dismiss,
        containerColor = panelFill,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 29.dp, topEnd = 29.dp),
        dragHandle = {
            Box(
                Modifier.padding(top = 10.dp, bottom = 10.dp)
                    .size(40.dp, 4.dp)
                    .background(muted.copy(.5f), CircleShape)
            )
        },
    ) {
        Column(
            Modifier.fillMaxWidth().testTag(tag).padding(horizontal = 18.dp).padding(bottom = 17.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Txt(title, 23, ink, bold, Modifier.weight(1f))
                IconButton(dismiss, Modifier.size(42.dp).background(subtle, CircleShape)) {
                    Icon(Icons.Rounded.Close, "Close editor", Modifier.size(20.dp), tint = ink)
                }
            }
            Spacer(Modifier.height(13.dp))
            body()
        }
    }
}

@Composable
internal fun ScanPortionEditor(d: MealScanDraft, photo: ImageBitmap?) {
    val i = d.editIndex
    val food = d.items[i]
    val p = journal.profile
    val m = Metric.Energy
    val u = p.unit(m)
    val name = food.unit
    val unit =
        name.replaceFirstChar { it.uppercase() } + if (name == "tsp" || name == "tbsp") "" else "s"
    var grams by rememberSaveable { mutableStateOf(true) }
    var input by rememberSaveable { mutableStateOf(food.grams.inputText()) }
    val otherGrams = d.items.sumOf { it.grams } - food.grams
    val max = (10000.0 - otherGrams).coerceAtLeast(0.0)
    val factor = if (grams) 1.0 else food.perUnit
    val weight = (input.validAmount() ?: 0.0) * factor
    val updated =
        remember(weight, food) {
            if (weight !in .01..max) null
            else d.items.toMutableList().apply { set(i, food.copy(grams = weight)) }
        }
    val candidate = remember(updated) { updated?.let { runCatching { d.entry(it) }.getOrNull() } }
    val valid = candidate != null
    val part = candidate?.parts?.getOrNull(i)
    val before = d.entry().nutrient(m)
    val inc = if (!grams) .25 else if (food.perUnit < 25) 1.0 else 10.0
    val close = { d.editIndex = -1 }
    ScanSheet("Edit portion", "scanPortion", close) {
        val keyboard = LocalSoftwareKeyboardController.current
        val focus = LocalFocusManager.current
        fun finishTyping() {
            focus.clearFocus()
            keyboard?.hide()
        }
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ScanTile(food, photo, 55)
                Column(Modifier.weight(1f)) {
                    Txt(food.original.name, 18, ink, bold)
                    Txt("1 $name ≈ ${food.perUnit.portionLabel()} g", 12, muted)
                }
                Txt(if (part == null) "—" else p.show(m, part.facts[0]), 22, ink, bold)
                Txt(u, 13, muted)
            }
            HorizontalDivider(color = ink.copy(.13f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Txt("Amount", 15, ink, semi, Modifier.weight(1f))
                MenuChip(if (grams) "Grams" else unit, listOf("Grams", unit), "scanUnit") {
                    val next = it == "Grams"
                    if (next != grams) {
                        grams = next
                        input =
                            ((if (valid) weight else food.grams) / if (next) 1.0 else food.perUnit)
                                .inputText()
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                Orb(Icons.Rounded.Remove, "Smaller portion", 47) {
                    input =
                        (input.amount() - inc).coerceAtLeast(if (grams) 1.0 else .01).inputText()
                }
                BasicTextField(
                    input,
                    { input = it.take(12) },
                    Modifier.weight(1f)
                        .testTag("scanAmount")
                        .semantics {
                            contentDescription = "Amount in " + if (grams) "grams" else unit
                        }
                        .padding(vertical = 3.dp),
                    singleLine = true,
                    textStyle =
                        TextStyle(
                            color = if (valid) ink else readable(rose),
                            fontWeight = bold,
                            fontFamily = numbers,
                            fontSize = 36.sp,
                            textAlign = TextAlign.Center,
                        ),
                    keyboardOptions =
                        KeyboardOptions(
                            keyboardType = KeyboardType.Decimal,
                            imeAction = ImeAction.Done,
                        ),
                    keyboardActions = KeyboardActions(onDone = { finishTyping() }),
                    cursorBrush = SolidColor(accent),
                )
                Orb(Icons.Rounded.Add, "Larger portion", 47) {
                    input = (input.amount() + inc).inputText()
                }
            }
            val shortcuts = listOf(.5, .75, 1.0, 1.5).map { it * food.perUnit }
            ChoiceStrip(
                if (grams) shortcuts.map { it.portionLabel() + " g" }
                else listOf("½", "¾", "1", "1½"),
                shortcuts.indexOfFirst { kotlin.math.abs(weight - it) < .00001 },
                true,
            ) {
                input = (shortcuts[it] / factor).inputText()
                finishTyping()
            }
            if (part == null)
                Txt("Enter a positive amount up to ${max.portionLabel()} g.", 13, readable(rose))
            else ScanMacros(part)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier.weight(1f)
                        .clip(CircleShape)
                        .background(subtle)
                        .testTag("scanReplace")
                        .clickable {
                            d.replacing = true
                            d.picking = true
                        }
                        .heightIn(min = 46.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.SwapHoriz, null, Modifier.size(18.dp), tint = accent)
                    Txt(" Replace", 14, accent, semi, fit = true)
                }
                val removable = d.items.size > 1
                Row(
                    Modifier.weight(1f)
                        .clip(CircleShape)
                        .background(subtle)
                        .alpha(if (removable) 1f else .4f)
                        .testTag("scanRemove")
                        .clickable(enabled = removable) {
                            d.editFoods(d.items.filterIndexed { j, _ -> j != i })
                            close()
                        }
                        .heightIn(min = 46.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        null,
                        Modifier.size(18.dp),
                        tint = readable(rose),
                    )
                    Txt(" Remove", 14, readable(rose), semi, fit = true)
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(vertical = 3.dp).semantics {
                    liveRegion = LiveRegionMode.Polite
                },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Txt("Meal total", 15, ink, semi, Modifier.weight(1f), fit = true)
                if (candidate != null && p.show(m, candidate.nutrient(m)) != p.show(m, before)) {
                    Text(
                        p.show(m, before),
                        fontFamily = inter,
                        color = muted,
                        textDecoration = TextDecoration.LineThrough,
                        fontSize = 14.sp,
                    )
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowForward,
                        null,
                        Modifier.size(16.dp),
                        tint = muted,
                    )
                }
                Txt(
                    if (candidate == null) "—" else p.show(m, candidate.nutrient(m)) + " " + u,
                    19,
                    ink,
                    bold,
                    Modifier.testTag("scanNewTotal"),
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        ScanButton(
            "Save portion",
            Modifier.fillMaxWidth().testTag("saveScanPortion"),
            icon = Icons.Rounded.Check,
            enabled = valid,
        ) {
            if (valid && updated != null) {
                d.editFoods(updated)
                close()
            }
        }
    }
}

@Composable
internal fun ScanFoodPicker(d: MealScanDraft, initialQuery: String = "") {
    val b = journal
    val p = b.profile
    val day = d.row.day
    val group = d.row.group
    val replacing = d.replacing
    val close = { d.picking = false }
    var query by rememberSaveable { mutableStateOf(initialQuery) }
    var warning by remember { mutableStateOf("") }
    val results =
        key(query) {
            val found by
                produceState<List<Entry>?>(null, p.cuisine, b.entries) {
                    val q = FoodQuery.parse(query)
                    val catalog = FoodLibrary.get(b)
                    val prior = b.entries
                    value =
                        withContext(Dispatchers.Default) {
                            val words = searchKey(q.text).split(' ').filter(String::isNotBlank)
                            val own =
                                prior
                                    .asSequence()
                                    .filter { it.kind == Kind.Favorite || it.kind == Kind.Meal }
                                    .filter {
                                        it.grams > 0 && foodMatches(words, searchKey(it.label))
                                    }
                                    .distinctBy { it.label }
                                    .take(8)
                                    .toList()
                            val rows =
                                catalog.find(q.text, p.cuisine, false, 45).map {
                                    it.entry(day, group)
                                }
                            (own + rows)
                                .filter { it.has(Metric.Energy) && macros.all(it::has) }
                                .mapNotNull { entry -> q.size(MealPick(listOf(entry)))?.cover }
                                .distinctBy { it.label.lowercase() to it.source }
                        }
                }
            found
        }
    ScanSheet(if (replacing) "Replace food" else "Add food", "scanPicker", close) {
        OutlinedTextField(
            query,
            {
                query = it.take(200)
                warning = ""
            },
            Modifier.fillMaxWidth().testTag("scanSearch"),
            shape = RoundedCornerShape(17.dp),
            singleLine = true,
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            placeholder = { Txt("Search foods or enter a weight", 15, muted, fit = true) },
        )
        Spacer(Modifier.height(10.dp))
        if (warning.isNotEmpty()) Txt(warning, 14, readable(rose))
        when {
            results == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
            results.isEmpty() ->
                Hint("No matches with a weight and macros. Try another food or amount.")
            else ->
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 445.dp)) {
                    items(results) { food ->
                        val old = if (replacing) d.items[d.editIndex] else null
                        Row(
                            Modifier.fillMaxWidth()
                                .testTag("pickScanFood")
                                .clickable {
                                    if (d.step == ScanStep.Checking && d.offline) {
                                        d.reviewLocal(food)
                                        return@clickable
                                    }
                                    val perServing =
                                        food.grams / (food.amount.takeIf { it > 0 } ?: 1.0)
                                    val part =
                                        DetectedFood(
                                            Portion(
                                                food.label,
                                                food.grams,
                                                food.nutrients,
                                                food.known,
                                            ),
                                            pin = null,
                                            perUnit = perServing,
                                            source = food.scanSource(),
                                            reference = food.label,
                                        )
                                    val updated = d.items.toMutableList()
                                    val idx = if (old != null) d.editIndex else updated.size
                                    if (old != null) updated[idx] = part else updated.add(part)
                                    if (runCatching { d.entry(updated) }.isSuccess) {
                                        if (
                                            d.localReview &&
                                                replacing &&
                                                d.items.size == 1 &&
                                                d.name == old?.original?.name
                                        )
                                            d.name = food.label
                                        d.editFoods(updated)
                                        d.editIndex = -1
                                        close()
                                    } else warning = "Try a smaller serving."
                                }
                                .heightIn(min = 65.dp)
                                .padding(vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            MealImage(food, 42)
                            Column(Modifier.weight(1f)) {
                                Txt(food.label, 15, ink, semi)
                                Txt(
                                    food.grams.portionLabel() +
                                        " g · " +
                                        p.show(Metric.Energy, food.nutrient(Metric.Energy)) +
                                        " " +
                                        p.unit(Metric.Energy),
                                    12,
                                    muted,
                                )
                            }
                            Icon(
                                if (replacing) Icons.Rounded.SwapHoriz else Icons.Rounded.Add,
                                null,
                                tint = accent,
                            )
                        }
                        HorizontalDivider(color = ink.copy(.08f))
                    }
                }
        }
    }
}
