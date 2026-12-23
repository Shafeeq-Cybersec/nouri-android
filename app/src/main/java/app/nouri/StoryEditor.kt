package app.nouri

import androidx.core.net.toUri

import android.graphics.Bitmap
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*

private enum class CardTool { Photo, Details, Crop, Expand }
internal enum class ExportTo { Save, Share, Instagram, Copy }
internal class ImageActions(
    val working: Boolean,
    private val send: (ExportTo, ((Bitmap) -> Bitmap)?) -> Unit,
) {
    fun export(target: ExportTo, render: ((Bitmap) -> Bitmap)? = null) = send(target, render)
}

@Composable
internal fun rememberImageActions(picture: Bitmap?, size: CardSize?, notify: (String) -> Unit): ImageActions {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var working by remember { mutableStateOf(false) }
    var unavailable by remember { mutableStateOf(false) }
    var pendingSave by remember { mutableStateOf<Bitmap?>(null) }

    fun runExport(block: suspend () -> Unit) {
        if (working) return
        working = true
        notify("")
        scope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { notify("Couldn’t export this image. Try again or choose a different app.") }
            finally { working = false }
        }
    }
    val saveFile = rememberLauncherForActivityResult(CreateDocument("image/png")) { uri ->
        val pending = pendingSave
        pendingSave = null
        if (uri != null && pending != null) runExport {
            withContext(Dispatchers.IO) { pending.writeStory(context.contentResolver.openOutputStream(uri)) }
            notify("Image saved")
        }
    }
    fun export(target: ExportTo, render: ((Bitmap) -> Bitmap)? = null) {
        if (picture == null || working) return
        val fileName = "Nouri-${System.currentTimeMillis()}.png"
        runExport {
            // Snapshot the editor selection on tap, and compose the full-resolution image off the UI thread.
            val output = if (render == null) picture else withContext(Dispatchers.Default) { render(picture) }
            if (target == ExportTo.Save && Build.VERSION.SDK_INT < 29) {
                pendingSave = output
                saveFile.launch(fileName)
            } else if (target == ExportTo.Save && Build.VERSION.SDK_INT >= 29) {
                withContext(Dispatchers.IO) { context.saveStoryToPhotos(output, fileName) }
                notify("Saved to Pictures / Nouri")
            } else {
                val uri = withContext(Dispatchers.IO) { context.prepareStory(output) }
                if (target == ExportTo.Copy) {
                    val clipboard = requireNotNull(context.getSystemService(android.content.ClipboardManager::class.java))
                    clipboard.setPrimaryClip(context.stickerClip(uri))
                    if (Build.VERSION.SDK_INT < 33) notify("Sticker copied")
                    return@runExport
                }
                val instagram = target == ExportTo.Instagram
                if (!context.sendStory(uri, instagram, size == CardSize.Story)) {
                    if (instagram) unavailable = true else notify("No compatible app. Save the image instead.")
                }
            }
        }
    }
    if (unavailable) AlertDialog(onDismissRequest = { unavailable = false }, containerColor = tile,
        title = { Txt("Share to Instagram", 22, ink, bold) },
        text = { Txt("Instagram isn’t available for this image. Save it, then choose it from your gallery when you create a Story. You can also share it in another app.") },
        confirmButton = { Link("Save image") { unavailable = false; export(ExportTo.Save) } },
        dismissButton = { Link("Other apps") { unavailable = false; export(ExportTo.Share) } })
    // Changing a template or privacy option must replace the button's captured bitmap too.
    return remember(picture, size, working, notify) {
        ImageActions(working) { target, render -> export(target, render) }
    }
}

@Composable
internal fun CardButtons(current: Bitmap?, actions: ImageActions) {
    val working = actions.working
    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        val enabled = current?.width == 1080 && !working
        Action("Save", Icons.Outlined.FileDownload, Modifier.weight(1f).testTag("saveCard"), false, enabled) {
            actions.export(ExportTo.Save)
        }
        Box(Modifier.size(52.dp).clip(CircleShape).background(Brush.linearGradient(
            listOf(Color(0xff6741dd), Color(0xffc42bb0), Color(0xffef5065), Color(0xffffae40))))
            .testTag("shareInstagram").clickable(role = Role.Button, enabled = enabled) {
                actions.export(ExportTo.Instagram)
            }, contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(25.dp).semantics { contentDescription = "Instagram" }) {
                val stroke = androidx.compose.ui.graphics.drawscope.Stroke(this.size.width * .095f)
                drawRoundRect(Color.White, androidx.compose.ui.geometry.Offset(stroke.width / 2, stroke.width / 2),
                    androidx.compose.ui.geometry.Size(this.size.width - stroke.width, this.size.height - stroke.width),
                    androidx.compose.ui.geometry.CornerRadius(this.size.width * .26f), style = stroke)
                drawCircle(Color.White, this.size.width * .215f, style = stroke)
                drawCircle(Color.White, this.size.width * .061f,
                    androidx.compose.ui.geometry.Offset(this.size.width * .763f, this.size.height * .237f))
            }
        }
        Action(if (working) "Preparing…" else "Share", Icons.Rounded.IosShare,
            Modifier.weight(1.15f).testTag("sendCard"), enabled = enabled) { actions.export(ExportTo.Share) }
    }
}

@Composable
internal fun FormatStrip(size: CardSize, choose: (CardSize) -> Unit) {
    Row(Modifier.padding(vertical = 8.dp).clip(CircleShape).background(ink.copy(alpha = .065f))
        .padding(3.dp), verticalAlignment = Alignment.CenterVertically) {
        CardSize.entries.forEach { format ->
            val active = size == format
            Box(Modifier.weight(1f).clip(CircleShape).background(if (active) accent else Color.Transparent)
                .testTag("format" + format.name).semantics { selected = active }
                .clickable(role = Role.Tab) { choose(format) }
                .heightIn(min = 38.dp).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
                Txt("${format.name} ${format.ratio}", 13, if (active) base else muted, semi, fit = true)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StoryEditor(route: Route) {
    val b = journal
    val context = LocalContext.current
    val meal = route.entry
    val day = remember { meal?.day ?: b.date }
    val rows = remember { b.entries.filter { it.day == day && it.kind == Kind.Meal } }
    val photos = remember { (listOfNotNull(meal) + rows).filter { it.photo.isNotBlank() }.distinctBy { it.photo } }
    var style by rememberSaveable { mutableStateOf(CardStyle.Spotlight) }
    var size by rememberSaveable { mutableStateOf(CardSize.Story) }
    var title by rememberSaveable { mutableStateOf(meal?.label ?: "My day") }
    var showMacros by rememberSaveable { mutableStateOf(true) }
    var showDate by rememberSaveable { mutableStateOf(false) }
    var breakdown by rememberSaveable { mutableStateOf(false) }
    var photo by rememberSaveable { mutableStateOf(meal?.photo.orEmpty()) }
    var zoom by rememberSaveable(photo) { mutableFloatStateOf(1f) }
    var x by rememberSaveable(photo) { mutableFloatStateOf(.5f) }
    var y by rememberSaveable(photo) { mutableFloatStateOf(.5f) }
    var tool by remember { mutableStateOf<CardTool?>(null) }
    var more by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    val editingCrop = tool == CardTool.Crop
    val artist = remember(context) { StoryArtist(context) }
    val details = remember(title, showDate, showMacros, breakdown, b.profile) {
        cardDetails(rows, day, b.profile, meal, title, showDate, showMacros, breakdown)
    }
    val original = key(photo) {
        produceState<Bitmap?>(null) {
            if (photo.isNotBlank()) {
                value = withContext(Dispatchers.IO) {
                    runCatching {
                        val entry = photos.find { it.photo == photo }
                        if (entry != null) readPhoto(b.image(entry), 2160)
                        else context.readStoryPhoto(photo.toUri())
                    }.getOrNull()
                }
                if (value == null) {
                    photo = ""
                    status = "Couldn’t read this image. Choose another photo."
                }
            }
        }.value
    }
    val design = CardDesign(details, size, CardCrop(zoom, x, y), original)
    val ready = photo.isBlank() || original != null
    // Discard superseded previews so a last-minute privacy change is reflected in the export.
    val renderWidth = if (editingCrop || tool == CardTool.Details) 540 else 1080
    val picture = key(design, style, renderWidth, ready) {
        produceState<Bitmap?>(null) {
            if (ready) {
                if (tool == CardTool.Details) delay(140)
                value = withContext(Dispatchers.Default) { artist.render(style, design, renderWidth) }
            }
        }.value
    }
    val showTemplates = ready && !editingCrop && tool != CardTool.Details
    val thumbs = produceState<Map<CardStyle, Bitmap>>(emptyMap(), details, original, size, showTemplates) {
        if (!showTemplates) return@produceState
        value = withContext(Dispatchers.Default) {
            CardStyle.entries.associateWith { artist.render(it, design, 135) }
        }
    }.value

    val actions = rememberImageActions(picture?.takeIf { it.width == 1080 }, size) { status = it }
    val pick = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) {
            photo = uri.toString()
            status = ""
        }
    }
    BackHandler {
        if (tool != null) tool = null else b.done()
    }
    val shape = RoundedCornerShape(20.dp)
    val background = if (dark) Color(0xff1e162e) else Color(0xffe9defe)
    val compact = windowDp.height < 700.dp || LocalDensity.current.fontScale > 1.3f
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(background, base, base)))
        .safeDrawingPadding().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Orb(Icons.Rounded.Close, "Close preview", tint = ink) { b.done() }
            Txt(if (meal == null) "Share day" else "Share meal", 21, ink, bold,
                Modifier.weight(1f).padding(horizontal = 10.dp), center = true, fit = true)
            Box {
                Orb(Icons.Rounded.MoreHoriz, "More sharing options", tint = ink) { more = true }
                DropdownMenu(more, { more = false }, containerColor = tile) {
                    if (rows.isNotEmpty() || meal != null) {
                        DropdownMenuItem(text = { Txt("What I Ate Today") }, onClick = { b.open(Panel.Collage, meal) })
                        DropdownMenuItem(text = { Txt("Nutrition stickers") }, onClick = { b.open(Panel.Stickers, meal) })
                    }
                    DropdownMenuItem(text = { Txt(if (meal != null) "Share text or meal link" else "Classic daily card") },
                        onClick = {
                            more = false
                            if (meal != null) b.open(Panel.Share, meal, "text") else b.open(Panel.DayCard)
                        })
                }
            }
        }
        val current = picture
        Column(Modifier.weight(1f).fillMaxWidth().then(if (compact) Modifier.verticalScroll(rememberScrollState()) else Modifier),
            horizontalAlignment = Alignment.CenterHorizontally) {
            FormatStrip(size) { size = it; status = "" }
            BoxWithConstraints(Modifier.fillMaxWidth().then(if (compact) Modifier.height(316.dp) else Modifier.weight(1f))
                .padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
                val ratio = 1080f / size.height
                val w = minOf(maxWidth, maxHeight * ratio)
                Box(Modifier.width(w).aspectRatio(ratio).clip(shape).background(tile)
                    .border(1.dp, ink.copy(alpha = .14f), shape).testTag("cardPreview")
                    .pointerInput(style) {
                        var travel = 0f
                        detectHorizontalDragGestures(onDragStart = { travel = 0f }, onDragEnd = {
                            if (kotlin.math.abs(travel) > 40.dp.toPx()) {
                                val styles = CardStyle.entries
                                style = styles[(style.ordinal + (if (travel > 0) -1 else 1) + styles.size) % styles.size]
                                status = ""
                            }
                        }) { change, dx -> change.consume(); travel += dx }
                    }.clickable(enabled = current != null && !editingCrop, onClickLabel = "View full image") {
                        tool = CardTool.Expand
                    }, contentAlignment = Alignment.Center) {
                    if (current != null) Image(current.asImageBitmap(), "${style.name}, ${details.title}, ${details.energy} ${details.unit}", Modifier.fillMaxSize())
                    else CircularProgressIndicator(Modifier.size(25.dp), color = accent, strokeWidth = 2.dp)
                }
            }
            if (editingCrop) {
                @Composable fun Control(name: String, amount: Float, change: (Float) -> Unit) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Txt(name, 14, ink, semi, Modifier.width(92.dp), fit = true)
                        Slider(amount, change, Modifier.weight(1f).testTag("crop$name"))
                    }
                }
                Control("Zoom", (zoom - 1f) / 2) { zoom = 1f + 2 * it }
                Control("Horizontal", x) { x = it }
                Control("Vertical", y) { y = it }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    ToolButton("Photo", Icons.Outlined.PhotoLibrary) { tool = CardTool.Photo }
                    ToolButton("Details", Icons.Outlined.Tune) { tool = CardTool.Details }
                    ToolButton("Crop", Icons.Rounded.Crop, original != null) { tool = CardTool.Crop }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CardStyle.entries.forEach { option ->
                        val active = style == option
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                            .testTag("template" + option.name).semantics { selected = active }
                            .clickable(role = Role.Tab) { style = option; status = "" }.padding(3.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            val frame = RoundedCornerShape(10.dp)
                            Box(Modifier.height(69.dp).aspectRatio(1080f / size.height)
                                .border(2.dp, if (active) accent else Color.Transparent, frame)
                                .padding(4.dp).clip(RoundedCornerShape(6.dp)).background(tile)) {
                                thumbs[option]?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize().testTag("sample" + option.name)) }
                            }
                            Spacer(Modifier.height(3.dp))
                            Txt(option.name, 13, if (active) accent else muted, semi, fit = true)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(9.dp))
        if (editingCrop) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Link("Reset") { x = .5f; y = .5f; zoom = 1f }
                Action("Done", Icons.Rounded.Check, Modifier.weight(1f)) { tool = null }
            }
        } else {
            if (status.isNotBlank()) Txt(status, 14, accent, semi, Modifier.padding(bottom = 8.dp))
            CardButtons(current, actions)
        }
    }

    when (tool) {
        CardTool.Expand -> FullCard(picture) { tool = null }
        CardTool.Details, CardTool.Photo -> ModalBottomSheet(
            onDismissRequest = { tool = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = tile,
        ) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding()
                .padding(horizontal = 22.dp).padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (tool == CardTool.Photo) {
                    Txt("Choose a photo", 23, ink, bold)
                    Hint("This only changes the shared image.")
                    if (photos.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        photos.forEach { entry ->
                            Box(Modifier.clip(RoundedCornerShape(16.dp)).clickable(onClickLabel = "Use " + entry.label) {
                                photo = entry.photo; status = ""; tool = null
                            }) { MealImage(entry, 88) }
                        }
                    }
                    Action("Photo library", Icons.Outlined.PhotoLibrary, Modifier.fillMaxWidth()) {
                        tool = null
                        pick.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
                    }
                    Action("Use illustration", Icons.Outlined.Palette, Modifier.fillMaxWidth(), false) {
                        photo = ""; status = ""; tool = null
                    }
                } else {
                    Txt("Card details", 23, ink, bold)
                    Field("Title", title, modifier = Modifier.testTag("storyTitle")) { title = it.take(64) }
                    SwitchLine("Show macros", showMacros) { showMacros = it }
                    SwitchLine("Show date", showDate) { showDate = it }
                    if (meal?.parts?.isNotEmpty() ?: rows.isNotEmpty()) {
                        SwitchLine(if (meal == null) "List meals" else "List ingredients", breakdown) { breakdown = it }
                    }
                    Hint("Calories come from your diary. A + means a partial total and — means missing data. Notes and profile details stay private.")
                    Action("Done", Icons.Rounded.Check, Modifier.fillMaxWidth()) { tool = null; status = "" }
                }
            }
        }
        else -> Unit
    }
}

@Composable
internal fun ToolButton(label: String, icon: ImageVector, enabled: Boolean = true, click: () -> Unit) {
    val tone = if (enabled) ink else muted.copy(alpha = .55f)
    Row(Modifier.clip(CircleShape).clickable(enabled = enabled, role = Role.Button, onClick = click)
        .heightIn(min = 48.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Icon(icon, null, Modifier.size(18.dp), tint = tone)
        Txt(label, 14, tone, semi, fit = true)
    }
}

@Composable
internal fun FullCard(picture: Bitmap?, dismiss: () -> Unit) {
    androidx.compose.ui.window.Dialog(onDismissRequest = { dismiss() },
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black).clickable { dismiss() }, contentAlignment = Alignment.Center) {
            picture?.let { Image(it.asImageBitmap(), "Image preview", Modifier.fillMaxSize()) }
            Box(Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(12.dp)) {
                Orb(Icons.Rounded.Close, "Close image", tint = Color.White) { dismiss() }
            }
        }
    }
}
