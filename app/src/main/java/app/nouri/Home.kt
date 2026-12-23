package app.nouri

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

val shortDate: DateTimeFormatter
    get() =
        DateTimeFormatter.ofPattern(
            android.text.format.DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEMMMd")
        )

fun Entry.time() =
    Instant.ofEpochMilli(started)
        .atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("h:mm a"))

@Composable
fun Home() {
    val b = journal
    val all = b.dayRows
    val rows =
        all.filter {
            it.kind in
                listOf(
                    Kind.Meal,
                    Kind.Photo,
                    Kind.Weight,
                    Kind.Workout,
                    Kind.Water,
                    Kind.Fast,
                    Kind.Steps,
                    Kind.Measurement,
                )
        }
    val compact = stackedDashboard || windowDp.height < 660.dp
    val tight = windowDp.height < 835.dp || windowDp.width < 370.dp
    val gap = if (compact) 5.dp else if (tight) 8.dp else 14.dp
    val margin = if (tight) 18.dp else 20.dp
    val isToday = b.date == b.today
    var week by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var showOther by androidx.compose.runtime.saveable.rememberSaveable(b.date) { mutableStateOf(false) }
    val title =
        if (isToday) copyText(R.string.n_today)
        else if (b.date == b.today.minusDays(1)) copyText(R.string.n_yesterday)
        else b.date.format(DateTimeFormatter.ofPattern("EEEE", appLocale))
    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth().testTag("diary"),
            contentPadding = PaddingValues(
                start = margin, end = margin, top = if (tight) 4.dp else 8.dp, bottom = 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            item { TodayTitle(title) { week = !week } }
            if (week) item { WeekStrip() }
            item {
                Column(
                    Modifier.fillMaxWidth().pointerInput(b.date) {
                        var travel = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { travel = 0f },
                            onDragEnd = {
                                if (travel > 62.dp.toPx()) b.navigate(-1)
                                if (travel < -62.dp.toPx()) b.navigate(1)
                            },
                        ) { change, delta ->
                            change.consume()
                            travel += delta
                        }
                    },
                    verticalArrangement = Arrangement.spacedBy(0.dp),
                ) {
                    Spacer(Modifier.height(if (compact) 2.dp else gap))
                    EnergySummary(rows)
                }
            }
            item {
                Spacer(Modifier.height(if (compact) 9.dp else 19.dp))
                DailyTrackers(rows)
            }
            if (b.active != null) item { Link("Resume training") { b.select(4) } }
            if (b.drafts.items.isNotEmpty()) item { ResumeMeals() }
            item {
                Spacer(Modifier.height(if (tight) 2.dp else 7.dp))
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    Txt("Meals",20,ink,bold,Modifier.weight(1f))
                    Row(Modifier.testTag("repeatMeal").clickable { b.open(Panel.Food,text="repeat") }
                        .heightIn(min=46.dp),verticalAlignment=Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Repeat,null,Modifier.size(17.dp),tint=accent)
                        Txt(" Repeat",14,accent,semi)
                    }
                }
            }
            if (rows.none { it.kind == Kind.Meal }) item {
                Row(Modifier.fillMaxWidth().padding(vertical=5.dp)
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(18.dp))
                    .background(panelFill).clickable(onClickLabel="Enter a meal") { b.open(Panel.EditMeal,b.newMeal(),"simple") }
                    .padding(horizontal=14.dp,vertical=14.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Glyph(Icons.Rounded.Restaurant,accent,40)
                    Column(Modifier.weight(1f)){
                        Txt("No meals logged",16,ink,semi)
                        Txt("Enter a meal manually",13,muted)
                    }
                    Icon(Icons.Rounded.ChevronRight,null,Modifier.size(20.dp),tint=muted)
                }
            }
            if (rows.none { it.kind == Kind.Meal }) item {
                PreviewExamples()
            }
            val food = rows.filter { it.kind == Kind.Meal || it.kind == Kind.Photo }
            val groups = food.groupBy { if(it.kind == Kind.Photo) "Photos" else it.group.ifBlank { "Snack" } }
            val ordered = categories + "Photos"
            for (group in groups.keys.sortedBy { ordered.indexOf(it) }) {
                val entries = groups.getValue(group)
                if (entries.size > 1 && entries.first().kind == Kind.Meal)
                    item { Heading(group, "Combine") { b.open(Panel.Combine, text = group) } }
                items(entries, key = { it.id }) { row -> DiaryLine(row, home = true) }
            }
            val other = rows.filterNot { it.kind == Kind.Meal || it.kind == Kind.Photo }
            if (other.isNotEmpty()) {
                item {
                    Row(Modifier.fillMaxWidth().padding(top = 12.dp,bottom=4.dp)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(17.dp))
                        .background(panelFill).testTag("otherEntries").clickable { showOther = !showOther }
                        .heightIn(min=54.dp).padding(horizontal=14.dp),
                        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                        val types = other.map { it.kind }.distinct()
                        val waterOnly = types.singleOrNull() == Kind.Water
                        Icon(if (waterOnly) Icons.Rounded.WaterDrop else Icons.Rounded.History,
                            null,Modifier.size(19.dp),tint=if(waterOnly) waterBlue else accent)
                        Txt(if(waterOnly) "Water history" else "Other entries",15,ink,semi,Modifier.weight(1f))
                        Txt(when {
                            waterOnly -> b.profile.waterTotal(other.value(Metric.Water))
                            other.size==1 -> other.first().label
                            else -> "${other.size} entries"
                        },13,muted,Modifier.widthIn(max=120.dp),fit=true)
                        Icon(if(showOther) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            if(showOther)"Collapse entries" else "Expand entries",Modifier.size(19.dp),tint=muted)
                    }
                }
                if(showOther) items(other,key={it.id}) { row -> DiaryLine(row,home=true) }
            }
            if (b.fast != null) item { Link("Fasting timer") { b.open(Panel.Fasting) } }
            item {
                Rule()
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Link("History", muted) { b.open(Panel.History) }
                    Link(if (b.date in b.profile.flexDays) "On break" else "Flex day", muted) { b.open(Panel.Breaks) }
                    Link("Share day", muted) { b.open(Panel.Share) }
                }
            }
            if (rows.any { it.kind == Kind.Meal }) item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Link("What I Ate Today") { b.open(Panel.Collage) }
                    Link("Nutrition stickers") { b.open(Panel.Stickers) }
                }
            }
            item { Spacer(Modifier.height(4.dp)) }
        }
        if (b.showWaterNotice) WaterNotice() else FoodBar()
    }
}

@Composable
fun DiaryLine(row: Entry, home: Boolean = false) {
    val b = journal
    val p = b.profile
    val meal = row.kind == Kind.Meal || row.kind == Kind.Favorite
    val detail = when (row.kind) {
        Kind.Meal, Kind.Favorite -> listOf(row.group, row.foodContext()).filter { it.isNotBlank() }.joinToString(" · ")
        Kind.Water, Kind.Weight, Kind.Steps ->
            Metric.valueOf(row.kind.name).let { "${p.show(it,row.amount)} ${p.unit(it)} · ${row.time()}" }
        Kind.Fast -> if (row.amount == 0.0) "In progress" else "${row.amount.pretty()} min"
        Kind.Workout -> "${row.day.format(shortDate)} · ${row.trainingDetail()}"
        Kind.Measurement -> "${row.amount.pretty()} " + if (row.label == "Body fat") "%" else "cm"
        else -> row.time()
    }
    Column {
        Row(Modifier.fillMaxWidth().testTag("log" + row.kind.name)
            .pointerInput(row) {
                var swipe = 0f
                detectHorizontalDragGestures(onDragStart = { swipe = 0f }, onDragEnd = {
                    if (swipe < -size.width * .38f) b.open(Panel.Confirm, row)
                    if (swipe > size.width * .38f && meal) b.favorite(row)
                }) { change, dx -> change.consume(); swipe += dx }
            }.combinedClickable(onClickLabel = "Edit entry", onClick = { b.edit(row) },
                onLongClickLabel = "Share meal",
                onLongClick = if (meal) { { b.open(Panel.Share, row) } } else null)
            .heightIn(min = if(home && meal) 69.dp else 56.dp).padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            if (home && meal) {
                MealLine(row)
            } else {
                if (row.photo.isNotBlank()) {
                    Thumbnail(row, 44)
                    Spacer(Modifier.width(10.dp))
                }
                Column(Modifier.weight(1f)) {
                    if (meal && LocalDensity.current.fontScale < 1.24f && windowDp.width >= 355.dp) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Txt(row.label, 17, ink, semi, Modifier.weight(1f))
                            val m = Metric.Energy
                            Txt(if (row.has(m)) "${p.show(m, row.nutrient(m))} ${p.unit(m)}" else "—", 15, ink, bold)
                        }
                        val protein = if (row.has(Metric.Protein)) "${row.nutrient(Metric.Protein).pretty()} g protein" else "Protein missing"
                        Txt(listOf(detail, protein).filter(String::isNotBlank).joinToString(" · "), 14, muted)
                    } else {
                        Txt(row.label, 17, ink, semi)
                        if (detail.isNotBlank()) Txt(detail, 14, muted)
                        if (meal) Txt(row.foodSummary(p), 14, ink)
                    }
                }
                if (meal) {
                    val liked = b.entries.any { it.kind == Kind.Favorite && it.label.equals(row.label, true) }
                    IconButton({ b.favorite(row) }) {
                        Icon(if (liked) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                            if (liked) "Unfavorite" else "Favorite", tint = if (liked) accent else muted)
                    }
                } else if (row.kind == Kind.Workout) {
                    Icon(Icons.Rounded.ChevronRight, null, tint = muted)
                } else IconButton({ b.open(Panel.Confirm, row) }) {
                    Icon(Icons.Rounded.DeleteOutline, "Remove", tint = muted)
                }
            }
        }
        if (home && meal) HorizontalDivider(Modifier.padding(start = 69.dp), thickness = .6.dp, color = ink.copy(alpha = .13f))
        else Rule()
    }
}

@Composable
fun MealImage(row: Entry, side: Int = 56) {
    val art=foodArt(row.label)
    Box(Modifier.size(side.dp).background(subtle, androidx.compose.foundation.shape.RoundedCornerShape(16.dp)),
        contentAlignment = Alignment.Center) {
        if (row.photo.isNotBlank()) Thumbnail(row, side)
        else if (art!=null) Image(androidx.compose.ui.res.painterResource(art),null,Modifier.fillMaxSize(.95f))
        else Icon(when (row.group) {
            "Breakfast" -> Icons.Rounded.FreeBreakfast
            "Snack" -> Icons.Rounded.LocalCafe
            else -> Icons.Rounded.Restaurant
        }, null, tint = accent)
    }
}

@Composable
private fun RowScope.MealLine(row: Entry) {
    val p = journal.profile
    val info = listOf(row.group, row.time()).filter { it.isNotBlank() }.joinToString("  ·  ")
    val large = stackedDashboard
    val scaled = LocalDensity.current.fontScale > 1.15f && !large
    MealImage(row, if (scaled) 46 else 50)
    Spacer(Modifier.width(11.dp))
    Column(Modifier.weight(1f).padding(end=8.dp)) {
        Txt(row.label, if(scaled) 13 else 15, ink, semi)
        Spacer(Modifier.height(3.dp))
        Txt(info,if(scaled) 11 else 12,muted)
    }
    val m=Metric.Energy
    Column(horizontalAlignment=Alignment.End) {
        Txt(if(row.has(m)) p.show(m,row.nutrient(m)) else "—",if(scaled) 14 else 17,ink,bold)
        Txt(p.unit(m),11,muted)
    }
}
