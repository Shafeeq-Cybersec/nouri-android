package app.nouri

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import java.time.format.DateTimeFormatter
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private enum class WaterSheet { Custom, Goal, Edit }

@Composable
internal fun WaterTracker() {
    val b = journal
    val p = b.profile
    val goal = p.goal(Metric.Water)
    val date = b.date
    val recent = b.notice
    val rows = b.dayRows.filter { it.kind == Kind.Water }
        .sortedByDescending { it.id == recent?.drinkId }
    val total = rows.sumOf { it.amount }
    val tiny = windowDp.height < 800.dp || windowDp.width < 370.dp
    val side = minOf(windowDp.width * .575f, windowDp.height * .26f, 224.dp).coerceAtLeast(148.dp)
    val presets = if (p.ounces) listOf(4, 8, 16) else listOf(150, 250, 500)
    var serving by rememberSaveable(p.ounces) { mutableIntStateOf(presets[1]) }
    var sheet by rememberSaveable(date) { mutableStateOf<WaterSheet?>(null) }
    var editing by rememberSaveable(date) { mutableStateOf<String?>(null) }
    val history = rememberLazyListState()
    LaunchedEffect(recent) {
        if (recent?.waterDay == date && history.firstVisibleItemIndex > 0) history.scrollToItem(0)
    }
    BackHandler { b.done() }
    val colors = if (dark) listOf(Color(0xFF181427), Color(0xFF101725), Color(0xFF0E101B), Color(0xFF09090F))
        else listOf(Color(0xFFF2F0FF), Color(0xFFE7F5FF), base)
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(colors))
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical))) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = if (tiny) 4.dp else 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                TrackerControl(R.drawable.today_chevron_left, "Back to diary") { b.done() }
                Txt(copyText(R.string.n_water), if (tiny) 20 else 23, ink, bold, Modifier.weight(1f), center = true, fit = true)
                TrackerControl(R.drawable.today_sliders_horizontal, "Edit daily goal") { sheet = WaterSheet.Goal }
            }
            LazyColumn(Modifier.fillMaxWidth().weight(1f).testTag("waterHistory"), state = history,
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                item {
                    val day = if (date == b.today) copyText(R.string.n_today) + ", " +
                        date.format(DateTimeFormatter.ofPattern("MMM d", appLocale)) else date.format(shortDate)
                    Txt(day, if (tiny) 13 else 15, muted, FontWeight.Medium, center = true)
                    Spacer(Modifier.height(if (tiny) 10.dp else 14.dp))
                    WaterGauge(total, goal, side)
                    Spacer(Modifier.height(if (tiny) 6.dp else 10.dp))
                    Txt(if (goal > 0) p.waterRemaining(total, goal) else "Set a daily goal",
                        if (tiny) 17 else 20, waterBlue, semi, Modifier.testTag("waterRemaining").then(
                            if (goal > 0) Modifier else Modifier.clickable { sheet = WaterSheet.Goal }.padding(6.dp)
                        ), center = true)
                    Spacer(Modifier.height(if (tiny) 16.dp else 26.dp))
                    val large = stackedDashboard
                    FlowRow(Modifier.fillMaxWidth(), maxItemsInEachRow = if (large) 2 else 4,
                        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        (presets + 0).forEach { ml ->
                            val selected = ml == serving
                            val shape = RoundedCornerShape(14.dp)
                            val bg = if (selected) waterBlue.copy(.14f) else if (dark) Color(0xFF1C1E29) else tile
                            val title = if (ml == 0) "Custom" else "$ml ${p.unit(Metric.Water)}"
                            Box(Modifier.weight(1f).testTag("serving$ml").clip(shape).background(bg)
                                .then(if (selected) Modifier.border(1.25.dp, waterBlue, shape) else Modifier)
                                .semantics { this.selected = selected }
                                .clickable(role = Role.Button) {
                                    if (ml == 0) sheet = WaterSheet.Custom else serving = ml
                                }.heightIn(min = 44.dp).padding(horizontal = 3.dp),
                                contentAlignment = Alignment.Center) {
                                Txt(title, if (tiny && !large) 12 else 14, if (selected) waterBlue else ink,
                                    semi, center = true, fit = true)
                            }
                        }
                    }
                    Spacer(Modifier.height(if (tiny) 12.dp else 15.dp))
                    WaterAction("Add $serving ${p.unit(Metric.Water)}", "addWater") {
                        b.changeWater(serving / p.factor(Metric.Water))
                    }
                    Spacer(Modifier.height(if (tiny) 19.dp else 28.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Txt(if (date == b.today) "Today’s log" else "Water log", if (tiny) 17 else 20, ink, bold,
                            Modifier.weight(1f), fit = true)
                        Txt(if (rows.size == 1) "1 drink" else "${rows.size} drinks", 14, muted)
                    }
                    Spacer(Modifier.height(8.dp))
                    if (rows.isEmpty()) Hint("Your drinks will appear here.")
                }
                items(rows, key = { it.id }) { row ->
                    Row(Modifier.fillMaxWidth().testTag("waterEntry").clickable(
                        role = Role.Button, onClickLabel = "Edit or remove drink"
                    ) { editing = row.id; sheet = WaterSheet.Edit }
                        .heightIn(min = if (tiny) 51.dp else 57.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(38.dp).background(if (dark) Color(0xFF132337) else Color(0xFFD9EEFF),
                            RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                            Icon(painterResource(if (row.amount >= 400) R.drawable.today_milk else R.drawable.today_glass_water),
                                null, Modifier.size(20.dp), tint = waterBlue)
                        }
                        Spacer(Modifier.width(12.dp))
                        val justAdded = date == b.today && System.currentTimeMillis() - row.started in 0L..59999L &&
                            row.id == recent?.drinkId
                        Txt(if (justAdded) "Just now" else row.time(), 15, if (justAdded) waterBlue else muted,
                            FontWeight.Medium, Modifier.weight(1f), fit = true)
                        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                            Txt(p.waterServing(row.amount), if (tiny) 14 else 16, ink, bold, fit = true)
                        }
                        Spacer(Modifier.width(9.dp))
                        Icon(Icons.Rounded.MoreHoriz, null, Modifier.size(20.dp), tint = muted)
                    }
                    if (row.id != rows.lastOrNull()?.id)
                        HorizontalDivider(Modifier.padding(start = 50.dp), color = ink.copy(.11f))
                }
            }
            if (b.showWaterNotice) WaterNotice() else NoticePill()
        }
    }
    sheet?.let { mode ->
        val row = if (mode == WaterSheet.Edit) rows.find { it.id == editing } else null
        if (mode != WaterSheet.Edit || row != null)
            WaterAmountSheet(mode, row, total) { sheet = null; editing = null }
    }
}

@Composable
private fun TrackerControl(drawable: Int, description: String, click: () -> Unit) {
    Box(Modifier.size(48.dp).padding(2.dp).clip(CircleShape)
        .background(if (dark) Color(0xFF282535) else tile)
        .clickable(role = Role.Button, onClick = click), contentAlignment = Alignment.Center) {
        Icon(painterResource(drawable), description, Modifier.size(22.dp), tint = ink)
    }
}

@Composable
private fun WaterAction(text: String, tag: String, enabled: Boolean = true, click: () -> Unit) {
    Box(Modifier.fillMaxWidth().testTag(tag).clip(CircleShape)
        .background(if (enabled) waterAction else SolidColor(muted.copy(.4f)))
        .clickable(role = Role.Button, enabled = enabled, onClick = click)
        .heightIn(min = 54.dp).padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center) {
        Txt(text, 17, if (enabled) Color(0xFF081F38) else muted, semi, center = true, fit = true)
    }
}

@Composable
private fun WaterGauge(total: Double, goal: Double, side: Dp) {
    val p = journal.profile
    val fraction = goalFraction(total, goal)
    val fill by animateFloatAsState(fraction, if (p.reducedMotion) snap() else tween(420), label = "Water level")
    val level = if (goal > 0) "of ${p.waterTotal(goal)}" else "logged"
    val current = p.waterTotal(total)
    Box(Modifier.size(side + 16.dp).testTag("waterGauge").semantics(mergeDescendants = true) {
        if (goal > 0) progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
    }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(side)) {
            val d = size.width
            val unit = d / 224f
            val surface = d * (1 - fill)
            val disc = Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset.Zero, size)) }
            clipPath(disc) {
                drawRect(Brush.verticalGradient(listOf(Color(0xFF16263B), Color(0xFF0D1829))))
                if (fill > 0f) {
                    fun wave(offset: Float, depth: Float, phase: Double, top: Color, bottom: Color) {
                        val path = Path().apply {
                            moveTo(0f, d)
                            for (i in 0..48) {
                                val x = i / 48f
                                val y = if (fill >= 1f) 0f else surface +
                                    (offset + depth * sin(x * 2.1 * PI + phase).toFloat()) * unit
                                lineTo(d * x, y)
                            }
                            lineTo(d, d)
                            close()
                        }
                        drawPath(path, Brush.verticalGradient(listOf(top, bottom), surface.coerceAtMost(d - 1f), d))
                    }
                    wave(-4f, 7f, 3.45, Color(0xA85DC9FF), Color(0xA80C4077))
                    wave(3f, 8f, -.54, Color(0xFF48B9FF), Color(0xFF0755AD))
                    wave(10f, 8f, -.33, Color(0xE8167ED8), Color(0xE8103B82))
                    for ((x, y, radius) in bubbles) if (y * unit > surface + 10 * unit) {
                        val pos = Offset(x * unit, y * unit)
                        drawCircle(Color(0x2E96ECFF), radius * unit, pos)
                        drawCircle(Color(0x82DAF8FF), radius * unit, pos, style = Stroke(unit * .8f))
                    }
                }
            }
            drawCircle(Color(0x3D9DCFFF), d/2 - .7f * unit, style = Stroke(1.4f * unit))
            val rail = d / 2 + 6.dp.toPx()
            val style = Stroke(3.dp.toPx(), cap = StrokeCap.Round)
            drawCircle(Color(0xFF293A53), rail, style = style)
            if (goal > 0) {
                val angle = fill * 2 * PI - PI / 2
                if (fill > 0) drawArc(Brush.horizontalGradient(listOf(Color(0xFF6E9CFF), Color(0xFF7CE7FF))),
                    -90f, fill * 360, false, center - Offset(rail, rail), Size(rail * 2, rail * 2), style = style)
                drawCircle(Color(0xFFAEECFF), 4.dp.toPx(), center + Offset(cos(angle).toFloat(), sin(angle).toFloat()) * rail)
            }
        }
        val icon = Modifier.offset(y = -side * .36f).size(side * .11f)
        if (fraction >= 1f) Icon(Icons.Rounded.CheckCircleOutline, null, icon, tint = Color.White)
        else Icon(painterResource(R.drawable.today_droplet), null, icon,
            tint = if (fill > .72f) Color.White else Color(0xFF84D7FF))
        val scaled = LocalDensity.current.fontScale > 1.15f
        Column(Modifier.width(side * .82f).offset(y = side * .108f), horizontalAlignment = Alignment.CenterHorizontally) {
            Txt(current, if (scaled) 35 else 43, Color.White, bold, Modifier.heightIn(max = side * .29f), center = true, fit = true)
            Txt(level, if (scaled) 13 else 16, Color(0xFFDFF4FF), FontWeight.Medium, Modifier.heightIn(max = side * .132f),
                center = true, fit = true)
        }
    }
}

private val bubbles = listOf(
    Triple(26f, 142f, 2f), Triple(43f, 167f, 3f), Triple(36f, 151f, 1.2f),
    Triple(58f, 187f, 1.5f), Triple(77f, 168f, 1.5f), Triple(84f, 205f, 3.5f),
    Triple(184f, 167f, 1.5f), Triple(193f, 137f, 2.5f), Triple(171f, 187f, 2.5f),
    Triple(146f, 206f, 1.5f), Triple(205f, 114f, 1.5f)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WaterAmountSheet(mode: WaterSheet, row: Entry?, total: Double, close: () -> Unit) {
    val b = journal
    val p = b.profile
    val m = Metric.Water
    val goal = p.goal(m)
    val isGoal = mode == WaterSheet.Goal
    val factor = p.factor(m)
    val step = when {
        p.ounces -> if (isGoal) 8.0 else 1.0
        isGoal -> 250.0
        else -> 50.0
    }
    val initial = when {
        isGoal -> goal
        row != null -> row.amount
        p.ounces -> 12.0 / factor
        else -> 350.0
    }
    val start = p.show(m, initial)
    var input by rememberSaveable { mutableStateOf(start) }
    var typing by rememberSaveable { mutableStateOf(false) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    val entered = input.validAmount()
    val ml = if (input == start) initial else (entered ?: 0.0) / factor
    val after = if (isGoal) total else total - (row?.amount ?: 0.0) + ml
    val target = if (isGoal) ml else goal
    val title = when (mode) {
        WaterSheet.Custom -> "Custom amount"
        WaterSheet.Goal -> "Daily goal"
        WaterSheet.Edit -> "Edit drink"
    }
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = if (dark) Color(0xFF161A29) else tile, contentColor = ink,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        scrimColor = Color(0xAD04050B), dragHandle = null) {
        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp).padding(top = 10.dp, bottom = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(44.dp, 4.dp).background(muted.copy(.45f), CircleShape))
            Spacer(Modifier.height(11.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Txt(title, 22, ink, bold, Modifier.weight(1f), fit = true)
                Orb(Icons.Rounded.Close, "Close", tint = ink, onTap = close)
            }
            Spacer(Modifier.height(22.dp))
            if (typing) {
                Field("Amount (${p.unit(m)})", input, true, Modifier.testTag("waterInput")) { input = it }
            } else {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    val value = entered ?: 0.0
                    val minimum = if (isGoal) 0.0 else minOf(value, step)
                    IconButton({ input = (value - step).coerceAtLeast(minimum).pretty() },
                        Modifier.size(52.dp).background(ink.copy(.08f), CircleShape).testTag("waterLess"),
                        enabled = value > minimum) {
                        Icon(Icons.Rounded.Remove, "Decrease amount", tint = if (value > minimum) ink else muted.copy(alpha = .5f))
                    }
                    Txt(if (isGoal) p.waterTotal(ml) else p.waterServing(ml), 43, ink, bold,
                        Modifier.weight(1f).clickable(role = Role.Button, onClickLabel = "Type amount") { typing = true }
                            .testTag("typeWater").padding(horizontal = 5.dp, vertical = 4.dp),
                        center = true, fit = true)
                    IconButton({ input = (value + step).pretty() },
                        Modifier.size(52.dp).background(ink.copy(.08f), CircleShape).testTag("waterMore"),
                        enabled = value + step <= 999999.0) {
                        Icon(Icons.Rounded.Add, "Increase amount", tint = if (value + step <= 999999.0) ink else muted)
                    }
                }
                Txt("In ${step.pretty()} ${p.unit(m)} steps", 14, muted, center = true)
            }
            Spacer(Modifier.height(24.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Txt(when {
                    isGoal -> if (b.today == b.date) "Today" else b.date.format(shortDate)
                    row != null -> "After edit"
                    else -> "After this drink"
                }, 14, muted, modifier = Modifier.weight(1f), fit = true)
                val suffix = if (target > 0) " of ${p.waterTotal(target)}" else ""
                Box(Modifier.weight(1.3f), contentAlignment = Alignment.CenterEnd) {
                    Txt(p.waterTotal(after) + suffix, 15, waterBlue, semi, fit = true)
                }
            }
            Spacer(Modifier.height(10.dp))
            Meter(goalFraction(after, target), waterBlue, 8)
            Spacer(Modifier.height(28.dp))
            val action = when (mode) {
                WaterSheet.Custom -> "Add ${p.waterServing(ml)}"
                WaterSheet.Goal -> "Save goal"
                WaterSheet.Edit -> "Save changes"
            }
            WaterAction(action, "saveWaterAmount", entered != null && (isGoal || ml > 0.0)) {
                if (isGoal) b.configure(p.withWaterGoal(ml)) else b.changeWater(ml, row)
                close()
            }
            if (row != null) {
                if (confirm) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        Link("Cancel") { confirm = false }
                        Link("Confirm removal", readable(rose)) { b.changeWater(0.0, row); close() }
                    }
                } else Link("Remove drink", readable(rose)) { confirm = true }
            }
        }
    }
}
