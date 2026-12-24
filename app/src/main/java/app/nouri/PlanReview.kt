package app.nouri

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.*

internal fun validPlanEdit(profile: Profile, metric: Metric, raw: String): Boolean {
    if (raw.validAmount() == null) return false
    val value = profile.updatedGoal(metric, raw)
    return when (metric) {
        Metric.Energy -> value in 1600.0..4500.0
        Metric.Water -> value in 250.0..4000.0
        else -> value in 1.0..999.0
    }
}

@Composable
internal fun PlanReview(
    draft: SetupDraft, preview: Profile, edits: Map<Metric, String>, edit: (Metric, String) -> Unit,
) {
    val estimate = draft.estimate()
    var editing by rememberSaveable { mutableStateOf(false) }
    var details by rememberSaveable { mutableStateOf(false) }
    val p = draft.applyTo(journal.profile, edits.filter { (m, raw) -> validPlanEdit(preview, m, raw) }
        .mapValues { (m, raw) -> preview.updatedGoal(m, raw) })
    if (estimate != null) {
        Txt("Your plan is ready", 31, ink, bold, Modifier.fillMaxWidth(), center = true)
        Txt("${draft.goal?.label}  ·  Daily targets", 15, planBlue, semi,
            Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 16.dp), center = true)
        PlanPanel {
            NutritionDial(p)
            HorizontalDivider(color = ink.copy(.09f))
            PlanLine("Water", p.waterTotal(p.goal(Metric.Water)))
            if (p.targetWeight > 0) PlanLine("Goal weight", RulerScale(false, p.pounds).label(p.targetWeight))
            PlanLine("Weekly challenge", "${p.challenge} · ${p.targetDays}/7")
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Link(if (editing) "Hide targets" else "Edit targets", planBlue) { editing = !editing }
            Link(if (details) "Hide details" else "How it works", planBlue) { details = !details }
        }
        if (editing) {
            PlanPanel {
                Txt("Adjust individual targets", 16, ink, semi)
                Txt("Changing one value keeps the others as shown.", 13, muted)
                estimate.targets().keys.forEach { m ->
                    val original = (preview.goal(m) * preview.factor(m)).pretty()
                    val raw = edits[m] ?: original
                    Field("${if (m == Metric.Energy) "Energy" else m.title} (${p.unit(m)})", raw, true,
                        Modifier.testTag("planEdit${m.name}")) { edit(m, it) }
                    if (!validPlanEdit(preview, m, raw)) Txt(when (m) {
                        Metric.Energy -> if (p.joules) "Use 6,695–18,828 kJ." else "Use 1,600–4,500 kcal."
                        Metric.Water -> if (p.ounces) "Use 8.5–135 fl oz." else "Use 250–4,000 ml."
                        else -> "Use 1–999 g."
                    }, 13, readable(rose))
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        if (details) {
            PlanPanel {
                Txt("Starting estimates", 16, ink, semi)
                Txt("The 2023 DRI energy equation uses age, sex, height, weight and activity. Estimated maintenance is ${estimate.maintenanceKcal} kcal/day.", 14, muted)
                val change = if (draft.goal?.changesWeight == true) "Your pace adjusts that by ${draft.pace.adjustment} kcal before rounding. " else ""
                Txt(change + "Protein starts at ${if (draft.goal == PlanGoal.Muscle) 24 else 20}% of energy, capped near 2 g/kg. Fat starts at 30%. Carbs fill the rest.", 14, muted)
                Txt("Water starts at 6–8 glasses of 250 ml based on activity. Adjust to your needs. Edits replace estimates.", 14, muted)
            }
            Spacer(Modifier.height(12.dp))
        }
        Txt("These are estimates. Adjust them anytime in Daily goals.", 14, muted)
        Txt("Saving keeps your answers on this device and includes them in diary backups.", 13, muted, Modifier.padding(top = 8.dp))
    } else {
        Question("Make it yours", "Your food preferences and weekly challenge are ready. We’ll keep your current daily targets.")
        PlanPanel {
            PlanLine("Cuisine", draft.cuisine)
            PlanLine("Weight", p.unit(Metric.Weight))
            PlanLine("Water", p.unit(Metric.Water))
            PlanLine("Challenge", "${p.challenge} · ${p.targetDays}/7")
            if (draft.flags.isNotBlank()) Txt("Flagged foods · ${draft.flags}", 14, muted)
        }
        Spacer(Modifier.height(20.dp))
        Txt(if (p.configured) "You can edit your existing plan in Settings."
            else "The dashboard starts with example values. Set your own in Settings → Daily goals.", 15, muted)
    }
}

@Composable
private fun PlanLine(title: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Txt(title, 14, muted, Modifier.weight(1f))
        Txt(value, 15, ink, semi, Modifier.weight(1.2f, fill = false))
    }
}

@Composable
private fun NutritionDial(p: Profile) {
    val animation = remember { Animatable(if (p.reducedMotion) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!p.reducedMotion) animation.animateTo(1f, tween(1000, 130, FastOutSlowInEasing))
    }
    val colors = macros.map { it.hue() }
    val shares = macros.map { p.goal(it) * if (it == Metric.Fat) 9 else 4 }
    val energy = p.goal(Metric.Energy) * p.factor(Metric.Energy)
    val rail = ink.copy(.075f)
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(172.dp).padding(7.dp)) {
            val stroke = Stroke(12.dp.toPx(), cap = StrokeCap.Round)
            drawCircle(rail, style = stroke)
            var angle = -90f
            shares.forEachIndexed { i, share ->
                val part = (share / shares.sum() * 360).toFloat()
                val arc = (part - 13f).coerceAtLeast(.01f)
                drawArc(colors[i], angle + 6.5f, arc * animation.value, false, style = stroke)
                angle += part
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Rounded.LocalFireDepartment, null, Modifier.size(21.dp), tint = planBlue)
            Txt((animation.value * energy).grouped(), 33, ink, bold, Modifier.width(120.dp), center = true, fit = true)
            Txt(p.unit(Metric.Energy), 14, muted, semi)
        }
    }
    Row(Modifier.fillMaxWidth()) {
        macros.forEachIndexed { i, m ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Txt("${p.goal(m).pretty()} g", 19, ink, bold, Modifier.fillMaxWidth(), center = true, fit = true)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(7.dp).background(colors[i], CircleShape))
                    Txt(m.title, 13, muted, Modifier.padding(start = 5.dp), fit = true)
                }
            }
        }
    }
}
