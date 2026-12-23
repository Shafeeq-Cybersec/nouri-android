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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp

internal val waterBlue: Color
    @Composable get() = if (dark) Color(0xFF75CCFF) else Color(0xFF0963A8)

internal val waterAction: Brush
    get() = Brush.horizontalGradient(listOf(Color(0xFF6CBAFF), Color(0xFF91DDFF)))

internal val Journal.showWaterNotice: Boolean
    get() = notice?.waterDay == date && busy.isBlank()

@Composable
internal fun WaterNotice() {
    val b = journal
    val notice = b.notice ?: return
    val shape = RoundedCornerShape(20.dp)
    Row(
        Modifier.fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 5.dp)
            .clip(shape)
            .background(if (dark) Color(0xFF172C40) else Color(0xFFE1F2FF))
            .border(1.dp, waterBlue.copy(alpha = .34f), shape)
            .heightIn(min = 56.dp)
            .padding(horizontal = 14.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(26.dp).background(sky, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Check, null, Modifier.size(18.dp), tint = Color(0xFF082039))
        }
        Spacer(Modifier.width(10.dp))
        Txt(notice.text, 15, ink, semi, Modifier.weight(1f), fit = true)
        Link("Undo", waterBlue) {
            if (b.notice === notice) {
                b.notice = null
                notice.undo?.invoke()
            }
        }
    }
}

@Composable
internal fun DailyTrackers(rows: List<Entry>) {
    val p = journal.profile
    if (stackedDashboard || windowDp.width < 340.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (p.hydration)
                TrackerCard(Metric.Water, rows.value(Metric.Water), Modifier.fillMaxWidth())
            TrackerCard(Metric.Steps, rows.value(Metric.Steps), Modifier.fillMaxWidth())
        }
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (p.hydration)
                TrackerCard(Metric.Water, rows.value(Metric.Water), Modifier.weight(1f))
            TrackerCard(Metric.Steps, rows.value(Metric.Steps), Modifier.weight(1f))
        }
    }
}

@Composable
private fun TrackerCard(metric: Metric, total: Double, modifier: Modifier) {
    val b = journal
    val p = b.profile
    val isWater = metric == Metric.Water
    val goal = p.goal(metric)
    val progress = goalFraction(total, goal)
    val liters = isWater && !p.ounces && goal >= 1000
    fun amount(n: Double) = if (isWater) p.waterQuantity(n, liters) else p.show(metric, n)
    val target = if (goal > 0) "/ ${amount(goal)}" else ""
    val unit = if (!isWater) "" else if (liters) " L" else " ${p.unit(metric)}"
    val tint = if (isWater) waterBlue else readable(gold)
    val scaled = uiScale
    val name = if (isWater) copyText(R.string.n_water) else "Steps"
    val glass = p.quickGlass()
    val shape = RoundedCornerShape(19.dp)
    val remaining =
        if (isWater) p.waterRemaining(total, goal)
        else if (goal <= 0) "No goal"
        else if (total >= goal) "Goal reached" else "${amount(goal - total)} left"
    Column(
        modifier
            .clip(shape)
            .background(lerp(panelFill, tint, .09f))
            .testTag("tracker" + metric.name)
            .padding(horizontal = 11.dp)
            .padding(top = 4.dp, bottom = 14.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f)
                    .testTag("view" + metric.name)
                    .clickable(role = Role.Button) {
                        if (isWater) b.open(Panel.Water)
                        else b.open(Panel.History, text = Kind.Steps.name)
                    }
                    .heightIn(min = 44.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painterResource(
                        if (isWater) R.drawable.today_droplet else R.drawable.today_footprints
                    ),
                    null,
                    Modifier.size(16.dp),
                    tint = tint,
                )
                Spacer(Modifier.width(4.dp))
                Txt(name, if (scaled) 12 else 14, tint, semi, Modifier.weight(1f), fit = true)
            }
            Box(
                Modifier.widthIn(min = 48.dp, max = if (isWater) 67.dp else 56.dp)
                    .heightIn(min = 44.dp)
                    .testTag(if (isWater) "waterPlus" else "stepsPlus")
                    .combinedClickable(
                        role = Role.Button,
                        onClickLabel = "Log $name",
                        onClick = {
                            if (isWater) b.changeWater(glass)
                            else
                                b.save(Entry(Kind.Steps, b.date, amount = 500.0), "500 steps added")
                        },
                        onLongClickLabel = "Enter amount",
                        onLongClick = {
                            b.open(
                                Panel.Number,
                                Entry(if (isWater) Kind.Water else Kind.Steps, b.date),
                            )
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Txt(
                    if (isWater) "+" + p.waterServing(glass) else "+500",
                    if (scaled) 10 else 12,
                    tint,
                    bold,
                    Modifier.background(tint.copy(.15f), CircleShape)
                        .padding(horizontal = 7.dp, vertical = 7.dp),
                    fit = true,
                )
            }
        }
        Column(
            Modifier.fillMaxWidth()
                .clickable {
                    if (isWater) b.open(Panel.Water)
                    else b.open(Panel.History, text = Kind.Steps.name)
                }
                .semantics { stateDescription = remaining }
        ) {
            Row(Modifier.heightIn(min = 30.dp), verticalAlignment = Alignment.CenterVertically) {
                Txt(
                    amount(total),
                    if (scaled) 16 else 21,
                    ink,
                    bold,
                    Modifier.weight(1f, false),
                    fit = true,
                )
                Spacer(Modifier.width(4.dp))
                Txt(target + unit, if (scaled) 10 else 12, muted, fit = true)
            }
            Spacer(Modifier.height(9.dp))
            Meter(progress, tint, 5)
        }
    }
}
