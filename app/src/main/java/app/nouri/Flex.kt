package app.nouri

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.unit.*
import java.time.LocalDate
import kotlin.math.*

private val milestones = listOf(7, 14, 30, 100, 365)

fun Profile.flexCount(day: LocalDate) = weekOf(day).count { it in flexDays }

fun Profile.toggleBreak(day: LocalDate, today: LocalDate): Profile {
    require(day <= today)
    if (day in flexDays) return copy(flexDays = flexDays - day)
    require(flexCount(day) < 3)
    return copy(flexDays = flexDays + day)
}

@Composable
fun DayActions() {
    val b = journal
    val flex = b.date in b.profile.flexDays
    val options =
        listOf(
            Triple("Patterns", Icons.Rounded.Insights, Panel.Patterns),
            Triple(if (flex) "On break" else "Flex day", Icons.Rounded.Spa, Panel.Breaks),
            Triple("Share", Icons.Rounded.IosShare, Panel.DayCard),
        )
    val stack = LocalDensity.current.fontScale > 1.2f || windowDp.width < 340.dp
    FlowRow(
        Modifier.fillMaxWidth(),
        maxItemsInEachRow = if (stack) 1 else 3,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        options.forEachIndexed { index, (label, icon, panel) ->
            val color = listOf(accent, readable(mint), readable(sky))[index]
            val active = flex && index == 1
            val shape = RoundedCornerShape(19.dp)
            Row(
                Modifier.weight(1f)
                    .widthIn(min = if (LocalDensity.current.fontScale > 1.2f) 143.dp else 93.dp)
                    .heightIn(min = 46.dp)
                    .clip(shape)
                    .background(
                        Brush.linearGradient(
                            listOf(lerp(tile, color, if (active) .24f else .09f), tile)
                        )
                    )
                    .border(.8.dp, color.copy(alpha = if (active) .68f else .18f), shape)
                    .clickable { b.open(panel) }
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            ) {
                Icon(icon, null, Modifier.size(19.dp).halo(color, .2f), tint = color)
                Txt(label, 14, ink, semi, Modifier.weight(1f, fill = false), center = true)
            }
        }
    }
}

@Composable
fun FlexOptions() {
    val b = journal
    val p = b.profile
    var chosen by rememberSaveable { mutableStateOf(b.date.toString()) }
    val day = LocalDate.parse(chosen)
    val count = p.flexCount(day)
    val on = day in p.flexDays
    SheetTop("Flex days")
    Glass(Modifier.fillMaxWidth(), tint = readable(mint)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(13.dp),
        ) {
            Glyph(Icons.Rounded.Spa, readable(mint), 54)
            Column(Modifier.weight(1f)) {
                Txt("$count of 3 used", 24, ink, bold)
                Txt(
                    "${p.weekOf(day).first().format(shortDate)} – ${p.weekOf(day).last().format(shortDate)}",
                    14,
                    muted,
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            p.weekOf(day).forEach { d ->
                val selected = day == d
                val marked = d in p.flexDays
                val color = if (marked) readable(mint) else accent
                Column(
                    Modifier.weight(1f)
                        .clip(CircleShape)
                        .background(color.copy(alpha = if (selected) .24f else .065f))
                        .border(
                            if (selected) 1.dp else .5.dp,
                            if (selected) color else Color.Transparent,
                            CircleShape,
                        )
                        .clickable(enabled = d <= b.today) { chosen = d.toString() }
                        .padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Txt(
                        d.dayOfMonth.toString(),
                        14,
                        if (d > b.today) muted else ink,
                        semi,
                        fit = true,
                    )
                    Spacer(Modifier.height(5.dp))
                    if (marked)
                        Icon(Icons.Rounded.Spa, "Flex day $d", Modifier.size(14.dp), tint = color)
                    else
                        Box(Modifier.size(14.dp), contentAlignment = Alignment.Center) {
                            Box(Modifier.size(5.dp).background(muted, CircleShape))
                        }
                }
            }
        }
    }
    Txt(day.format(shortDate), 19, ink, semi)
    Hint(
        "Take a break from calorie targets on Home. An empty flex day protects your streak without adding a logged day. Anything you record still counts toward your totals."
    )
    if (!on && count >= 3) Hint("This week already has three flex days. Choose one to undo it.")
    Action(
        if (on) "Resume goals" else "Use flex day",
        Icons.Rounded.Spa,
        Modifier.fillMaxWidth(),
        enabled = on || count < 3,
    ) {
        b.configure(p.toggleBreak(day, b.today))
        b.date = day
        b.done()
        b.message(if (on) "Goals resumed" else "Flex day saved") {
            b.configure(b.profile.copy(flexDays = p.flexDays))
        }
    }
    Link("See my streak") { b.open(Panel.Review) }
}

@Composable
fun StreakPanel() {
    val b = journal
    val count = b.streak
    val next = milestones.firstOrNull { it > count } ?: (count / 100 + 1) * 100
    val color = readable(gold)
    val reached = milestones.lastOrNull { it <= count }
    val burst = ripplePhase(count.toDouble())
    Glass(Modifier.fillMaxWidth(), tint = color) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(Modifier.size(60.dp), contentAlignment = Alignment.Center) {
                Glyph(
                    if (reached == null) Icons.Rounded.LocalFireDepartment
                    else Icons.Rounded.EmojiEvents,
                    color,
                    47,
                )
                if (reached != null)
                    Canvas(Modifier.fillMaxSize()) {
                        val f = burst.value
                        repeat(14) { i ->
                            val a = (i * 2 * PI / 14).toFloat()
                            val point =
                                center + Offset(cos(a), sin(a)) * size.width * (.27f + f * .72f)
                            drawCircle(
                                color.copy(alpha = (1f - f).coerceIn(0f, 1f)),
                                (1 + i % 3).dp.toPx(),
                                point,
                            )
                        }
                    }
            }
            Column(Modifier.weight(1f)) {
                Txt("$count-day streak", 22, ink, bold)
                Txt(
                    if (reached != null) "$reached days reached" else "First milestone at 7 days",
                    14,
                    color,
                    semi,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Meter(count.toFloat() / next, color, 8)
        Spacer(Modifier.height(7.dp))
        Hint(
            "${next-count} more logged ${if(next-count==1)"day" else "days"} to reach $next. Meals, photos and workouts count."
        )
        Link("Manage flex days") { b.open(Panel.Breaks) }
    }
}
