package app.nouri

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*

internal val panelFill: Color
    @Composable get() = if (dark) Color(0xff1b1a22) else tile
internal val subtle: Color
    @Composable get() = if (dark) Color(0xff24232c) else Color(0xffeeedf4)
internal val softAccent: Color
    @Composable get() = lerp(base, accent, .13f)
internal val uiScale: Boolean
    @Composable get() = LocalDensity.current.fontScale > 1.15f

@Composable
internal fun MealTitle(title: String, group: String, select: (String) -> Unit) {
    val b = journal
    Row(
        Modifier.fillMaxWidth().heightIn(min = 66.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Txt(title, if (uiScale) 24 else 29, ink, bold, Modifier.weight(1f), fit = true)
        MenuChip(group, categories, "mealGroup", select)
        IconButton({ b.done() }, Modifier.size(44.dp)) {
            Box(
                Modifier.size(36.dp).background(subtle, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Close, "Close", Modifier.size(19.dp), tint = ink)
            }
        }
    }
}

@Composable
internal fun MenuChip(value: String, choices: List<String>, tag: String, change: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.testTag(tag).heightIn(min = 44.dp).clickable { expanded = true },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.background(softAccent, RoundedCornerShape(15.dp))
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Txt(
                    value,
                    if (uiScale) 11 else 13,
                    accent,
                    semi,
                    Modifier.widthIn(max = 145.dp),
                    fit = true,
                )
                Icon(Icons.Rounded.ExpandMore, "Choose $tag", Modifier.size(16.dp), tint = accent)
            }
        }
        DropdownMenu(expanded, { expanded = false }, containerColor = panelFill) {
            choices.forEach { name ->
                DropdownMenuItem(
                    text = { Txt(name, 16, if (name == value) accent else ink) },
                    onClick = {
                        change(name)
                        expanded = false
                    },
                )
            }
        }
    }
}

@Composable
internal fun ChoiceStrip(
    labels: List<String>,
    current: Int,
    pills: Boolean = false,
    set: (Int) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .background(if (pills) Color.Transparent else subtle, RoundedCornerShape(18.dp))
            .padding(if (pills) 0.dp else 4.dp),
        horizontalArrangement = Arrangement.spacedBy(if (pills) 7.dp else 4.dp),
    ) {
        labels.forEachIndexed { i, name ->
            val on = i == current
            val shape = if (pills) CircleShape else RoundedCornerShape(14.dp)
            val fill =
                when {
                    !on -> Color.Transparent
                    pills -> softAccent
                    dark -> Color(0xff41404b)
                    else -> Color.White
                }
            Box(
                Modifier.weight(1f)
                    .clip(shape)
                    .background(fill)
                    .then(
                        if (pills)
                            Modifier.border(
                                1.dp,
                                if (on) accent.copy(.5f) else ink.copy(.13f),
                                shape,
                            )
                        else Modifier
                    )
                    .semantics { selected = on }
                    .clickable(role = Role.Tab) { set(i) }
                    .heightIn(min = if (pills) 40.dp else 36.dp)
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Txt(
                    name,
                    if (uiScale) 12 else 13,
                    if (pills && on) accent else if (on || pills) ink else muted,
                    semi,
                    fit = true,
                )
            }
        }
    }
}

@Composable
internal fun Personalize() {
    val b = journal
    val p = b.profile
    val welcome = b.route?.text == "welcome"
    val goals = listOf("Track my meals", "Build a protein habit", "Drink more water")
    val aims = listOf("Consistency", "Nutrition", "Hydration")
    var focus by rememberSaveable { mutableIntStateOf(aims.indexOf(p.aim).coerceAtLeast(0)) }
    var changed by rememberSaveable { mutableStateOf(welcome) }
    var region by rememberSaveable { mutableStateOf(p.cuisine) }
    val systems = listOf("Metric", "US customary")
    var units by rememberSaveable {
        mutableStateOf(if (p.pounds != p.ounces) "Custom" else systems[if (p.pounds) 1 else 0])
    }
    fun leave() {
        if (welcome) b.configure(p.copy(personalized = true))
        b.done()
    }
    BackHandler { leave() }
    val hue = accent
    Column(
        Modifier.fillMaxSize()
            .safeDrawingPadding()
            .padding(horizontal = 18.dp)
            .verticalScroll(rememberScrollState())
            .padding(bottom = 18.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painterResource(R.drawable.nouri_silhouette),
                null,
                Modifier.size(27.dp),
                tint = hue,
            )
            Txt(" Nouri", 20, hue, bold, Modifier.weight(1f))
            Link(if (welcome) "Skip" else "Cancel") { leave() }
        }
        Box(
            Modifier.fillMaxWidth().height(if (windowDp.height < 780.dp) 122.dp else 151.dp),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxHeight().aspectRatio(1f)) {
                val k = size.height / 192f
                drawCircle(Brush.radialGradient(listOf(hue.copy(.20f), Color.Transparent)))
                repeat(42) { i ->
                    val x = (63 + i * .48f) * k
                    val y = (42 + i * .45f) * k
                    rotate(-72 + i * 3.2f) {
                        drawOval(
                            hue.copy(.32f + i / 92f),
                            Offset(center.x - x, center.y - y),
                            Size(2 * x, 2 * y),
                            style = Stroke(k * .93f),
                        )
                    }
                }
            }
            Icon(
                painterResource(R.drawable.nouri_silhouette),
                null,
                Modifier.fillMaxHeight(.37f).aspectRatio(1f),
                tint = hue,
            )
        }
        Txt("Make Nouri yours", 29, ink, bold, Modifier.fillMaxWidth(), center = true, fit = true)
        Txt(
            "What would you like to focus on first?",
            14,
            muted,
            Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 18.dp),
            center = true,
        )
        goals.forEachIndexed { i, goal ->
            val on = i == focus && (changed || p.aim in aims)
            val tone = listOf(readable(gold), readable(mint), waterBlue)[i]
            val shape = RoundedCornerShape(18.dp)
            Row(
                Modifier.fillMaxWidth()
                    .clip(shape)
                    .background(if (on) softAccent else panelFill)
                    .then(if (on) Modifier.border(1.4.dp, hue.copy(.8f), shape) else Modifier)
                    .semantics { selected = on }
                    .clickable(role = Role.RadioButton) {
                        focus = i
                        changed = true
                    }
                    .heightIn(min = 60.dp)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Glyph(
                    listOf(
                        Icons.Rounded.Restaurant,
                        Icons.Rounded.FitnessCenter,
                        Icons.Rounded.WaterDrop,
                    )[i],
                    tone,
                    34,
                )
                Txt(goal, 15, ink, semi, Modifier.weight(1f))
                Icon(
                    if (on) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    null,
                    Modifier.size(23.dp),
                    tint = if (on) hue else muted,
                )
            }
            Spacer(Modifier.height(10.dp))
        }
        Column(
            Modifier.fillMaxWidth()
                .background(panelFill, RoundedCornerShape(22.dp))
                .padding(horizontal = 14.dp, vertical = 4.dp)
        ) {
            Row(Modifier.heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                Txt("Food suggestions", 14, ink, semi, Modifier.weight(1f))
                MenuChip(region, cuisines, "Cuisine") { region = it }
            }
            Rule()
            Row(Modifier.heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                Txt("Units", 14, ink, semi, Modifier.weight(1f))
                MenuChip(units, systems, "Units") { units = it }
            }
        }
        Spacer(Modifier.height(22.dp))
        Action(
            if (welcome) "Continue" else "Save preferences",
            Icons.AutoMirrored.Rounded.ArrowForward,
            Modifier.fillMaxWidth(),
        ) {
            val us = units == systems[1]
            val selected = if (changed) aims[focus] else p.aim
            val protein = changed && focus == 1
            b.configure(
                p.copy(
                    cuisine = region,
                    personalized = true,
                    aim = selected,
                    tiles =
                        if (protein) (listOf(Metric.Protein) + p.tiles).distinct().take(3)
                        else p.tiles,
                    hydration = p.hydration || (changed && focus == 2),
                    challenge =
                        if (!changed) p.challenge
                        else if (focus == 2) "Water goal" else "Meal days",
                    pounds = if (units == "Custom") p.pounds else us,
                    ounces = if (units == "Custom") p.ounces else us,
                )
            )
            b.done()
        }
        Txt(
            "You can change this anytime in Settings.",
            12,
            muted,
            Modifier.fillMaxWidth().padding(top = 12.dp),
            center = true,
        )
    }
}

@Composable
private fun MealField(
    title: String,
    value: String,
    modifier: Modifier = Modifier,
    suffix: String = "",
    number: Boolean = true,
    update: (String) -> Unit,
) {
    val interaction = remember {
        androidx.compose.foundation.interaction.MutableInteractionSource()
    }
    val active by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(18.dp)
    val warn = number && value.isNotBlank() && value.validAmount() == null
    val border =
        when {
            warn -> readable(rose)
            active -> accent
            else -> Color.Transparent
        }
    BasicTextField(
        value,
        { update(it.take(if (number) 12 else 180)) },
        modifier
            .background(panelFill, shape)
            .border(1.dp, border, shape)
            .testTag("input$title")
            .semantics { contentDescription = title },
        interactionSource = interaction,
        textStyle = TextStyle(color = ink, fontFamily = inter, fontSize = 18.sp, fontWeight = semi),
        keyboardOptions =
            KeyboardOptions(
                keyboardType = if (number) KeyboardType.Decimal else KeyboardType.Text,
                imeAction =
                    if (number) androidx.compose.ui.text.input.ImeAction.Done
                    else androidx.compose.ui.text.input.ImeAction.Next,
            ),
        cursorBrush = SolidColor(accent),
        singleLine = true,
        decorationBox = { field ->
            Column(Modifier.padding(14.dp)) {
                Txt(title, 13, if (active || warn) border else muted, fit = true)
                Spacer(Modifier.height(5.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        if (value.isEmpty())
                            Txt(
                                if (number) "—" else "e.g. Masala dosa",
                                17,
                                muted.copy(.76f),
                                fit = true,
                            )
                        field()
                    }
                    if (suffix.isNotBlank()) Txt(" $suffix", 13, muted)
                }
            }
        },
    )
}

@Composable
internal fun SimpleMeal(
    name: String,
    group: String,
    scale: String,
    values: List<String>,
    total: Double,
    valid: Boolean,
    warning: List<String>,
    updateName: (String) -> Unit,
    updateGroup: (String) -> Unit,
    updateScale: (String) -> Unit,
    updateValue: (Int, String) -> Unit,
    commit: (Boolean) -> Unit,
) {
    val b = journal
    val p = b.profile
    var expanded by rememberSaveable { mutableStateOf(false) }
    var keep by rememberSaveable { mutableStateOf(false) }
    BackHandler { b.done() }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 17.dp)) {
        MealTitle("Add a meal", group, updateGroup)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            b.route?.entry?.takeIf { it.photo.isNotEmpty() }?.let { Thumbnail(it, 150) }
            MealField(
                "Food name",
                name,
                Modifier.fillMaxWidth(),
                number = false,
                update = updateName,
            )
            Row(
                Modifier.fillMaxWidth()
                    .background(panelFill, RoundedCornerShape(18.dp))
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Txt("Servings", 13, muted)
                    val unit = if (name.contains("dosa", true)) "dosa" else "serving"
                    Txt(
                        "${scale.amount().pretty()} " +
                            unit +
                            (if (scale.amount() == 1.0) "" else "s"),
                        14,
                        ink,
                        semi,
                        fit = true,
                    )
                }
                Orb(Icons.Rounded.Remove, "Fewer servings", 40, tint = ink) {
                    updateScale((scale.amount() - .5).coerceAtLeast(.5).pretty())
                }
                BasicTextField(
                    scale,
                    { updateScale(it.take(8)) },
                    Modifier.width(65.dp).testTag("servings").semantics {
                        contentDescription = "Servings"
                    },
                    textStyle =
                        TextStyle(
                            fontSize = 17.sp,
                            color = ink,
                            fontFamily = inter,
                            fontWeight = semi,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        ),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    cursorBrush = SolidColor(accent),
                )
                Orb(Icons.Rounded.Add, "More servings", 40) {
                    updateScale((scale.amount() + .5).pretty())
                }
            }
            MealField(
                if (p.joules) "Energy per serving" else "Calories per serving",
                values[0],
                Modifier.fillMaxWidth(),
                p.unit(Metric.Energy),
            ) {
                updateValue(0, it)
            }
            Row(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(panelFill)
                    .clickable { expanded = !expanded }
                    .heightIn(min = 58.dp)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Rounded.PieChart, null, Modifier.size(20.dp), tint = accent)
                Txt("Macros", 15, ink, semi)
                Txt("· Optional", 13, muted, Modifier.weight(1f))
                Icon(
                    if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    null,
                    tint = ink,
                )
            }
            if (expanded)
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    macros.forEach { m ->
                        MealField(m.title, values[m.ordinal], Modifier.weight(1f), "g") {
                            updateValue(m.ordinal, it)
                        }
                    }
                }
            Row(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(panelFill)
                    .clickable { keep = !keep }
                    .heightIn(min = 58.dp)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Rounded.BookmarkBorder, null, Modifier.size(21.dp), tint = accent)
                Txt("Save for next time", 15, ink, semi, Modifier.weight(1f))
                Switch(
                    keep,
                    { keep = it },
                    Modifier.testTag("saveFavorite"),
                    colors =
                        SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = swatches[p.accent],
                        ),
                )
            }
            Row(
                Modifier.fillMaxWidth()
                    .clickable { b.open(Panel.EditMeal, b.route?.entry, "form") }
                    .heightIn(min = 46.dp)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Tune, null, Modifier.size(19.dp), tint = accent)
                Txt(
                    "More nutrients, notes & portions",
                    14,
                    accent,
                    semi,
                    Modifier.weight(1f).padding(horizontal = 10.dp),
                )
                Icon(Icons.Rounded.ChevronRight, null, Modifier.size(18.dp), tint = accent)
            }
            if (warning.isNotEmpty()) Hint("Matches your watch list · ${warning.joinToString()}")
            if (!valid && name.isNotBlank() && values[0].isNotBlank())
                Hint("Check servings, calories and optional macros.")
        }
        Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Txt("Meal total", 16, ink, semi)
                Hint("$group · " + if (b.date == b.today) "Today" else b.date.format(shortDate))
            }
            Txt(
                p.show(Metric.Energy, total),
                30,
                ink,
                bold,
                Modifier.widthIn(max = 138.dp),
                fit = true,
            )
            Hint(" " + p.unit(Metric.Energy))
        }
        Action(
            "Add to diary",
            Icons.Rounded.Check,
            Modifier.fillMaxWidth().padding(bottom = 14.dp).testTag("saveMeal"),
            enabled = valid,
        ) {
            commit(keep)
        }
    }
}
