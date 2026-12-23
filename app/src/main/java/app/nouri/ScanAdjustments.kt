package app.nouri

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

@Composable
private fun AdjustmentRow(
    tag: String,
    choices: List<String>,
    active: Int,
    enabled: (Int) -> Boolean,
    change: (Int) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .selectableGroup()
            .background(subtle, RoundedCornerShape(16.dp))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        choices.forEachIndexed { i, label ->
            val selected = active == i
            val allowed = enabled(i)
            val shape = RoundedCornerShape(13.dp)
            Box(
                Modifier.weight(1f)
                    .clip(shape)
                    .then(
                        if (selected)
                            Modifier.background(softAccent).border(1.dp, accent.copy(.32f), shape)
                        else Modifier
                    )
                    .testTag(tag + i)
                    .selectable(selected, allowed, Role.RadioButton) { change(i) }
                    .heightIn(min = 43.dp)
                    .padding(horizontal = 3.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Txt(
                    label,
                    14,
                    when {
                        !allowed -> muted.copy(.5f)
                        selected -> accent
                        else -> ink
                    },
                    semi,
                    fit = true,
                )
            }
        }
    }
}

@Composable
internal fun ScanAdjustments(d: MealScanDraft) {
    val fromLibrary =
        d.items.count { it.source == ScanSource.Library || it.source == ScanSource.Recipe }
    val main = d.items.maxByOrNull { it.grams } ?: return
    val change = d.items.fatChange(d.cooking)
    val size = (100 * d.size.scale).toInt()
    Column(
        Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (d.cached) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Icon(Icons.Rounded.History, null, Modifier.size(18.dp), tint = accent)
                Txt("Previous scan", 14, ink, semi, Modifier.weight(1f))
                TextButton(d::reanalyze, Modifier.testTag("reanalyzeScan")) {
                    Txt("Re-analyze", 14, accent, semi)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Txt("Portion", 15, ink, semi, Modifier.weight(1f))
            Txt("$size% of serving", 13, muted)
        }
        AdjustmentRow(
            "scanSize",
            ScanSize.entries.map { it.title },
            d.size.ordinal,
            { d.canResize(ScanSize.entries[it]) },
        ) {
            d.resize(ScanSize.entries[it])
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Txt("Cooking", 15, ink, semi, Modifier.weight(1f))
            Txt(
                when {
                    change == 0.0 -> "As estimated"
                    change > 0 -> "+5 g fat"
                    else -> "−" + (-change).portionLabel() + " g fat"
                },
                13,
                muted,
            )
        }
        AdjustmentRow(
            "scanCook",
            ScanCooking.entries.map { it.title },
            d.cooking.ordinal,
            {
                it == ScanCooking.Regular.ordinal ||
                    d.items.fatChange(ScanCooking.entries[it]) != 0.0
            },
        ) {
            d.cook(ScanCooking.entries[it])
        }
        if (change != 0.0) Txt("Cooking fat adjusted in " + main.original.name + ".", 13, muted)
        if (!d.localReview)
            Txt(
                when {
                    fromLibrary == d.items.size -> "Food library nutrition · Estimated portions"
                    fromLibrary == 0 -> "AI estimates · Check each serving"
                    else -> "Food library data for $fromLibrary of ${d.items.size} items"
                },
                13,
                muted,
                Modifier.testTag("scanSources"),
            )
    }
}
