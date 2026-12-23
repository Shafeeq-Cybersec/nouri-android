package app.nouri

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable
internal fun ProviderChip(session: ModelSession?, click: () -> Unit) {
    Row(Modifier.testTag("coachProvider").clip(CircleShape).background(ink.copy(alpha = .085f))
        .clickable(onClick = click).heightIn(min = 41.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(painterResource(if (session == null) R.drawable.coach_shield_check else R.drawable.coach_cloud_check),
            null, Modifier.size(19.dp), tint = if (session == null) readable(mint) else accent)
        Txt(session?.provider?.label ?: "Offline", coachSize(15), ink, semi, Modifier.widthIn(max = if (windowDp.width < 380.dp) 90.dp else 120.dp), fit = true)
        Icon(painterResource(R.drawable.today_chevron_down), null, Modifier.size(15.dp), tint = muted)
    }
}

@Composable
private fun ConsentRow(title: String, subtitle: String, image: ImageVector, enabled: Boolean,
    tag: String, tint: Color = muted, available: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().testTag(tag).toggleable(enabled, enabled = available, role = Role.Switch, onValueChange = onChange)
        .heightIn(min = 75.dp).padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(image, null, Modifier.size(26.dp), tint = tint)
        Column(Modifier.weight(1f)) {
            Txt(title, 18, ink, semi)
            if (subtitle.isNotEmpty()) Txt(subtitle, 14, muted)
        }
        Switch(checked = enabled, onCheckedChange = null, enabled = available, colors = SwitchDefaults.colors(
            checkedTrackColor = accent, checkedThumbColor = Color.White,
            uncheckedTrackColor = muted.copy(alpha = .37f), uncheckedThumbColor = Color.White,
            uncheckedBorderColor = Color.Transparent))
    }
}

@Composable
internal fun ReviewSend(
    review: CoachQuestion,
    close: () -> Unit,
    offline: () -> Unit,
    send: (String, List<Entry>) -> Unit
) {
    val b = journal
    val q = review.question.lowercase()
    val waterQuery = listOf("water", "hydrat", "drink").any { it in q }
    var water by remember(review) { mutableStateOf(waterQuery) }
    var meals by remember(review) { mutableStateOf(false) }
    var extra by remember(review) { mutableStateOf(false) }
    var pictures by remember(review) { mutableStateOf(emptySet<String>()) }
    val session = review.session
    val textOnly = session.provider.textOnly(session.model)
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val wash = lerp(base, swatches[b.profile.accent], .095f)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(wash, base))).safeDrawingPadding(),
            contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 680.dp).fillMaxSize()) {
                if (windowDp.height > 700.dp && LocalDensity.current.fontScale < 1.3f) {
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Txt("Coach", 34, ink, bold, Modifier.weight(1f), fit = true)
                            ProviderChip(session, close)
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(Modifier.fillMaxWidth().background(ink.copy(alpha = .06f), RoundedCornerShape(21.dp))
                            .padding(13.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Image(painterResource(R.drawable.mark), null, Modifier.size(46.dp).clip(RoundedCornerShape(13.dp)))
                            Column {
                                Txt(if (review.day == b.today) "Today so far" else review.day.format(shortDate), 17, ink, semi)
                                Txt(if (waterQuery) review.water.replace(" logged · ", " of ").replace(" goal", " logged")
                                    else "Review before sharing", 15, accent)
                            }
                        }
                    }
                }
                SheetSurface(Modifier.weight(1f), close) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Txt("Send to ${session.destination}?", 28, ink, bold, Modifier.weight(1f))
                        Orb(Icons.Rounded.Close, "Cancel send", tint = ink, onTap = close)
                    }
                    Hint(session.model)
                    if (session.provider == Provider.Custom) Hint(session.endpoint)
                    Spacer(Modifier.height(21.dp))
                    Txt("Your question", 16, muted, semi)
                    Spacer(Modifier.height(5.dp))
                    Txt(review.question, 19, ink)
                    Spacer(Modifier.height(24.dp))
                    Txt("Include with this question", 20, ink, bold)
                    Spacer(Modifier.height(6.dp))
                    ConsentRow("Water totals", review.water, Icons.Outlined.WaterDrop, water,
                        "shareWater", readable(sky)) { water = it }
                    Rule()
                    ConsentRow("Meal details", if (meals) "Meal names, nutrients and goals" else "",
                        Icons.Outlined.Restaurant, meals, "shareMeals") { meals = it }
                    review.extra?.let { (name, value) ->
                        Rule()
                        ConsentRow(name, if (extra) value else "", Icons.Outlined.Insights, extra, "shareExtra") { extra = it }
                    }
                    Rule()
                    ConsentRow("Photos", if (textOnly) "This Groq model accepts text only"
                        else if (review.photos.isEmpty()) "No photos on this day"
                        else if (pictures.isNotEmpty()) "${pictures.size} selected" else "",
                        Icons.Outlined.Photo, pictures.isNotEmpty(), "sharePhotos", available = !textOnly && review.photos.isNotEmpty()) {
                        pictures = if (it) setOf(review.photos.first().id) else emptySet()
                    }
                    if (pictures.isNotEmpty()) {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            review.photos.forEach { photo ->
                                val selected = photo.id in pictures
                                Box(Modifier.clip(RoundedCornerShape(16.dp))
                                    .border(2.dp, if (selected) accent else Color.Transparent, RoundedCornerShape(16.dp))
                                    .toggleable(selected, role = Role.Checkbox) {
                                        pictures = if (it) pictures + photo.id else pictures - photo.id
                                    }) {
                                    MealImage(photo, 72)
                                    if (selected) Icon(Icons.Rounded.CheckCircle, "Included",
                                        Modifier.align(Alignment.TopEnd).background(Color.Black, CircleShape), tint = Color.White)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Outlined.VerifiedUser, null, tint = accent)
                        Txt("Only the selected data goes with this question.", 13, muted, modifier = Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(24.dp))
                    CoachButton("Send to ${session.destination}", "approveSend", b.busy.isBlank() && b.connection === session, true) {
                        send(review.prompt(water, meals, extra), review.photos.filter { it.id in pictures })
                    }
                    Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                        Link("Ask offline instead", click = offline)
                    }
                }
            }
        }
    }
}
