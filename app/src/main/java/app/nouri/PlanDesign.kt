package app.nouri

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import kotlin.math.sin

private val seaSerif = FontFamily(Font(R.font.newsreader_italic))
internal val planBlue: Color @Composable get() = if (dark) Color(0xFF92D5FF) else Color(0xFF005FB8)
internal val planBase: Color @Composable get() = if (dark) Color(0xFF071322) else Color(0xFFF5F9FF)

@Composable
internal fun PlanCoast(welcome: Boolean, reduced: Boolean) {
    val night = dark
    val fill = planBase
    val enter = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!reduced) enter.animateTo(1f, tween(2500, easing = LinearOutSlowInEasing))
    }
    Box(Modifier.fillMaxSize().background(fill)) {
        Box(Modifier.fillMaxWidth().fillMaxHeight(if (welcome) .61f else .34f).clipToBounds()) {
            Image(
                painterResource(if (night) R.drawable.plan_night else R.drawable.plan_day),
                null, Modifier.fillMaxSize().graphicsLayer {
                    scaleX = 1f + .08f * (1 - enter.value)
                    scaleY = scaleX
                    alpha = if (welcome) 1f else if (night) .56f else .66f
                },
                alignment = if (welcome) Alignment.Center else Alignment.CenterEnd,
                contentScale = ContentScale.Crop,
            )
            if (night && welcome && !reduced) {
                Canvas(Modifier.fillMaxSize()) {
                    val t = enter.value
                    repeat(42) { i ->
                        val point = Offset(((i * 53) % 97) / 97f * size.width,
                            ((i * 23) % 43) / 65f * size.height)
                        val light = (sin(i * 4.0 + t * 10.0) + 1).toFloat() * .36f
                        drawCircle(Color.White.copy(light), if (i % 3 == 0) 2f else 1.2f, point)
                    }
                }
            }
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                0f to fill.copy(if (welcome) .03f else .18f),
                (if (welcome) .66f else .26f) to fill.copy(if (welcome) 0f else .57f),
                1f to fill,
            )))
        }
    }
}

@Composable
internal fun PlanWelcome(exitLabel: String, leave: () -> Unit, start: () -> Unit) {
    val fill = planBase
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.nouri_silhouette), null, Modifier.size(31.dp), tint = ink)
            Txt("Nouri", 24, ink, bold, Modifier.padding(start = 7.dp).weight(1f))
            Link(exitLabel, ink, leave)
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomStart) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .background(Brush.verticalGradient(0f to Color.Transparent, .32f to fill.copy(.95f), 1f to fill))
                .padding(start = 24.dp, end = 24.dp, top = 30.dp, bottom = 26.dp)) {
                Txt("Small habits.", 47, ink, bold, Modifier.fillMaxWidth(), fit = true)
                Text("Lasting change.", color = planBlue, fontFamily = seaSerif,
                    fontSize = 50.sp, lineHeight = 54.sp, letterSpacing = (-1.35).sp,
                    maxLines = 1, autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(24.sp, 50.sp, .5.sp))
                Spacer(Modifier.height(15.dp))
                Txt("Make a daily plan for meals, water and movement that fits your life.", 17,
                    if (dark) Color(0xFFC3D1E0) else muted, Modifier.fillMaxWidth())
            }
        }
        Box(Modifier.padding(horizontal = 24.dp)) { PlanButton("Get started", true, start) }
        Row(Modifier.fillMaxWidth().padding(vertical = 18.dp),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Lock, null, Modifier.size(14.dp), tint = muted)
            Txt("No account needed", 13, muted, Modifier.padding(start = 6.dp))
        }
    }
}

@Composable
internal fun PlanButton(label: String, enabled: Boolean, click: () -> Unit) {
    val colors = if (dark) listOf(Color(0xFFA7E1FF), Color(0xFF72BBFF))
        else listOf(Color(0xFF0872D6), Color(0xFF004EAD))
    val color = if (dark) Color(0xFF001D36) else Color.White
    Row(Modifier.testTag("planNext").fillMaxWidth().heightIn(min = 58.dp)
        .alpha(if (enabled) 1f else .42f)
        .clip(CircleShape).background(Brush.horizontalGradient(colors))
        .clickable(enabled = enabled, role = Role.Button, onClick = click)
        .padding(horizontal = 18.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically) {
        Txt(label, 17, color, semi, Modifier.weight(1f, fill = false), center = true)
        Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.size(21.dp), tint = color)
    }
}

@Composable
internal fun Question(title: String, subtitle: String) {
    Txt(title, if (uiScale) 28 else 33, ink, bold, Modifier.fillMaxWidth())
    Spacer(Modifier.height(9.dp))
    Txt(subtitle, 16, if (dark) Color(0xFFB8C8DB) else Color(0xFF47576B), Modifier.fillMaxWidth())
    Spacer(Modifier.height(25.dp))
}

@Composable
internal fun PlanOption(
    title: String, icon: ImageVector, selected: Boolean, subtitle: String = "",
    color: Color = planBlue, onPick: () -> Unit,
) {
    val duration = if (journal.profile.reducedMotion) 0 else 190
    val fill = if (dark) Color(0xFF122135) else Color.White
    val amount by animateFloatAsState(if (selected) 1f else 0f, tween(duration), label = "Choice")
    val border = lerp(ink.copy(.085f), planBlue, amount)
    val shape = RoundedCornerShape(21.dp)
    Row(Modifier.fillMaxWidth().clip(shape).background(lerp(fill, planBlue, amount * .13f))
        .border(if (selected) 1.5.dp else 1.dp, border, shape)
        .selectable(selected, role = Role.RadioButton, onClick = onPick)
        .heightIn(min = 64.dp).padding(horizontal = 15.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
        Box(Modifier.size(38.dp).background(color.copy(.13f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(21.dp), tint = color)
        }
        Column(Modifier.weight(1f)) {
            Txt(title, 16, ink, semi)
            if (subtitle.isNotBlank()) Txt(subtitle, 13, muted, Modifier.padding(top = 4.dp))
        }
        Box(Modifier.size(22.dp).background(planBlue.copy(amount), CircleShape)
            .border(1.4.dp, lerp(muted.copy(.55f), planBlue, amount), CircleShape),
            contentAlignment = Alignment.Center) {
            if (selected) Icon(Icons.Rounded.Check, null, Modifier.size(16.dp).scale(amount), tint = planBase)
        }
    }
    Spacer(Modifier.height(10.dp))
}

@Composable
internal fun PlanPanel(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
        .background(if (dark) Color(0xFF122135) else Color.White).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
}
