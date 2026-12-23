package app.nouri

import androidx.core.net.toUri

import android.graphics.Bitmap
import android.graphics.Rect
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.draw.drawBehind
import kotlinx.coroutines.*
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import kotlin.math.roundToInt

private fun Modifier.checkers() = drawBehind {
    val cell = 6.dp.toPx()
    drawRect(Color(0xff19181e))
    for (y in 0..(size.height / cell).toInt()) {
        for (x in (y % 2)..(size.width / cell).toInt() step 2)
            drawRect(Color(0xff202026), Offset(x * cell, y * cell), Size(cell, cell))
    }
}

@Composable
private fun StickerCanvas(image: Bitmap?, sticker: Bitmap?, description: String, style: StickerStyle,
    reset: Int, modifier: Modifier, onPreview: (StickerPhoto) -> Unit, changePhoto: () -> Unit) {
    var x by rememberSaveable(style, reset) { mutableFloatStateOf(.5f) }
    var y by rememberSaveable(style, reset) { mutableFloatStateOf(if (style == StickerStyle.Ring) .58f else .742f) }
    var width by rememberSaveable(style, reset) { mutableFloatStateOf(if (style == StickerStyle.Ring) .66f else .81f) }
    val frame = RoundedCornerShape(19.dp)
    BoxWithConstraints(modifier.clip(frame).checkers().border(1.dp, Color.White.copy(.16f), frame)
        .testTag("stickerPreview")) {
        if (image != null) {
            Canvas(Modifier.fillMaxSize()) {
                drawIntoCanvas { it.nativeCanvas.drawMealBackdrop(image, size.width, size.height) }
            }
        }
        if (sticker != null && constraints.maxWidth > 0 && constraints.maxHeight > 0) {
            val ratio = sticker.width.toFloat() / sticker.height
            val w = constraints.maxWidth.toFloat()
            val h = constraints.maxHeight.toFloat()
            val maxScale = minOf(.92f, .89f * h * ratio / w)
            val fraction = width.coerceAtMost(maxScale)
            val dy = fraction * w / ratio / h
            val centerX = x.coerceIn(fraction / 2 + .03f, .97f - fraction / 2)
            val centerY = y.coerceIn(dy / 2 + .04f, .96f - dy / 2)
            val density = LocalDensity.current
            val left = ((centerX - fraction / 2) * w).roundToInt()
            val top = ((centerY - dy / 2) * h).roundToInt()
            val pixelWidth = (fraction * w).roundToInt().coerceAtLeast(1)
            val pixelHeight = (pixelWidth / ratio).roundToInt().coerceAtLeast(1)
            if (image != null) {
                val scene = StickerPhoto(image, constraints.maxWidth, constraints.maxHeight,
                    Rect(left, top, left + pixelWidth, top + pixelHeight))
                SideEffect { onPreview(scene) }
            }
            Box(Modifier.fillMaxSize().pointerInput(style, w, h, ratio) {
                detectTransformGestures { _, pan, zoom, _ ->
                    width = (width * zoom).coerceIn(minOf(.3f, maxScale), maxScale)
                    val half = width * w / ratio / h / 2
                    x = (x + pan.x / w).coerceIn(width / 2 + .03f, .97f - width / 2)
                    y = (y + pan.y / h).coerceIn(half + .04f, .96f - half)
                }
            }) {
                Box(Modifier.absoluteOffset { IntOffset(left, top) }
                    .size(with(density) { pixelWidth.toDp() }, with(density) { pixelHeight.toDp() })) {
                    Box(Modifier.fillMaxSize().border(1.dp, Color(0xffccafff)))
                    Image(sticker.asImageBitmap(), description, Modifier.fillMaxSize().testTag("stickerArt"))
                    listOf(Alignment.TopStart, Alignment.TopEnd, Alignment.BottomStart).forEachIndexed { i, align ->
                        Box(Modifier.align(align).offset(if (i == 1) 6.dp else (-6).dp, if (i == 2) 6.dp else (-6).dp)
                            .size(12.dp).background(Color.White, CircleShape))
                    }
                    Box(Modifier.align(Alignment.BottomEnd).offset(22.dp, 22.dp).size(44.dp)
                        .pointerInput(style, w, maxScale) {
                            detectDragGestures { change, delta ->
                                change.consume()
                                width = (width + 2 * (delta.x + delta.y / ratio) / w / (1 + 1 / (ratio * ratio)))
                                    .coerceIn(minOf(.3f, maxScale), maxScale)
                            }
                        }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.OpenInFull, "Resize sticker", Modifier.size(25.dp).background(Color.White, CircleShape)
                            .padding(5.dp).graphicsLayer { rotationZ = 90f }, tint = Color.Black)
                    }
                }
            }
        } else CircularProgressIndicator(Modifier.align(Alignment.Center).size(25.dp), color = accent, strokeWidth = 2.dp)
        // Leave the top of the photo clear when the sticker is dragged there.
        val photoButton = if (y < .45f) Alignment.BottomEnd else Alignment.TopEnd
        Row(Modifier.align(photoButton).padding(12.dp).clip(CircleShape)
            .background(Color.Black.copy(.64f)).clickable(role = Role.Button, onClick = changePhoto)
            .padding(horizontal = 13.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Outlined.Image, null, Modifier.size(18.dp), tint = Color.White)
            Txt("Change photo", 13, Color.White, semi)
        }
    }
}

@Composable
internal fun StickerEditor(entry: Entry?) {
    val b = journal
    val context = LocalContext.current
    val rows = sharingMeals(entry)
    var mealId by rememberSaveable { mutableStateOf((entry ?: rows.firstOrNull())?.id) }
    val meal = rows.find { it.id == mealId } ?: rows.firstOrNull()
    if (meal == null) {
        SharingScreen("Nutrition stickers", {}) { Hint("Log a meal to make a sticker.") }
        return
    }
    var style by rememberSaveable { mutableStateOf(StickerStyle.Pop) }
    var macros by rememberSaveable { mutableStateOf(true) }
    var brand by rememberSaveable { mutableStateOf(true) }
    var darkInk by rememberSaveable { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    var reset by rememberSaveable { mutableIntStateOf(0) }
    var status by remember { mutableStateOf("") }
    var photo by rememberSaveable(meal.id) { mutableStateOf<String?>(null) }
    val pick = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) { photo = uri.toString(); status = "" }
    }
    var loaded by remember(meal.id, photo) { mutableStateOf(false) }
    val original = key(meal.id, photo) {
        produceState<Bitmap?>(null) {
            val uri = photo
            value = withContext(Dispatchers.IO) {
                runCatching {
                    if (uri != null) context.readStoryPhoto(uri.toUri())
                    else if (meal.photo.isNotBlank()) readPhoto(b.image(meal), 1440) else null
                }.getOrNull()
            }
            if (uri != null && value == null) { photo = null; status = "Couldn’t open this photo. Choose another." }
            else loaded = true
        }.value
    }
    val artist = remember(context) { StickerArtist(context) }
    val data = cardDetails(emptyList(), meal.day, b.profile, meal, "", false, macros, false)
    val sticker = key(data, style, brand, darkInk) {
        produceState<Bitmap?>(null) {
            value = withContext(Dispatchers.Default) { artist.render(style, data, brand, darkInk) }
        }.value
    }
    val samples = produceState<Map<StickerStyle, Bitmap>>(emptyMap(), data, brand, darkInk) {
        value = withContext(Dispatchers.Default) {
            // Leave out the fine print where it would render below the size of a pixel.
            StickerStyle.entries.associateWith {
                val pop = it == StickerStyle.Pop
                artist.render(it, if (pop) data else data.copy(macros = emptyList()), pop && brand, darkInk, 216)
            }
        }
    }.value
    var preview by remember(original, sticker) { mutableStateOf<StickerPhoto?>(null) }
    val actions = rememberImageActions(sticker, null) { status = it }
    val enabled = sticker != null && !actions.working
    val photoReady = original != null && preview != null && enabled
    fun exportPhoto(target: ExportTo) {
        val scene = preview ?: return
        actions.export(target, scene::render)
    }
    val summary = "${style.name}, ${meal.label}, ${data.energy} ${data.unit}"
    SharingScreen("Nutrition stickers", menu = { close ->
        if (original != null) {
            DropdownMenuItem(text = { Txt("Share photo with sticker") }, enabled = photoReady,
                onClick = { close(); exportPhoto(ExportTo.Share) })
            DropdownMenuItem(text = { Txt("Save sticker only") }, enabled = enabled, modifier = Modifier.testTag("saveStickerOnly"),
                onClick = { close(); actions.export(ExportTo.Save) })
        }
        DropdownMenuItem(text = { Txt("Share sticker") }, enabled = enabled,
            onClick = { close(); actions.export(ExportTo.Share) })
        DropdownMenuItem(text = { Txt("Reset preview") }, onClick = { close(); photo = null; reset++ })
        DropdownMenuItem(text = { Txt("What I Ate Today") }, onClick = { close(); b.open(Panel.Collage, entry) })
        DropdownMenuItem(text = { Txt("Share meal") }, onClick = { close(); b.open(Panel.Share, meal) })
    }) { compact ->
        Spacer(Modifier.height(8.dp))
        StickerCanvas(original, sticker, summary, style, reset,
            Modifier.fillMaxWidth().then(if (compact) Modifier.height(350.dp) else Modifier.weight(1f)), onPreview = { preview = it }) {
            pick.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
        }
        Row(Modifier.fillMaxWidth().padding(top = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Txt("Style", 20, ink, bold, Modifier.weight(1f))
            Row(Modifier.clip(CircleShape).clickable(role = Role.Button) { settings = true }
                .heightIn(min = 48.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Outlined.Tune, null, Modifier.size(19.dp), tint = accent)
                Txt("Customize", 15, accent, semi)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            StickerStyle.entries.forEach { option ->
                val active = option == style
                val shape = RoundedCornerShape(14.dp)
                Column(Modifier.weight(1f).clip(shape).semantics { selected = active }
                    .clickable(role = Role.Tab) { style = option; status = "" }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(shape).checkers()
                        .border(2.dp, if (active) accent else Color.Transparent, shape).padding(5.dp)) {
                        samples[option]?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize()) }
                    }
                    Spacer(Modifier.height(5.dp))
                    Txt(option.name, 14, if (active) accent else muted, semi, fit = true)
                }
            }
        }
        val hint = when {
            !loaded -> "Loading photo…"
            original == null -> "Choose a photo or save the transparent sticker."
            else -> "Download saves the photo with your sticker."
        }
        Txt(status.ifBlank { hint }, 13, if (status.isBlank()) muted else accent,
            modifier = Modifier.padding(vertical = 17.dp), center = true, fit = true)
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val canSave = if (original != null) photoReady else loaded && enabled
            Box(Modifier.size(width = 62.dp, height = 54.dp).clip(RoundedCornerShape(17.dp))
                .background(ink.copy(.085f)).testTag(if (original != null) "saveStickerPhoto" else "saveSticker")
                .clickable(enabled = canSave, role = Role.Button) {
                    if (original != null) exportPhoto(ExportTo.Save) else actions.export(ExportTo.Save)
                }, contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.FileDownload, if (original != null) "Save photo with sticker" else "Save sticker",
                    Modifier.size(27.dp), tint = if (canSave) accent else muted)
            }
            Action(if (actions.working) "Preparing…" else "Copy sticker", Icons.Outlined.ContentCopy,
                Modifier.weight(1f).heightIn(min = 54.dp).testTag("copySticker"), enabled = enabled) {
                actions.export(ExportTo.Copy)
            }
        }
    }
    if (settings) SharingSheet("Customize", { settings = false }) {
        Txt("Meal", 17, ink, bold)
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).semantics { selected = meal.id == row.id }
                .clickable(role = Role.RadioButton) { mealId = row.id; status = ""; reset++ }
                .padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MealImage(row, 42)
                Txt(row.label, 15, ink, semi, Modifier.weight(1f))
                if (meal.id == row.id) Icon(Icons.Rounded.CheckCircle, "Selected meal", tint = accent)
            }
        }
        SwitchLine("Show macros", macros) { macros = it }
        SwitchLine("Show Nouri", brand) { brand = it }
        SwitchLine("Dark ink", darkInk) { darkInk = it }
        Hint("Drag or pinch to place the sticker. Download saves the photo as shown. Copy sticker keeps the background transparent.")
        Link("Reset preview") { reset++; photo = null }
    }
}
