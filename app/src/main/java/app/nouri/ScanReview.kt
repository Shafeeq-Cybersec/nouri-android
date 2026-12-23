package app.nouri

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun MealScanner(d: MealScanDraft) {
    val b = journal
    val step = d.step
    BackHandler {
        when (step) {
            ScanStep.Estimating,
            ScanStep.Trouble,
            ScanStep.Access -> d.stop()
            ScanStep.Review -> d.step = ScanStep.Checking
            ScanStep.Checking -> if (d.row.photo.isNotEmpty()) d.close() else d.retake()
            ScanStep.Camera -> d.close()
        }
    }
    val path = d.row.photo
    val photo by
        key(path) {
            produceState<ImageBitmap?>(null) {
                if (path.isNotBlank()) {
                    val file = b.image(d.row)
                    value = withContext(Dispatchers.IO) { readPhoto(file, 1600)?.asImageBitmap() }
                }
            }
        }
    when (step) {
        ScanStep.Camera -> ScanCamera(d)
        ScanStep.Checking,
        ScanStep.Trouble -> CheckMealPhoto(d, photo)
        ScanStep.Estimating -> Detecting(d, photo)
        ScanStep.Access -> CoachAccess(d)
        ScanStep.Review -> ScanReview(d, photo)
    }
}

@Composable
internal fun ScanGroup(d: MealScanDraft, camera: Boolean = false) {
    if (!camera) {
        MenuChip(d.row.group, categories, "scanGroup") { d.row = d.row.copy(group = it) }
        return
    }
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.testTag("scanGroup")
                .clip(CircleShape)
                .background(Color.White.copy(.13f))
                .clickable { open = true }
                .padding(horizontal = 13.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Txt(d.row.group, 14, Color.White, semi)
            Icon(Icons.Rounded.ExpandMore, null, Modifier.size(16.dp), tint = Color.White)
        }
        DropdownMenu(open, { open = false }, containerColor = panelFill) {
            categories.forEach { group ->
                DropdownMenuItem(
                    text = { Txt(group, 16, if (group == d.row.group) accent else ink) },
                    onClick = {
                        d.row = d.row.copy(group = group)
                        open = false
                    },
                )
            }
        }
    }
}

@Composable
internal fun ScanModelPicker(d: MealScanDraft, next: (Provider) -> Unit) {
    val book = journal
    val default =
        book.scanConnection?.provider
            ?: Provider.entries.firstOrNull {
                it.endpoint.isNotBlank() &&
                    it.endpoint == book.profile.endpoint &&
                    book.profile.model.isNotBlank()
            }
            ?: Provider.Gemini
    var picked by rememberSaveable { mutableStateOf(default) }
    Column(
        Modifier.fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Txt("Coach access", 27, ink, bold, Modifier.weight(1f), fit = true)
            IconButton(
                d::stop,
                Modifier.testTag("accessBack").size(44.dp).background(subtle, CircleShape),
            ) {
                Icon(Icons.Rounded.Close, "Return to photo", tint = ink)
            }
        }
        Box(
            Modifier.size(66.dp).background(softAccent, RoundedCornerShape(21.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Key, null, Modifier.size(36.dp).rotate(-45f), tint = accent)
        }
        Txt("Connect a model", 23, ink, bold)
        Txt(
            "Use your own API key to estimate meals from photos. Choose a model that accepts images.",
            15,
            muted,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Txt("Bring your own key", 19, ink, semi, Modifier.weight(1f))
            Txt("BYOK", 14, accent, bold)
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(21.dp)).background(panelFill)) {
            val options =
                listOf(
                    Provider.Gemini,
                    Provider.OpenAI,
                    Provider.Groq,
                    Provider.OpenRouter,
                    Provider.Custom,
                )
            options.forEachIndexed { i, provider ->
                if (i > 0)
                    HorizontalDivider(Modifier.padding(start = 52.dp), color = ink.copy(.11f))
                Row(
                    Modifier.fillMaxWidth()
                        .testTag("provider" + provider.name)
                        .semantics { selected = picked == provider }
                        .clickable(role = Role.RadioButton) { picked = provider }
                        .heightIn(min = 55.dp)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    ProviderMark(provider, 23)
                    Column(Modifier.weight(1f)) {
                        Txt(provider.label, 16, ink, semi)
                        book.connections.sessions[provider]?.let {
                            Txt(
                                if (it.supportsScans) it.model else "Choose an image model",
                                13,
                                muted,
                            )
                        }
                    }
                    Icon(
                        if (picked == provider) Icons.Rounded.CheckCircleOutline
                        else Icons.Rounded.ChevronRight,
                        null,
                        Modifier.size(21.dp),
                        tint = if (picked == provider) accent else muted,
                    )
                }
            }
        }
        Row(
            Modifier.fillMaxWidth()
                .background(softAccent, RoundedCornerShape(15.dp))
                .padding(13.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.VerifiedUser, null, Modifier.size(18.dp), tint = accent)
            Txt(
                "You control automatic scans in Settings → Coach access. Provider charges may apply.",
                13,
                ink,
            )
        }
        val ready =
            book.connections.sessions[picked]?.supportsScans == true &&
                picked != book.connections.scan
        ScanButton(
            (if (ready) "Use for scanning · " else "Continue with ") + picked.label,
            Modifier.fillMaxWidth().testTag("scanConnect"),
            icon = Icons.AutoMirrored.Rounded.ArrowForward,
        ) {
            if (ready) book.useProvider(ModelUse.Scan, picked, d::stop) else next(picked)
        }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Link("Enter meal manually", click = d::manual)
        }
    }
}

@Composable
private fun CheckMealPhoto(d: MealScanDraft, photo: ImageBitmap?) {
    val b = journal
    val session = b.scanConnection
    val blocked = session == null || session.provider.textOnly(session.model)
    val problem = d.step == ScanStep.Trouble
    val destination = session?.destination.orEmpty()
    val focus = LocalFocusManager.current
    val heading =
        when {
            !problem && d.offline -> "Identify food"
            !problem -> "Check your photo"
            d.issue == ScanIssue.Image -> "Try another angle"
            d.issue == ScanIssue.Offline -> "No connection"
            else -> "Couldn’t finish scan"
        }
    BoxWithConstraints(
        Modifier.fillMaxSize().background(Color(0xff0d0c10)).testTag("checkScanPhoto")
    ) {
        val screenHeight = maxHeight
        Column(
            Modifier.fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = screenHeight)
        ) {
            Box(
                Modifier.fillMaxWidth().weight(1f).heightIn(min = 155.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (photo != null)
                    Image(
                        photo,
                        "Selected meal photo",
                        Modifier.matchParentSize(),
                        contentScale = ContentScale.Fit,
                    )
                Box(
                    Modifier.fillMaxWidth()
                        .height(115.dp)
                        .align(Alignment.TopCenter)
                        .background(
                            Brush.verticalGradient(listOf(Color.Black.copy(.7f), Color.Transparent))
                        )
                )
                Row(
                    Modifier.fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    ScanControl("Retake photo", Icons.Rounded.ChevronLeft, onClick = d::retake)
                    ScanControl("Close", Icons.Rounded.Close, onClick = d::close)
                }
            }
            Column(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 29.dp, topEnd = 29.dp))
                    .background(panelFill)
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 17.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Txt(heading, 22, ink, bold, Modifier.weight(1f))
                    if (!problem) ScanGroup(d)
                    else
                        Icon(
                            if (d.issue == ScanIssue.Offline) Icons.Rounded.WifiOff
                            else Icons.Rounded.CenterFocusWeak,
                            null,
                            tint = accent,
                        )
                }
                if (!problem) ScanMode(d, destination) { focus.clearFocus() }
                if (problem) {
                    Txt(d.reason, 14, muted)
                    if (d.issue == ScanIssue.Image)
                        ScanButton(
                            "Retake photo",
                            Modifier.fillMaxWidth(),
                            icon = Icons.Rounded.PhotoCamera,
                            tap = d::retake,
                        )
                    else
                        ScanButton(
                            "Retry with " + destination,
                            Modifier.fillMaxWidth().testTag("scanRetry"),
                            icon = Icons.Rounded.Refresh,
                            tap = d::analyze,
                        )
                    Action(
                        "Use offline recognition",
                        Icons.Rounded.PhoneAndroid,
                        Modifier.fillMaxWidth().testTag("scanFallback"),
                        false,
                    ) {
                        d.stop()
                        d.offline = true
                    }
                    Action(
                        "Enter manually",
                        Icons.Rounded.Edit,
                        Modifier.fillMaxWidth(),
                        false,
                        onTap = d::manual,
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Link("Review photo", click = d::stop)
                        Link("Change model") { d.step = ScanStep.Access }
                    }
                } else if (d.offline) {
                    OfflinePanel(d, destination)
                } else {
                    OutlinedTextField(
                        d.note,
                        { d.note = it.take(500) },
                        Modifier.fillMaxWidth().testTag("scanNote"),
                        placeholder = { Txt("Add details, like oil or sauce", 15, muted) },
                        maxLines = 3,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                        shape = RoundedCornerShape(15.dp),
                        colors =
                            OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = subtle,
                                unfocusedContainerColor = subtle,
                                unfocusedBorderColor = Color.Transparent,
                                focusedBorderColor = accent,
                            ),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        Icon(Icons.Rounded.Lock, null, Modifier.size(16.dp), tint = accent)
                        Txt(
                            when {
                                session == null ->
                                    "Connect an image model with your own key. Your photo stays here until you choose to send it."
                                blocked ->
                                    "This model accepts text only. Select an image model or enter the meal manually."
                                else ->
                                    "Send only this photo and note to $destination (${session.model}) using your connection. You can edit the estimate."
                            },
                            13,
                            muted,
                            Modifier.weight(1f),
                        )
                    }
                    ScanButton(
                        if (blocked) "Connect an image model" else "Scan with $destination",
                        Modifier.fillMaxWidth().testTag("scanConsent"),
                        icon = if (blocked) Icons.Rounded.Key else Icons.Rounded.AutoAwesome,
                        enabled = blocked || photo != null,
                    ) {
                        focus.clearFocus()
                        d.analyze()
                    }
                    FlowRow(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Link("Retake", click = d::retake)
                        Link("Manual", click = d::manual)
                        if (session != null) Link("Change model") { d.step = ScanStep.Access }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ScanTile(food: DetectedFood, photo: ImageBitmap?, size: Int) {
    val pin = food.pin
    val shape = RoundedCornerShape((size * .31f).dp)
    if (photo != null && pin != null) {
        val painter =
            remember(photo, pin) {
                val side = (minOf(photo.width, photo.height) * .19f).roundToInt().coerceAtLeast(1)
                val x =
                    (photo.width * pin.x - side / 2f).roundToInt().coerceIn(0, photo.width - side)
                val y =
                    (photo.height * pin.y - side / 2f).roundToInt().coerceIn(0, photo.height - side)
                BitmapPainter(photo, IntOffset(x, y), IntSize(side, side))
            }
        Image(painter, null, Modifier.size(size.dp).clip(shape), contentScale = ContentScale.Crop)
    } else {
        val row = remember(food) { Entry(Kind.Meal, label = food.original.name) }
        MealImage(row, size)
    }
}

@Composable
internal fun ScanMacros(portion: Portion) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        macros.forEach { m ->
            val tone = m.hue()
            val v = portion.facts.getOrNull(m.ordinal)
            Column(
                Modifier.weight(1f)
                    .background(lerp(panelFill, tone, .105f), RoundedCornerShape(15.dp))
                    .padding(horizontal = 11.dp, vertical = 9.dp)
            ) {
                Txt(m.title, 12, tone, semi, fit = true)
                val text =
                    when {
                        v == null || m.ordinal !in portion.known -> "—"
                        v > 0 && v < .05 -> "<0.1 g"
                        else -> (kotlin.math.round(v * 10) / 10).inputText() + " g"
                    }
                Txt(text, 17, ink, bold, fit = true)
            }
        }
    }
}

@Composable
private fun ScanReview(d: MealScanDraft, photo: ImageBitmap?) {
    val p = journal.profile
    val meal = remember(d.items, d.name, d.row, d.cooking, d.localReview) { d.entry() }
    val m = Metric.Energy
    val energy = p.show(m, meal.nutrient(m))
    val unit = p.unit(m)
    val watch =
        remember(p.allergies, d.items) {
            p.allergies
                .split(",")
                .map { it.trim() }
                .filter { term ->
                    term.isNotBlank() && d.items.any { it.original.name.contains(term, true) }
                }
        }
    var report by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var rename by rememberSaveable { mutableStateOf(false) }
    if (report) ReportDialog(true) { report = false }
    if (rename) {
        var value by rememberSaveable { mutableStateOf(d.name) }
        AlertDialog(
            onDismissRequest = { rename = false },
            title = { Txt("Meal name", 20, ink, bold) },
            text = { OutlinedTextField(value, { value = it.take(80) }, singleLine = true) },
            containerColor = panelFill,
            confirmButton = {
                TextButton(
                    {
                        d.name = value.trim()
                        rename = false
                    },
                    enabled = value.isNotBlank(),
                ) {
                    Text("Save")
                }
            },
            dismissButton = { TextButton({ rename = false }) { Text("Cancel") } },
        )
    }
    Column(
        Modifier.fillMaxSize()
            .safeDrawingPadding()
            .padding(horizontal = 17.dp)
            .testTag("scanReview")
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 60.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Txt("Review meal", 27, ink, bold, Modifier.weight(1f), fit = true)
            ScanGroup(d)
            IconButton(d::close, Modifier.size(42.dp).background(subtle, CircleShape)) {
                Icon(Icons.Rounded.Close, "Close", Modifier.size(19.dp), tint = ink)
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Box(
                Modifier.fillMaxWidth()
                    .padding(top = 5.dp)
                    .height((windowDp.height * .187f).coerceIn(120.dp, 176.dp))
                    .clip(RoundedCornerShape(21.dp))
                    .background(panelFill)
            ) {
                if (photo != null)
                    Image(
                        photo,
                        "Scanned meal",
                        Modifier.matchParentSize(),
                        contentScale = ContentScale.Crop,
                    )
                Box(
                    Modifier.matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Black.copy(.11f),
                                    Color.Transparent,
                                    Color.Black.copy(.8f),
                                )
                            )
                        )
                )
                Box(Modifier.align(Alignment.TopStart).padding(start = 11.dp, top = 10.dp)) {
                    Row(
                        Modifier.clip(CircleShape)
                            .background(Color(0xdd121116))
                            .clickable { menu = true }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            if (d.cached) Icons.Rounded.History
                            else if (d.localReview) Icons.Rounded.PhoneAndroid
                            else Icons.Rounded.AutoAwesome,
                            null,
                            Modifier.size(14.dp),
                            tint = swatches[p.accent],
                        )
                        Txt(
                            when {
                                d.cached -> " Saved estimate "
                                d.localReview -> " Offline match "
                                else -> " AI estimate "
                            },
                            12,
                            Color.White,
                            semi,
                        )
                        Icon(
                            Icons.Rounded.ExpandMore,
                            "Estimate options",
                            Modifier.size(14.dp),
                            tint = Color.White,
                        )
                    }
                    DropdownMenu(menu, { menu = false }, containerColor = panelFill) {
                        if (d.rememberedEstimate) {
                            DropdownMenuItem(
                                text = { Txt("Forget this estimate") },
                                onClick = {
                                    menu = false
                                    d.forgetEstimate()
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Txt("Report AI content") },
                            onClick = {
                                menu = false
                                report = true
                            },
                        )
                        DropdownMenuItem(
                            text = { Txt("Review photo and note") },
                            onClick = {
                                menu = false
                                d.stop()
                            },
                        )
                    }
                }
                Text(
                    d.name,
                    Modifier.align(Alignment.BottomStart)
                        .clickable(onClickLabel = "Rename meal") { rename = true }
                        .padding(14.dp),
                    fontFamily = inter,
                    color = Color.White,
                    fontWeight = bold,
                    fontSize = 22.sp,
                    lineHeight = 25.sp,
                    letterSpacing = (-.7).sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Txt(
                        energy,
                        38,
                        ink,
                        bold,
                        Modifier.weight(1f, false).testTag("scanTotal"),
                        fit = true,
                    )
                    Txt(" $unit", 14, muted, Modifier.padding(top = 13.dp))
                }
                Row(
                    Modifier.clickable(onClick = d::retake).heightIn(min = 45.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Refresh, null, Modifier.size(16.dp), tint = accent)
                    Txt(" Retake", 14, accent, semi)
                }
            }
            if (d.localReview) {
                Txt(
                    "Based on food library servings. Check the amount before logging.",
                    14,
                    muted,
                    Modifier.fillMaxWidth().padding(bottom = 10.dp),
                )
            }
            ScanMacros(Portion(meal.label, meal.grams, meal.nutrients, meal.known))
            ScanAdjustments(d)
            if (watch.isNotEmpty())
                Txt(
                    "Matches your watch list · " + watch.joinToString(),
                    14,
                    readable(gold),
                    Modifier.padding(top = 10.dp),
                )
            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Txt("Ingredients", 19, ink, bold)
                Txt("  ${d.items.size}", 13, muted, Modifier.weight(1f))
                if (d.items.size < 24)
                    Row(
                        Modifier.testTag("scanAddFood")
                            .clickable {
                                d.replacing = false
                                d.picking = true
                            }
                            .heightIn(min = 46.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.Add, null, Modifier.size(16.dp), tint = accent)
                        Txt(" Add food", 14, accent, semi)
                    }
            }
            d.items.forEachIndexed { i, item ->
                val part = meal.parts[i]
                if (i > 0) HorizontalDivider(color = ink.copy(.1f), thickness = .6.dp)
                Row(
                    Modifier.fillMaxWidth()
                        .testTag("scanIngredient$i")
                        .clickable { d.editIndex = i }
                        .heightIn(min = 57.dp)
                        .padding(vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ScanTile(item, photo, 40)
                    Column(Modifier.weight(1f)) {
                        Txt(part.name, 15, ink, semi)
                        Txt(part.grams.portionLabel() + " g · " + item.source.label, 12, muted)
                        if (
                            item.reference.isNotBlank() &&
                                searchKey(item.reference) != searchKey(part.name)
                        ) {
                            Txt("Based on " + item.reference, 12, muted)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Txt(p.show(m, part.facts.first()), 15, ink, bold)
                        Txt(" $unit ", 12, muted)
                        Icon(Icons.Rounded.ChevronRight, null, Modifier.size(16.dp), tint = muted)
                    }
                }
            }
        }
        Txt(
            "Tap a food to adjust its portion.",
            12,
            muted,
            Modifier.fillMaxWidth().padding(vertical = 9.dp),
            center = true,
        )
        ScanButton(
            "Log ${d.row.group.lowercase()} · $energy $unit",
            Modifier.fillMaxWidth().padding(bottom = 13.dp).testTag("logScan"),
            icon = Icons.Rounded.Check,
            tap = d::log,
        )
    }
    if (d.picking) ScanFoodPicker(d)
    else if (d.editIndex in d.items.indices) key(d.editIndex) { ScanPortionEditor(d, photo) }
}
