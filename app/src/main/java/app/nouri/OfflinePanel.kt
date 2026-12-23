package app.nouri

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner

@Composable
internal fun ScanMode(d: MealScanDraft, destination: String, clearFocus: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(subtle, CircleShape).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        listOf(true, false).forEach { local ->
            val active = d.offline == local
            val label = if (local) "Offline" else destination.ifEmpty { "Cloud AI" }
            val tint = if (active) accent else muted
            Row(
                Modifier.weight(1f)
                    .clip(CircleShape)
                    .background(if (active) softAccent else subtle)
                    .border(1.dp, if (active) accent.copy(.28f) else subtle, CircleShape)
                    .testTag(if (local) "scanOffline" else "scanCloud")
                    .selectable(selected = active, role = Role.Tab) {
                        clearFocus()
                        d.keepOnDevice()
                        d.picking = false
                        d.offline = local
                    }
                    .heightIn(min = 46.dp)
                    .padding(horizontal = 9.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(
                    if (local) Icons.Rounded.PhoneAndroid else Icons.Rounded.AutoAwesome,
                    null,
                    Modifier.size(19.dp),
                    tint = tint,
                )
                Spacer(Modifier.width(7.dp))
                Txt(label, 16, tint, semi, Modifier.weight(1f, false), fit = true)
            }
        }
    }
}

@Composable
internal fun OfflinePanel(d: MealScanDraft, destination: String) {
    val result = d.localResult
    val options = result?.options.orEmpty()
    val selected = options.getOrNull(d.localChoice)
    val p = journal.profile
    val unit = p.unit(Metric.Energy)
    var search by remember { mutableStateOf("") }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(d, d.row.photo, owner) {
        d.identifyOffline { owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) }
    }
    val uncertain = result?.uncertain == true
    Column(
        Modifier.fillMaxWidth().testTag("localMatches").semantics {
            liveRegion = LiveRegionMode.Polite
        },
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (d.automaticFailure.isNotBlank()) {
            Txt(d.automaticFailure, 14, ink, semi, Modifier.testTag("automaticFallbackError"))
        }
        when {
            d.localFailure -> {
                Txt("Offline scan unavailable", 18, ink, semi)
                Txt("Search the food library or switch to a connected model.", 14, muted)
            }
            result == null -> {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 88.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(13.dp),
                ) {
                    CircularProgressIndicator(
                        Modifier.size(22.dp),
                        color = accent,
                        strokeWidth = 2.dp,
                    )
                    Txt("Looking for matches on this phone…", 16, ink, semi, Modifier.weight(1f))
                }
            }
            selected == null -> {
                Txt("No clear match", 18, ink, semi)
                Txt(
                    "Try a closer photo, search by name or choose " +
                        destination.ifBlank { "Cloud AI" } +
                        " for a mixed meal.",
                    14,
                    muted,
                )
            }
            else -> {
                Txt(
                    if (uncertain) "Not sure. Check these matches." else "Which food is it?",
                    16,
                    ink,
                    semi,
                )
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    options.forEachIndexed { index, option ->
                        val active = d.localChoice == index
                        Row(
                            Modifier.clip(CircleShape)
                                .background(if (active) softAccent else subtle)
                                .border(
                                    1.dp,
                                    if (active) accent.copy(.4f) else ink.copy(.06f),
                                    CircleShape,
                                )
                                .testTag("dishGuess" + index)
                                .selectable(active, role = Role.RadioButton) {
                                    d.localChoice = index
                                }
                                .heightIn(min = 43.dp)
                                .padding(horizontal = 13.dp, vertical = 7.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (active)
                                Icon(Icons.Rounded.Check, null, Modifier.size(17.dp), tint = accent)
                            Txt(option.label, 15, if (active) accent else ink, semi)
                        }
                    }
                }
                if (selected.choices.isEmpty()) {
                    Txt(
                        "No exact nutrition entry. Search for a similar food or use a connected model.",
                        14,
                        muted,
                    )
                    ScanButton(
                        "Find similar foods",
                        Modifier.fillMaxWidth().testTag("findDish"),
                        icon = Icons.Rounded.Search,
                    ) {
                        search = selected.label
                        d.picking = true
                    }
                } else {
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(subtle)
                    ) {
                        selected.choices.forEachIndexed { i, item ->
                            if (i > 0)
                                HorizontalDivider(
                                    color = ink.copy(.09f),
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                )
                            Row(
                                Modifier.fillMaxWidth()
                                    .testTag("localServing" + i)
                                    .clickable(
                                        role = Role.Button,
                                        onClickLabel = "Review portion",
                                    ) {
                                        d.reviewLocal(item)
                                    }
                                    .heightIn(min = 68.dp)
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Column(
                                    Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Txt(item.label, 16, ink, semi)
                                    Txt(
                                        item.note.substringBefore(" · ") +
                                            " · " +
                                            item.grams.portionLabel() +
                                            " g",
                                        13,
                                        muted,
                                    )
                                }
                                Txt(
                                    p.show(Metric.Energy, item.nutrient(Metric.Energy)) +
                                        " " +
                                        unit,
                                    15,
                                    ink,
                                    semi,
                                )
                                Icon(
                                    Icons.Rounded.ChevronRight,
                                    null,
                                    Modifier.size(19.dp),
                                    tint = muted,
                                )
                            }
                        }
                    }
                    Txt(
                        "Tap a food to review its standard serving and adjust the amount.",
                        13,
                        muted,
                    )
                }
            }
        }
    }
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (d.cloudAttempted || d.maySendAutomatically) Icons.Rounded.AutoAwesome
            else Icons.Rounded.Lock,
            null,
            Modifier.size(16.dp),
            tint = accent,
        )
        val notice =
            when {
                d.maySendAutomatically -> "Gemini will check this photo if the match is unclear."
                d.cloudAttempted ->
                    "Showing offline results. No further photo will be sent automatically."
                else -> "Your photo stays on this phone."
            }
        Txt(notice, 13, muted, modifier = Modifier.weight(1f))
    }
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Link("Retake", click = d::retake)
        Link("Search foods") {
            d.keepOnDevice()
            search = ""
            d.picking = true
        }
        Link("Manual", click = d::manual)
    }
    if (d.picking) ScanFoodPicker(d, search)
}
