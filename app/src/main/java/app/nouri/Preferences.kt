package app.nouri

import androidx.core.net.toUri

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.*

@Composable
fun Settings() {
    val b = journal
    val p = b.profile
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val ctx = LocalContext.current
    val settings = listOf(
        Triple("Daily goals", Icons.Rounded.Tune, Panel.Goals),
        Triple("Personalized plan", Icons.Rounded.AutoAwesome, Panel.Onboarding),
        Triple(copyText(R.string.a_appearance), Icons.Outlined.Palette, Panel.Themes),
        Triple(copyText(R.string.a_layout), Icons.Rounded.Home, Panel.Layout),
        Triple(copyText(R.string.a_reminders), Icons.Outlined.Notifications, Panel.Alerts),
        Triple("Connected apps", Icons.Outlined.FavoriteBorder, Panel.Health),
        Triple("Coach access", Icons.Outlined.Lock, Panel.Assistant),
        Triple(copyText(R.string.a_data), Icons.Outlined.Cloud, Panel.Data),
        Triple("Privacy policy", Icons.Outlined.PrivacyTip, Panel.Privacy),
        Triple(copyText(R.string.a_guide), Icons.Rounded.AutoAwesome, Panel.ProfileGuide),
        Triple(copyText(R.string.a_prefs), Icons.Rounded.Straighten, Panel.Preferences),
        Triple(copyText(R.string.a_tabs), Icons.Rounded.SwapHoriz, Panel.Tabs),
        Triple("Barcode details", Icons.Rounded.QrCodeScanner, Panel.ProductFields),
        Triple("Make Nouri yours", Icons.Rounded.AutoAwesome, Panel.Personalize),
        Triple("Home screen widgets", Icons.Rounded.Widgets, Panel.Widgets),
        Triple("App updates", Icons.Rounded.SystemUpdate, Panel.Updates)
    )
    val colors = listOf(mint, accent, accent, sky, gold, rose, accent, sky, mint, gold, mint, sky, accent, accent, sky, mint)
    Page(copyText(R.string.n_settings), trailing = {
        Orb(if (searching) Icons.Rounded.Close else Icons.Rounded.Search, "Search settings", tint = ink) {
            searching = !searching
            query = ""
        }
    }) {
        if (searching) Field("Search settings", query) { query = it }
        if (query.isBlank()) Glass(Modifier.fillMaxWidth(), padding = 14, onTap = { b.open(Panel.Goals) }) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(60.dp).background(Brush.linearGradient(if (p.accent == 19) listOf(Color(0xFF986FFF), Color(0xFF5235A5)) else listOf(accent, accent.deep())),
                    androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
                    if (p.name.isBlank()) Icon(Icons.Rounded.Person, null, tint = Color.White)
                    else Txt(p.name.take(1).uppercase(), 25, Color.White, semi)
                }
                Column(Modifier.weight(1f)) {
                    Txt(p.name.ifBlank { "Your profile" }, 17, ink, semi)
                    Hint("Profile & measurements")
                }
                Icon(Icons.Rounded.ChevronRight, null, tint = muted)
            }
        }
        val aliases = mapOf(Panel.Health to "Health Connect", Panel.Assistant to "Coach meal estimates model BYOK bring your own key API key remember saved forget encrypted OpenAI Gemini Groq OpenRouter custom endpoint",
            Panel.Onboarding to "height weight gain loss age activity calories onboarding",
            Panel.Data to "data import restore", Panel.Layout to "add menu")
        listOf("Preferences" to ((0..4).toList() + 14), "Data & privacy" to (5..8).toList(),
            "More settings" to ((9..13).toList() + 15)).forEach { (title, group) ->
            val visible = group.filter { i ->
                (settings[i].third != Panel.Updates || supportsUpdates(ctx)) &&
                    (settings[i].first.contains(query.trim(), true) || title.contains(query.trim(), true) ||
                    aliases[settings[i].third].orEmpty().contains(query.trim(), true))
            }
            if (visible.isNotEmpty()) {
                Box(Modifier.padding(top = 9.dp)) { Heading(title) }
                Glass(Modifier.fillMaxWidth(), padding = 0) {
                    visible.forEachIndexed { index, i ->
                        val (label, icon, panel) = settings[i]
                        val detail = when (panel) {
                            Panel.Onboarding -> p.plan?.goal?.label ?: ""
                            Panel.Themes -> p.style
                            Panel.Assistant -> listOfNotNull(b.connection, b.scanConnection)
                                .map { it.provider.label }.distinct().joinToString(" · ").ifBlank { "Local only" }
                            Panel.Alerts -> if (p.checks().isEmpty()) "Off" else "${p.checks().size} per day"
                            else -> ""
                        }
                        if (index > 0) HorizontalDivider(Modifier.padding(start = 62.dp, end = 16.dp),
                            thickness = .6.dp, color = ink.copy(alpha = .12f))
                        Row(Modifier.fillMaxWidth().clickable { b.open(panel) }.heightIn(min = 58.dp)
                            .padding(horizontal = 16.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Glyph(icon, if (colors[i] == accent) accent else readable(colors[i]), 32)
                            Txt(label, 16, ink, modifier = Modifier.weight(1f))
                            if (detail.isNotBlank()) Txt(detail, 14, muted, modifier = Modifier.widthIn(max = 94.dp), fit = true)
                            Icon(Icons.Rounded.ChevronRight, null, Modifier.size(18.dp), tint = muted)
                        }
                    }
                }
            }
        }
        if (android.os.Build.VERSION.SDK_INT >= 33 && copyText(R.string.a_language).contains(query, true)) {
            Cell(Icons.Rounded.Language, copyText(R.string.a_language), "Home, menus and key actions", readable(mint)) {
                runCatching {
                    ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_APP_LOCALE_SETTINGS,
                        ("package:" + ctx.packageName).toUri()))
                }.onFailure { b.message("Choose the language in Android settings.") }
            }
        }
        Txt("Nouri  ·  ${BuildConfig.VERSION_NAME}", 14, muted, semi, Modifier.fillMaxWidth(), true)
        Txt("Nouri for Android", 13, muted, modifier = Modifier.fillMaxWidth(), center = true)
    }
}

@Composable
private fun Targets() {
    val b = journal
    val p = b.profile
    var name by rememberSaveable { mutableStateOf(p.name) }
    var watch by rememberSaveable { mutableStateOf(p.allergies) }
    var numbers by remember {
        mutableStateOf(Metric.entries.map { m -> (p.goal(m) * p.factor(m)).pretty() })
    }
    SheetTop("Your daily goals")
    Field("Name (optional)", name) { name = it }
    Hint(
        if (p.configured) "Edit your daily targets. Use 0 for a nutrient you don’t track."
        else "These are examples. Set your own targets or try Personalized plan in Settings."
    )
    var more by rememberSaveable { mutableStateOf(false) }
    Link(if (more) "Show core targets" else "Set micronutrient goals") { more = !more }
    nutrientRows(Metric.entries.take(if (more) Metric.entries.size else 11)).forEach { pair ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            pair.forEach { m ->
                val title =
                    when (m) {
                        Metric.Energy -> if (p.joules) "Energy" else "Calories"
                        Metric.Steps -> "Steps"
                        else -> m.title
                    }
                Field(
                    if (m == Metric.Steps) title else "$title (${p.unit(m)})",
                    numbers[m.ordinal],
                    true,
                    Modifier.weight(1f),
                ) {
                    val replacement = it
                    numbers = numbers.toMutableList().apply { set(m.ordinal, replacement) }
                }
            }
        }
    }
    Field("Words to flag in food notes", watch) { watch = it }
    Hint("Separate with commas. Only typed names and notes are checked.")
    Action(
        "Save goals",
        Icons.Rounded.Check,
        Modifier.fillMaxWidth(),
        enabled = numbers.first().amount() > 0.0,
    ) {
        b.configure(
            p.copy(
                name = name.trim(),
                allergies = watch,
                configured = true,
                goals = Metric.entries.map { m -> p.updatedGoal(m, numbers[m.ordinal]) },
            )
        )
        b.done()
        b.message("Goals saved")
    }
}

@Composable
fun Options(route: Route) {
    val b = journal
    val p = b.profile
    val tools = LocalTools.current
    when (route.panel) {
        Panel.Goals -> Targets()
        Panel.Themes -> {
            SheetTop(copyText(R.string.a_appearance))
            Choices(listOf("Dark", "Light", "System"), p.style) { b.configure(p.copy(style = it)) }
            SwitchLine("Reduce motion", p.reducedMotion) { b.configure(p.copy(reducedMotion = it)) }
            Heading("Accent")
            swatches.indices.chunked(5).forEach { group ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    group.forEach { index ->
                        Box(
                            Modifier.weight(1f)
                                .height(49.dp)
                                .clip(RoundedCornerShape(17.dp))
                                .background(
                                    Brush.linearGradient(
                                        listOf(
                                            swatches[index],
                                            lerp(swatches[index], Color.Black, .26f),
                                        )
                                    )
                                )
                                .selectable(p.accent == index, role = Role.RadioButton) {
                                    b.configure(p.copy(accent = index))
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (p.accent == index)
                                Icon(Icons.Rounded.Check, "Selected accent", tint = Color.Black)
                        }
                    }
                    if (group.size < 5) Spacer(Modifier.weight((5 - group.size).toFloat()))
                }
            }
        }
        Panel.Preferences -> {
            SheetTop("Tracking preferences")
            SwitchLine("Show water on Home", p.hydration) { b.configure(p.copy(hydration = it)) }
            SwitchLine("Start week on Sunday", p.sunday) { b.configure(p.copy(sunday = it)) }
            Heading("Units")
            Choices(listOf("kcal", "kJ"), p.unit(Metric.Energy)) {
                b.configure(p.copy(joules = it == "kJ"))
            }
            Choices(listOf("kg", "lb"), p.unit(Metric.Weight)) {
                b.configure(p.copy(pounds = it == "lb"))
            }
            Choices(listOf("ml", "fl oz"), p.unit(Metric.Water)) {
                b.configure(p.copy(ounces = it == "fl oz"))
            }
            Heading("Rest between sets")
            Choices(listOf("0", "30", "60", "90", "120", "180").map { "$it s" }, "${p.rest} s") {
                b.configure(p.copy(rest = it.substringBefore(" ").toInt()))
            }
        }
        Panel.Tabs -> {
            SheetTop(copyText(R.string.a_tabs))
            p.tabs.forEachIndexed { i, index ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(androidx.compose.ui.res.painterResource(dockIcons[index]), null, tint = accent)
                    Txt(tabNames[index], 16, ink, semi, Modifier.weight(1f).padding(start = 12.dp))
                    fun swap(to: Int) {
                        val list = p.tabs.toMutableList()
                        list.add(to, list.removeAt(i))
                        b.configure(p.copy(tabs = list))
                    }
                    IconButton({ swap(i - 1) }, enabled = i > 0) {
                        Icon(Icons.Rounded.ArrowUpward, "Earlier")
                    }
                    IconButton({ swap(i + 1) }, enabled = i < 4) {
                        Icon(Icons.Rounded.ArrowDownward, "Later")
                    }
                }
            }
            Link("Reset order") { b.configure(p.copy(tabs = Profile().tabs)) }
        }
        Panel.Alerts -> ReminderSettings()
        Panel.Widgets -> WidgetGallery()
        Panel.Updates -> UpdateSettings(route.text)
        Panel.Health -> ConnectPanel()
        Panel.Privacy -> PrivacyPolicy()
        Panel.Data -> {
            SheetTop(copyText(R.string.a_data))
            Hint(
                "Your diary lives on this device. Save a ZIP to a location you control, including a cloud folder in Android’s file picker. Backups and exports contain personal information and are not encrypted by Nouri."
            )
            Hint("ZIP limits include the diary and photos. Up to 512 MiB total before compression, 24 MiB per file and 10,000 files. Nouri verifies each saved copy.")
            Action("Back up diary and photos", Icons.Rounded.Archive, Modifier.fillMaxWidth()) {
                tools.backup(false)
            }
            Action(
                "Export date range",
                Icons.Rounded.CalendarMonth,
                Modifier.fillMaxWidth(),
                false,
            ) {
                b.open(Panel.Export)
            }
            Action(
                "Import ZIP or diary JSON",
                Icons.Rounded.FileOpen,
                Modifier.fillMaxWidth(),
                false,
            ) {
                tools.restore()
            }
            Action(
                "Export spreadsheet CSV",
                Icons.Rounded.TableChart,
                Modifier.fillMaxWidth(),
                false,
            ) {
                tools.backup(true)
            }
            Cell(
                Icons.Rounded.PhotoLibrary,
                "Photo storage",
                "Review large files and attachments",
                readable(sky),
            ) {
                b.open(Panel.Storage)
            }
            ScheduledCopies()
            Heading("Privacy")
            Link("Privacy policy") { b.open(Panel.Privacy) }
            Hint(
                "Optional GPS distance uses precise location only while the timer is running and visible. Coordinates are never saved. A photo export saves a JPEG to a location you choose."
            )
            Hint(
                "Voice entry uses your device’s speech provider. The barcode scanner reads camera frames on this device. New lookups send the number to Open Food Facts and may download a product photo. Model requests send only the selected text, summary or photo."
            )
            Hint(
                "Product information from Open Food Facts contributors under ODbL. Check the label before logging."
            )
            val ctx = LocalContext.current
            Link("Open Food Facts data terms") {
                runCatching {
                    ctx.startActivity(
                        android.content.Intent(
                            android.content.Intent.ACTION_VIEW,
                            "https://world.openfoodfacts.org/data".toUri(),
                        )
                    )
                }
            }
        }
        Panel.Restore -> {
            val snapshot = b.restore ?: return
            SheetTop("Review import")
            val ids = b.entries.map { it.id }.toSet()
            val fresh =
                snapshot.entries.filter {
                    it.id !in ids &&
                        it.kind != Kind.Training &&
                        !(it.kind == Kind.Fast && it.amount == 0.0 && b.fast != null)
                }
            Glass(Modifier.fillMaxWidth(), tint = accent) {
                Txt(snapshot.source, 17, accent, bold)
                Txt("${fresh.size} new records", 25, ink, bold)
                fresh
                    .groupingBy { it.kind }
                    .eachCount()
                    .forEach { (kind, n) -> Hint("$kind  ·  $n") }
                Hint("${snapshot.entries.size - fresh.size} already present or skipped")
                if (snapshot.missing > 0) Hint("${snapshot.missing} photos missing from this file")
            }
            Hint(
                if (snapshot.source == "Nouri ZIP")
                    "Replace your local preferences and merge entries. Connected models and reminder schedules stay unchanged."
                else
                    "Only the listed data will be imported. Your settings, existing records and goals stay unchanged."
            )
            Action(
                "Merge backup",
                modifier = Modifier.fillMaxWidth(),
                enabled = fresh.isNotEmpty() || snapshot.source == "Nouri ZIP",
            ) {
                b.merge()
            }
            Link("Cancel") {
                b.restore = null
                b.done()
            }
        }
        else -> SheetTop("Settings")
    }
}
