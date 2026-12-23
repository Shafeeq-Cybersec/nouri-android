package app.nouri

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun CoachReplyText(raw: String, history: Boolean = false) {
    if (raw.isBlank()) return
    val reply =
        if (raw.length < 3000) remember(raw) { formatCoachReply(raw) }
        else
            produceState<FormattedReply?>(null, raw) {
                    value = withContext(Dispatchers.Default) { formatCoachReply(raw) }
                }
                .value ?: return
    SelectionContainer {
        Column(Modifier.fillMaxWidth().testTag("formattedCoachReply").padding(vertical = 7.dp)) {
            reply.blocks.forEachIndexed { index, block ->
                val previous = reply.blocks.getOrNull(index - 1)
                val gap =
                    when {
                        previous == null -> 0
                        block is ReplyLine && block.style == ReplyStyle.Heading -> 19
                        previous is ReplyLine && previous.style == ReplyStyle.Heading -> 10
                        block is ReplyLine &&
                            block.marker.isNotEmpty() &&
                            previous is ReplyLine &&
                            previous.marker.isNotEmpty() -> 7
                        else -> 13
                    }
                if (gap > 0) Spacer(Modifier.height(gap.dp))
                when (block) {
                    is ReplyLine -> ReplyParagraph(block, history)
                    is ReplyGoals -> GoalPanel(block, history)
                    is ReplyDivider -> HorizontalDivider(color = ink.copy(.12f))
                    is ReplyTable -> ReplyGrid(block)
                }
            }
        }
    }
}

@Composable
private fun ReplyParagraph(line: ReplyLine, history: Boolean) {
    val isTitle = line.style == ReplyStyle.Heading
    val quote = line.style == ReplyStyle.Quote
    val code = line.style == ReplyStyle.Code
    val size =
        coachSize(
            when {
                isTitle -> if (history) 17 else 20
                code -> 14
                history -> 15
                else -> 16
            }
        )
    Row(Modifier.fillMaxWidth().padding(start = (line.depth - 1).coerceIn(0, 3) * 14.dp)) {
        if (line.marker.isNotEmpty()) {
            if (line.marker == "•")
                Box(
                    Modifier.padding(top = (size * .56f).dp, end = 11.dp, start = 3.dp)
                        .size(5.dp)
                        .background(accent, CircleShape)
                )
            else
                Text(
                    line.marker,
                    Modifier.padding(end = 8.dp),
                    color = accent,
                    fontSize = size.sp,
                    lineHeight = (size * 1.46f).sp,
                    fontFamily = inter,
                    fontWeight = semi,
                )
        }
        Text(
            line.body,
            modifier =
                Modifier.weight(1f)
                    .then(
                        when {
                            isTitle -> Modifier.semantics { heading() }
                            code || quote ->
                                Modifier.background(
                                        if (code) subtle else softAccent,
                                        RoundedCornerShape(14.dp),
                                    )
                                    .padding(12.dp)
                            else -> Modifier
                        }
                    ),
            color = ink,
            fontSize = size.sp,
            lineHeight = (size * if (isTitle) 1.22f else 1.48f).sp,
            letterSpacing = if (isTitle) (-.42).sp else (-.14).sp,
            fontFamily = if (code) FontFamily.Monospace else inter,
            fontWeight = if (isTitle) bold else FontWeight.Normal,
        )
    }
}

@Composable
private fun GoalPanel(group: ReplyGoals, history: Boolean) {
    val shape = RoundedCornerShape(22.dp)
    val panel = if (history) coachMix(tile, base, .56f) else tile
    Column(
        Modifier.fillMaxWidth()
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(coachMix(panel, accent, if (dark) .055f else .04f), panel, panel)
                )
            )
            .border(.8.dp, ink.copy(.085f), shape)
            .testTag("coachGoals")
            .padding(if (history) 13.dp else 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        group.rows.forEachIndexed { index, goal ->
            if (index == 0 && goal.metric == Metric.Energy) {
                GoalEnergy(goal)
                if (group.rows.size > 1) HorizontalDivider(color = ink.copy(.10f))
            } else GoalRow(goal)
        }
        group.note?.let {
            HorizontalDivider(color = ink.copy(.10f))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    Icons.Outlined.Info,
                    null,
                    Modifier.padding(top = 1.dp).size(16.dp),
                    tint = muted,
                )
                Text(
                    it.body,
                    fontFamily = inter,
                    fontSize = coachSize(13).sp,
                    lineHeight = coachSize(19).sp,
                    color = muted,
                )
            }
        }
    }
}

@Composable
private fun GoalEnergy(goal: ReplyGoal) {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(15.dp),
    ) {
        Box(Modifier.size(61.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(
                progress = { goal.fraction },
                modifier = Modifier.fillMaxSize().clearAndSetSemantics {},
                color = accent,
                trackColor = accent.copy(.15f),
                strokeWidth = 6.dp,
                strokeCap = StrokeCap.Round,
                gapSize = 0.dp,
            )
            Icon(painterResource(R.drawable.coach_flame), null, Modifier.size(26.dp), tint = accent)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Txt(goal.label, coachSize(14), muted, semi)
            GoalFigures(goal, true)
            if (goal.detail.isNotEmpty()) Txt(goal.detail, coachSize(14), accent, semi)
        }
    }
}

@Composable
private fun GoalFigures(goal: ReplyGoal, large: Boolean = false) {
    val valueSize = coachSize(if (large) 24 else 16)
    val unitSize = coachSize(if (large) 15 else 14)
    val text = buildAnnotatedString {
        append(goal.value)
        val start = length
        append(" / " + goal.goal)
        addStyle(
            SpanStyle(
                color = muted,
                fontSize = unitSize.sp,
                fontWeight = FontWeight.Medium,
                fontFamily = inter,
            ),
            start,
            length,
        )
    }
    Text(
        text,
        color = ink,
        fontSize = valueSize.sp,
        lineHeight = (valueSize * 1.2f).sp,
        textAlign = if (large) TextAlign.Start else TextAlign.End,
        fontWeight = if (large) bold else semi,
        fontFamily = numbers,
        letterSpacing = (-.2).sp,
    )
}

@Composable
private fun GoalRow(goal: ReplyGoal) {
    val color = goal.metric.hue()
    val scale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        val narrow =
            maxWidth < 246.dp ||
                scale > 1.38f ||
                goal.label.length + goal.value.length + goal.goal.length > 29
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            if (narrow) {
                Txt(goal.label, coachSize(15), color, semi)
                GoalFigures(goal)
            } else
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Txt(goal.label, coachSize(15), color, semi, Modifier.weight(1f))
                    GoalFigures(goal)
                }
            val detail = goal.detail
            val stacked = narrow || detail.length > 21
            val split = detail.isNotEmpty() && !stacked
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Keep all progress tracks on the same scale even when the remaining amounts differ
                // in length.
                Box(
                    Modifier.fillMaxWidth(if (split) .565f else 1f)
                        .padding(vertical = 5.dp)
                        .height(5.dp)
                        .testTag("goalTrack" + goal.metric.name)
                        .clip(CircleShape)
                        .background(color.copy(.16f))
                ) {
                    Box(
                        Modifier.fillMaxHeight()
                            .fillMaxWidth(goal.fraction)
                            .clip(CircleShape)
                            .background(color)
                    )
                }
                if (split)
                    Text(
                        detail,
                        Modifier.weight(1f),
                        color = muted,
                        fontSize = coachSize(13).sp,
                        lineHeight = coachSize(16).sp,
                        fontFamily = inter,
                        letterSpacing = (-.1).sp,
                        textAlign = TextAlign.End,
                    )
            }
            if (detail.isNotEmpty() && stacked) Txt(detail, coachSize(13), muted)
        }
    }
}

@Composable
private fun ReplyGrid(table: ReplyTable) {
    val count = table.rows.maxOf { it.size }.coerceAtLeast(1)
    BoxWithConstraints(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(subtle)) {
        val width = (maxWidth / count).coerceAtLeast(108.dp)
        Column(Modifier.horizontalScroll(rememberScrollState())) {
            table.rows.forEachIndexed { index, cells ->
                if (index > 0)
                    HorizontalDivider(Modifier.width(width * count), color = ink.copy(.10f))
                Row(Modifier.background(if (index == 0) softAccent else Color.Transparent)) {
                    cells.forEach { cell ->
                        Text(
                            cell,
                            Modifier.width(width).padding(10.dp),
                            color = if (index == 0) accent else ink,
                            fontSize = coachSize(14).sp,
                            lineHeight = coachSize(19).sp,
                            fontWeight = if (index == 0) semi else FontWeight.Normal,
                            fontFamily = inter,
                        )
                    }
                }
            }
        }
    }
}
