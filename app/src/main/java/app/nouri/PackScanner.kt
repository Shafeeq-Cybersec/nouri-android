package app.nouri

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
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
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.*
import kotlinx.coroutines.CancellationException

private enum class ScanPage { Camera, Label, Number, Finding, Product, Saved, Missing, Verify }

@Composable
internal fun PackScanner(row: Entry) {
    val b = journal
    val context = LocalContext.current
    val store = remember { ProductStore(context.applicationContext) }
    var code by rememberSaveable { mutableStateOf(row.code) }
    var rawLabel by rememberSaveable { mutableStateOf("") }
    var hit by remember { mutableStateOf<ProductMatch?>(null) }
    var error by rememberSaveable { mutableStateOf("") }
    var refresh by rememberSaveable { mutableStateOf(false) }
    var page by rememberSaveable {
        mutableStateOf(if (retailCode(code) != null) ScanPage.Finding else ScanPage.Camera)
    }
    val saved = remember(code, b.entries) {
        if (retailCode(code) == null) null else b.entries.firstOrNull {
            it.code == code && (it.kind == Kind.Meal || it.kind == Kind.Favorite) &&
                it.has(Metric.Energy) && it.label.isNotBlank()
        }
    }
    fun find(value: String, force: Boolean = false) {
        if (retailCode(value) == null) return
        code = value
        refresh = force
        error = ""
        page = ScanPage.Finding
    }
    fun rescan() {
        code = ""
        rawLabel = ""
        hit = null
        error = ""
        page = ScanPage.Camera
    }
    fun manual() {
        b.open(Panel.EditMeal, row.copy(code = code, label = hit?.packet?.name.orEmpty()), "form")
    }
    fun back() {
        when (page) {
            ScanPage.Camera -> b.done()
            ScanPage.Verify -> page = ScanPage.Label
            ScanPage.Label -> when {
                hit != null -> page = ScanPage.Product
                error.isNotBlank() -> page = ScanPage.Missing
                saved != null -> page = ScanPage.Saved
                else -> rescan()
            }
            else -> rescan()
        }
    }
    BackHandler { back() }
    LaunchedEffect(page, code) {
        if ((page == ScanPage.Product && hit == null) || (page == ScanPage.Saved && saved == null)) {
            page = ScanPage.Finding
            return@LaunchedEffect
        }
        if (page != ScanPage.Finding) return@LaunchedEffect
        // A manually entered or label-scanned product can be recognized offline.
        // Keep the last portion distinct from net pack weight and never log it automatically.
        if (!refresh && saved != null && !saved.source.startsWith("Open Food Facts")) {
            page = ScanPage.Saved
            return@LaunchedEffect
        }
        try {
            val result = store.find(code, b.profile, refresh)
            if (page == ScanPage.Finding) {
                hit = result
                page = ScanPage.Product
            }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            error = (e as? UserIssue)?.message ?: "Couldn’t reach Open Food Facts. Check your connection or scan the label."
            page = ScanPage.Missing
        }
    }
    if (page == ScanPage.Camera || page == ScanPage.Label) {
        val label = page == ScanPage.Label
        PacketCamera(label, { find(it) }, {
            rawLabel = it
            page = ScanPage.Verify
        }, { if (label) rescan() else page = ScanPage.Label },
            { if (label) manual() else page = ScanPage.Number }, { back() })
        return
    }
    val night = dark
    val backdrop = if (night) Color(0xFF091525) else Color(0xFFF3F8FE)
    val reduced = b.profile.reducedMotion
    Column(Modifier.fillMaxSize().background(backdrop)) {
        Row(Modifier.fillMaxWidth().background(Color(0xFF0D2036)).statusBarsPadding()
            .padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ back() }) {
                Icon(Icons.Rounded.QrCodeScanner, "Scan again", tint = Color(0xFF99D7FF))
            }
            Txt(when (page) {
                ScanPage.Product, ScanPage.Saved -> "Review product"
                ScanPage.Verify -> "Check nutrition label"
                else -> "Barcode"
            }, 18, Color.White, semi, Modifier.weight(1f), true)
            IconButton({ b.done() }) { Icon(Icons.Rounded.Close, "Close", tint = Color.White) }
        }
        AnimatedContent(page, transitionSpec = {
            if (reduced) EnterTransition.None togetherWith ExitTransition.None
            else (fadeIn(tween(260)) + slideInVertically(tween(330, easing = LinearOutSlowInEasing)) { it / 14 })
                .togetherWith(fadeOut(tween(90)))
        }, modifier = Modifier.fillMaxSize(), label = "Product reveal") { screen ->
            Column(Modifier.fillMaxSize().navigationBarsPadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                when (screen) {
                    ScanPage.Finding -> {
                        Spacer(Modifier.height(88.dp))
                        CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally), color = planBlue)
                        Txt("Finding your product", 23, ink, bold, Modifier.fillMaxWidth(), true)
                        Txt(code, 17, muted, semi, Modifier.fillMaxWidth(), true)
                        Link("Scan again", planBlue, ::rescan)
                    }
                    ScanPage.Number -> {
                        Txt("Enter the barcode", 29, ink, bold)
                        Hint("Use the digits under the bars, including any leading zeros.")
                        OutlinedTextField(code, { code = it.filter { ch -> ch in '0'..'9' }.take(14) },
                            label = { Text("Barcode number") }, singleLine = true,
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth().testTag("retailCode"))
                        if (code.length >= 8 && retailCode(code) == null) Hint("Check the length and last digit.")
                        PlanButton("Find product", retailCode(code) != null) { find(code) }
                        Link("Scan nutrition label", planBlue) {
                            if (retailCode(code) == null) code = ""
                            page = ScanPage.Label
                        }
                        Link("Enter food manually", planBlue) { if (retailCode(code) == null) code = ""; manual() }
                    }
                    ScanPage.Missing -> {
                        Glyph(Icons.Rounded.SearchOff, planBlue, 54)
                        Txt("Barcode recognized", 27, ink, bold)
                        Txt(code, 16, muted, semi)
                        Hint(error)
                        Hint("Save the label or enter the food once. Nouri can use your diary the next time you scan this barcode.")
                        PlanButton("Scan nutrition label", true) { page = ScanPage.Label }
                        Action("Enter food manually", Icons.Rounded.Edit, Modifier.fillMaxWidth(), false, onTap = ::manual)
                        Link("Try again", planBlue) { find(code, true) }
                        if (hit != null) Link("Return to previous result", planBlue) { page = ScanPage.Product }
                        Link("Edit barcode", planBlue) { error = ""; hit = null; page = ScanPage.Number }
                    }
                    ScanPage.Saved -> saved?.let { previous ->
                        Glyph(Icons.Rounded.History, planBlue, 44)
                        Txt("From your diary", 15, planBlue, semi)
                        Txt(previous.label, 27, ink, bold)
                        Txt(code, 15, muted)
                        PacketTotals(previous.nutrients, previous.known,
                            if (previous.grams > 0) previous.grams.pretty() + " g" else "Last portion")
                        Hint("This is the portion you saved. Check the packet and adjust your serving before adding it.")
                        PlanButton("Review portion", true) {
                            b.open(Panel.EditMeal, previous.fresh(row.day, Kind.Meal).copy(group = row.group), "form")
                        }
                        Link("Scan nutrition label", planBlue) { page = ScanPage.Label }
                        Link("Check Open Food Facts", planBlue) { find(code, true) }
                    }
                    ScanPage.Product -> hit?.let { found ->
                        PacketReview(row, found, store, { page = ScanPage.Label }, { find(code, true) }, ::manual)
                    }
                    ScanPage.Verify -> PrintedReview(row, code, rawLabel, hit?.packet) { page = ScanPage.Label }
                    else -> Unit
                }
                if (screen in listOf(ScanPage.Missing, ScanPage.Number, ScanPage.Product) && saved != null) {
                    Cell(Icons.Rounded.History, "Use saved entry", saved.label, planBlue) {
                        b.open(Panel.EditMeal, saved.fresh(row.day, Kind.Meal).copy(group = row.group))
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun PacketReview(row: Entry, found: ProductMatch, store: ProductStore,
    scanLabel: () -> Unit, refresh: () -> Unit, manual: () -> Unit) {
    val b = journal
    val profile = b.profile
    val item = found.packet
    val pack = item.pack
    var unit by rememberSaveable(item.code) { mutableStateOf(item.unit ?: "g") }
    var group by rememberSaveable { mutableStateOf(row.group) }
    var selected by rememberSaveable(item.code) { mutableStateOf(if (pack != null) "Full pack" else "Custom") }
    var custom by rememberSaveable(item.code) { mutableStateOf("") }
    val q = when (selected) {
        "Full pack" -> pack?.value
        "Half" -> pack?.value?.div(2)
        else -> custom.validAmount()
    }?.takeIf { it in .1..100000.0 }
    val amounts = q?.let { item.portion(it) }
    var photo by remember(item) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(item) { photo = store.image(item) }
    val shape = RoundedCornerShape(26.dp)
    Row(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(planBlue.copy(.14f),
        readable(mint).copy(.07f))), shape).border(1.dp, planBlue.copy(.12f), shape).padding(15.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(15.dp)) {
        Box(Modifier.size(91.dp).clip(RoundedCornerShape(19.dp))
            .background(if (photo == null) planBlue.copy(.12f) else Color.White), contentAlignment = Alignment.Center) {
            if (photo == null) Icon(Icons.Rounded.Inventory2, null, Modifier.size(34.dp), tint = planBlue)
            else Image(requireNotNull(photo).asImageBitmap(), "Product photo", Modifier.fillMaxSize().padding(5.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (item.brand.isNotBlank()) Txt(item.brand, 13, planBlue, semi, Modifier.fillMaxWidth(), fit = true)
            Txt(item.name, 21, ink, bold)
            Txt(pack?.let { it.label + " pack" } ?: "Pack size unavailable", 14, muted)
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.CheckCircle, null, Modifier.size(16.dp), tint = readable(mint))
        Txt(item.code, 13, muted, semi, Modifier.padding(start = 7.dp).weight(1f))
        Txt(if (found.cached) "Saved on device" else "Open Food Facts", 13, planBlue)
    }
    val warning = item.warning
    if (warning != null) {
        Txt(warning, 18, ink, semi)
        Hint("Use the nutrition panel on your pack to fill in the values.")
        PlanButton("Scan nutrition label", true, scanLabel)
        Link("Enter label manually", planBlue, manual)
    } else {
        Txt("How much did you have?", 21, ink, bold)
        if (pack != null) {
            Choices(listOf("Full pack", "Half", "Custom"), selected) { selected = it }
        } else {
            Hint("The barcode doesn’t specify a pack size. Enter the amount you had.")
            if (item.unit == null) Choices(listOf("g", "ml"), unit) { unit = it }
        }
        if (selected == "Custom") Field("Amount ($unit)", custom, true, Modifier.testTag("packetAmount")) { custom = it }
        item.serving?.let { serving ->
            if (serving != pack) Link("Use one serving · " + serving.label, planBlue) {
                selected = "Custom"
                custom = serving.value.inputText()
            }
        }
        val shown = amounts ?: item.facts
        val heading = if (q == null) "Per 100 $unit" else q.pretty() + " " + unit
        PacketTotals(shown, item.known, heading)
        Choices(categories, group) { group = it }
        val watch = profile.allergies.split(',').map { it.trim() }.filter {
            it.isNotBlank() && (item.name + " " + item.fields.values.joinToString(" ")).contains(it, true)
        }
        if (watch.isNotEmpty()) Txt("Watch list match · " + watch.joinToString(), 15, readable(rose), semi)
        val valid = q != null && amounts?.all { it in 0.0..999999.0 } == true
        PlanButton("Add to diary", valid) {
            if (valid) b.save(item.entry(row, profile, PackAmount(requireNotNull(q), unit), group), "Meal saved")
        }
        if (valid) Link("Review or edit nutrients", planBlue) {
            b.open(Panel.EditMeal, item.entry(row, profile, PackAmount(requireNotNull(q), unit), group), "form")
        }
        Hint("Check the name, weight and nutrition against your pack. Recipes and pack sizes can change.")
        Link("Scan nutrition label instead", planBlue, scanLabel)
    }
    if (found.cached) Link("Refresh product", planBlue, refresh)
    Hint("Open Food Facts contributors · ODbL")
}

@Composable
private fun PacketTotals(facts: List<Double>, known: Set<Int>, portion: String) {
    val p = journal.profile
    val value = p.show(Metric.Energy, facts[0])
    Column(Modifier.fillMaxWidth().background(tile, RoundedCornerShape(26.dp)).padding(18.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            AnimatedContent(value, transitionSpec = {
                if (p.reducedMotion) EnterTransition.None togetherWith ExitTransition.None
                else (fadeIn() + slideInVertically { it / 3 }).togetherWith(fadeOut(tween(90)))
            }, label = "Portion energy") { n -> Txt(n, 35, ink, bold) }
            Txt(p.unit(Metric.Energy), 15, muted, Modifier.padding(start = 6.dp).weight(1f))
            Txt(portion, 16, planBlue, semi)
        }
        Spacer(Modifier.height(13.dp))
        HorizontalDivider(color = muted.copy(.17f))
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth()) {
            macros.forEachIndexed { i, m ->
                Column(Modifier.weight(1f)) {
                    Txt(m.title, 13, listOf(readable(mint), planBlue, readable(gold))[i], semi)
                    Txt(if (m.ordinal in known && m.ordinal in facts.indices) facts[m.ordinal].pretty() + " g" else "—", 17, ink, semi)
                }
            }
        }
    }
}

@Composable
private fun PrintedReview(row: Entry, code: String, raw: String, product: Packet?, retry: () -> Unit) {
    val b = journal
    val read = remember(raw) { readNutritionLabel(raw) }
    if (read == null) {
        Hint("The table wasn’t clear enough. Try again in brighter light.")
        Link("Scan label again", planBlue, retry)
        return
    }
    var name by rememberSaveable { mutableStateOf(product?.name.orEmpty()) }
    var unit by rememberSaveable { mutableStateOf(read.basis?.unit ?: product?.unit ?: "g") }
    var basis by rememberSaveable { mutableStateOf(read.basis?.value?.inputText().orEmpty()) }
    var eaten by rememberSaveable { mutableStateOf(product?.pack?.takeIf { it.unit == unit }?.value?.inputText().orEmpty()) }
    var values by rememberSaveable { mutableStateOf(read.values.mapIndexed { index, n ->
        if (index in read.known) n.inputText() else ""
    }) }
    Txt("Check the printed values", 25, ink, bold)
    Hint("Text recognition can mix up columns. Check each number and tell Nouri how much the label values represent.")
    Field("Food name", name) { name = it }
    Choices(listOf("g", "ml"), unit) {
        if (unit != it) { unit = it; basis = ""; eaten = "" }
    }
    Field("Values are per ($unit)", basis, true) { basis = it }
    val editable = foodMetrics.filter { it.ordinal in read.known || it.ordinal <= 3 }
    editable.chunked(2).forEach { pair ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            pair.forEach { m ->
                Field(m.title + " (" + m.unit + ")", values[m.ordinal], true, Modifier.weight(1f)) { next ->
                    values = values.toMutableList().also { it[m.ordinal] = next }
                }
            }
        }
    }
    Field("Amount eaten ($unit)", eaten, true) { eaten = it }
    val ratio = if (basis.amount() > 0 && eaten.amount() > 0) eaten.amount() / basis.amount() else 0.0
    val totals = values.map { it.amount() * ratio }
    val present = values.indices.filter { values[it].validAmount() != null }.toSet()
    val valid = name.isNotBlank() && ratio > 0 && 0 in present &&
        values.all { it.isBlank() || it.validAmount() != null } && totals.all { it in 0.0..999999.0 }
    if (valid) PacketTotals(totals, present, eaten + " " + unit)
    PlanButton("Review meal", valid) {
        b.open(Panel.EditMeal, row.copy(code = code, label = name.trim(), amount = 1.0,
            grams = if (unit == "g") eaten.amount() else 0.0, nutrients = totals, known = present,
            source = "Scanned label · $eaten $unit", note = "Scanned label · Values per $basis $unit"), "form")
    }
    Link("Scan label again", planBlue, retry)
}
