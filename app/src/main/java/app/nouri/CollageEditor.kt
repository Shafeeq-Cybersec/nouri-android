package app.nouri

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlinx.coroutines.*

@Composable
internal fun SharingScreen(title: String, menu: @Composable (dismiss: () -> Unit) -> Unit,
    content: @Composable ColumnScope.(compact: Boolean) -> Unit) {
    val b = journal
    var more by remember { mutableStateOf(false) }
    BackHandler { b.done() }
    val background = if (dark) Color(0xff1e162e) else Color(0xffe9defe)
    val compact = windowDp.height < 695.dp || LocalDensity.current.fontScale > 1.3f
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(background, base, base)))
        .safeDrawingPadding().padding(horizontal = 14.dp, vertical = 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Orb(Icons.Rounded.Close, "Close preview", tint = ink) { b.done() }
            Txt(title, 22, ink, bold, Modifier.weight(1f).padding(horizontal = 8.dp), center = true, fit = true)
            Box {
                Orb(Icons.Rounded.MoreHoriz, "More sharing options", tint = ink) { more = true }
                DropdownMenu(more, { more = false }, containerColor = tile) { menu { more = false } }
            }
        }
        Column(Modifier.weight(1f).fillMaxWidth().then(if (compact) Modifier.verticalScroll(rememberScrollState()) else Modifier),
            horizontalAlignment = Alignment.CenterHorizontally) { content(compact) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SharingSheet(title: String, close: () -> Unit, body: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = tile) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding()
            .padding(horizontal = 22.dp).padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Txt(title, 23, ink, bold)
            body()
            Action("Done", Icons.Rounded.Check, Modifier.fillMaxWidth(), onTap = close)
        }
    }
}

@Composable
internal fun sharingMeals(entry: Entry?): List<Entry> {
    val b = journal
    val day = entry?.day ?: b.date
    return remember(day, entry) {
        (listOfNotNull(entry) + b.entries.filter { it.day == day && it.kind == Kind.Meal })
            .distinctBy { it.id }.sortedBy { it.started }
    }
}

@Composable
private fun LayoutTab(layout: MealLayout, active: Boolean, modifier: Modifier, change: () -> Unit) {
    val tone = if (active) accent else ink.copy(.85f)
    Column(modifier.clip(RoundedCornerShape(14.dp)).semantics { selected = active }
        .clickable(role = Role.Tab, onClick = change).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        val frames = remember(layout) {
            when (layout) {
                MealLayout.Mosaic -> mealFrames(layout, 3).onEach {
                    if (it.top > 0f) it.top = .5f else it.bottom = .5f
                }
                MealLayout.Stack -> mealFrames(layout, 2)
                MealLayout.Filmstrip -> mealFrames(layout, 3)
            }
        }
        Canvas(Modifier.size(44.dp).padding(1.dp)) {
            val pen = Stroke(if (active) 2.2.dp.toPx() else 1.8.dp.toPx())
            for (f in frames) {
                val inset = pen.width / 2
                drawRoundRect(tone, Offset(f.left * size.width + inset, f.top * size.height + inset),
                    Size(f.width() * size.width - pen.width, f.height() * size.height - pen.width),
                    androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()), style = pen)
            }
        }
        Spacer(Modifier.height(4.dp))
        Txt(layout.name, 14, tone, semi, fit = true)
    }
}

private enum class CollageTool { Meals, Details, Expand }

@Composable
internal fun CollageEditor(entry: Entry?) {
    val b = journal
    val context = LocalContext.current
    val day = remember { entry?.day ?: b.date }
    val rows = sharingMeals(entry)
    val profile = b.profile
    val artist = remember(context) { StoryArtist(context) }
    val initial = remember(rows) {
        val cover = entry ?: rows.maxWithOrNull(compareBy<Entry> { it.photo.isNotBlank() }.thenBy { it.nutrient(Metric.Energy) })
        (listOfNotNull(cover) + rows).distinctBy { it.id }.take(6).map { it.id }
    }
    var ids by rememberSaveable { mutableStateOf(initial) }
    val selectedRows = remember(ids, rows) { ids.mapNotNull { id -> rows.find { it.id == id } } }
    var layout by rememberSaveable { mutableStateOf(MealLayout.Mosaic) }
    var size by rememberSaveable { mutableStateOf(CardSize.Story) }
    var title by rememberSaveable { mutableStateOf("My day") }
    var names by rememberSaveable { mutableStateOf(true) }
    var calories by rememberSaveable { mutableStateOf(true) }
    var macros by rememberSaveable { mutableStateOf(true) }
    var brand by rememberSaveable { mutableStateOf(true) }
    var tool by remember { mutableStateOf<CollageTool?>(null) }
    var status by remember { mutableStateOf("") }
    val settings = CollageOptions(title, names, calories, macros, brand)
    val totals = cardDetails(selectedRows, day, profile, null, title, false, macros, false)
    val tiles = key(selectedRows, profile) {
        produceState<List<CollageTile>?>(null) {
            value = withContext(Dispatchers.IO) {
                selectedRows.map { meal ->
                    val amount = listOf(meal).observation(Metric.Energy).display(profile, Metric.Energy)
                    val photo = if (meal.photo.isBlank()) null else runCatching { readPhoto(b.image(meal), 1440) }.getOrNull()
                    CollageTile(meal.label, amount + " " + totals.unit, photo)
                }
            }
        }.value
    }
    val picture = key(tiles, layout, size, settings) {
        produceState<Bitmap?>(null) {
            if (!tiles.isNullOrEmpty()) {
                if (tool == CollageTool.Details) delay(110)
                value = withContext(Dispatchers.Default) { artist.collage(size, layout, tiles, totals, settings) }
            }
        }.value
    }
    val actions = rememberImageActions(picture, size) { status = it }
    SharingScreen("What I Ate Today", menu = { close ->
        DropdownMenuItem(text = { Txt("Nutrition stickers") }, onClick = { close(); b.open(Panel.Stickers, entry) })
        DropdownMenuItem(text = { Txt("Share day") }, onClick = { close(); b.open(Panel.Share) })
    }) { compact ->
        FormatStrip(size) { size = it; status = "" }
        BoxWithConstraints(Modifier.fillMaxWidth().then(if (compact) Modifier.height(372.dp) else Modifier.weight(1f))
            .padding(top = 4.dp), contentAlignment = Alignment.Center) {
            val ratio = 1080f / size.height
            val shape = RoundedCornerShape(18.dp)
            Box(Modifier.width(minOf(maxWidth, maxHeight * ratio)).aspectRatio(ratio).clip(shape)
                .background(tile).border(1.dp, ink.copy(alpha = .14f), shape).testTag("collagePreview")
                .clickable(enabled = picture != null, onClickLabel = "View full image") { tool = CollageTool.Expand },
                contentAlignment = Alignment.Center) {
                if (picture != null) Image(picture.asImageBitmap(),
                    "${layout.name}, ${totals.title}, ${totals.energy} ${totals.unit}", Modifier.fillMaxSize())
                else if (selectedRows.isEmpty()) Hint("Choose a meal")
                else CircularProgressIndicator(Modifier.size(25.dp), color = accent, strokeWidth = 2.dp)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            ToolButton("Meals", Icons.Outlined.RiceBowl) { tool = CollageTool.Meals }
            ToolButton("Details", Icons.Outlined.Tune) { tool = CollageTool.Details }
        }
        Row(Modifier.fillMaxWidth(.9f)) {
            MealLayout.entries.forEach { option ->
                LayoutTab(option, layout == option, Modifier.weight(1f)) { layout = option; status = "" }
            }
        }
        Spacer(Modifier.height(11.dp))
        if (status.isNotBlank()) Txt(status, 14, accent, semi, Modifier.padding(bottom = 8.dp))
        CardButtons(picture, actions)
    }
    when (tool) {
        CollageTool.Meals -> SharingSheet("Meals", { tool = null }) {
            Hint("Select up to six meals. Only selected meals count toward the total.")
            (selectedRows + rows.filterNot { it.id in ids }).forEach { row ->
                key(row.id) {
                    val index = ids.indexOf(row.id)
                    val active = index >= 0
                    val canChange = if (active) ids.size > 1 else ids.size < 6
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                            .semantics { selected = active }
                            .clickable(enabled = canChange, role = Role.Checkbox) {
                                ids = if (active) ids - row.id else ids + row.id
                            }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(if (active) Icons.Rounded.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                                null, tint = if (active) accent else muted)
                            MealImage(row, 42)
                            Txt(row.label, 14, ink, semi, Modifier.weight(1f))
                        }
                        if (active) {
                            fun move(step: Int) {
                                ids = ids.toMutableList().apply { add(index + step, removeAt(index)) }
                            }
                            IconButton({ move(-1) }, enabled = index > 0) {
                                Icon(Icons.Rounded.KeyboardArrowUp, "Move " + row.label + " up")
                            }
                            IconButton({ move(1) }, enabled = index < ids.lastIndex) {
                                Icon(Icons.Rounded.KeyboardArrowDown, "Move " + row.label + " down")
                            }
                        }
                    }
                }
            }
        }
        CollageTool.Details -> SharingSheet("Details", { tool = null }) {
            Field("Title", title, modifier = Modifier.testTag("collageTitle")) { title = it.take(64) }
            SwitchLine("Show meal names", names) { names = it }
            SwitchLine("Show energy on photos", calories) { calories = it }
            SwitchLine("Show macros", macros) { macros = it }
            SwitchLine("Show Nouri", brand) { brand = it }
            Hint("A + means a partial total and — means missing data.")
        }
        CollageTool.Expand -> FullCard(picture) { tool = null }
        null -> Unit
    }
}
