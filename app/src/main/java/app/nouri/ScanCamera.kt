package app.nouri

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.File

@Composable
internal fun ScanButton(
    label: String,
    modifier: Modifier = Modifier,
    scan: Boolean = false,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    tap: () -> Unit,
) {
    val fill = swatches[journal.profile.accent]
    val black = Color(0xff181129)
    Row(
        modifier
            .heightIn(min = 50.dp)
            .alpha(if (enabled) 1f else .45f)
            .clip(CircleShape)
            .background(fill)
            .clickable(role = Role.Button, enabled = enabled, onClick = tap)
            .padding(horizontal = 11.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (scan) ScanGlyph(black, 20)
        else if (icon != null) Icon(icon, null, Modifier.size(19.dp), tint = black)
        if (scan || icon != null) Spacer(Modifier.width(7.dp))
        Txt(label, 16, black, semi, Modifier.weight(1f, false), center = true, fit = true)
    }
}

@Composable
private fun ScanGlyph(color: Color, size: Int) {
    Box(Modifier.size(size.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val w = this.size.width
            drawLine(
                color,
                Offset(.22f * w, w / 2),
                Offset(.78f * w, w / 2),
                w * .1f,
                StrokeCap.Round,
            )
        }
        Corners(color, Modifier.fillMaxSize().padding(2.dp), false)
    }
}

@Composable
private fun Corners(color: Color, modifier: Modifier, large: Boolean = true) {
    Canvas(modifier) {
        val d = if (large) 3.dp.toPx() else size.width * .13f
        val l = if (large) 32.dp.toPx() else size.width * .26f
        val r = l * .58f
        for (i in 0..3) {
            val x = if (i % 2 == 0) 0f else size.width
            val y = if (i < 2) 0f else size.height
            val dx = if (x == 0f) 1 else -1
            val dy = if (y == 0f) 1 else -1
            val line =
                Path().apply {
                    moveTo(x + dx * l, y)
                    lineTo(x + dx * r, y)
                    quadraticTo(x, y, x, y + dy * r)
                    lineTo(x, y + dy * l)
                }
            drawPath(line, color, style = Stroke(d, cap = StrokeCap.Round))
        }
    }
}

@Composable
internal fun ScanControl(
    desc: String,
    icon: ImageVector,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    IconButton(onClick, Modifier.size(46.dp), enabled = enabled) {
        Box(
            Modifier.size(38.dp).background(Color.Black.copy(.52f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                desc,
                Modifier.size(20.dp),
                tint = Color.White.copy(if (enabled) 1f else .48f),
            )
        }
    }
}

@Composable
private fun LensHeader(back: () -> Unit, other: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ScanControl("Close scanner", Icons.Rounded.Close, onClick = back)
        Row(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Rounded.AutoAwesome,
                null,
                Modifier.size(18.dp),
                tint = swatches[journal.profile.accent],
            )
            Txt(" AI scan", 19, Color.White, bold)
        }
        other()
    }
}

@Composable
internal fun ScanCamera(d: MealScanDraft) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val b = journal
    val tint = swatches[b.profile.accent]
    fun grant() =
        context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var allowed by remember { mutableStateOf(grant()) }
    var asked by rememberSaveable { mutableStateOf(false) }
    val permission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            allowed = it
        }
    val gallery =
        rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) d.importPhoto(uri)
        }
    LifecycleResumeEffect(Unit) {
        allowed = grant()
        onPauseOrDispose {}
    }
    LaunchedEffect(Unit) {
        if (!allowed && !asked) {
            asked = true
            permission.launch(Manifest.permission.CAMERA)
        }
    }
    var flash by remember { mutableStateOf(false) }
    var hasFlash by remember { mutableStateOf(false) }
    var streaming by remember { mutableStateOf(false) }
    var capturing by remember { mutableStateOf(false) }
    val executor = remember(context) { ContextCompat.getMainExecutor(context) }
    val controller =
        remember(context, allowed) {
            if (allowed)
                runCatching {
                        LifecycleCameraController(context).apply {
                            setEnabledUseCases(CameraController.IMAGE_CAPTURE)
                            imageCaptureMode = ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY
                        }
                    }
                    .getOrNull()
            else null
        }
    val preview =
        remember(context) {
            PreviewView(context).apply {
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                scaleType = PreviewView.ScaleType.FILL_CENTER
            }
        }
    if (controller != null)
        DisposableEffect(controller, owner) {
            var active = true
            val stream =
                androidx.lifecycle.Observer<PreviewView.StreamState> {
                    streaming = it == PreviewView.StreamState.STREAMING
                }
            preview.previewStreamState.observe(owner, stream)
            val ready = controller.initializationFuture
            ready.addListener(
                {
                    if (active)
                        try {
                            ready.get()
                            if (!controller.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA))
                                controller.cameraSelector = CameraSelector.DEFAULT_FRONT_CAMERA
                            preview.controller = controller
                            controller.bindToLifecycle(owner)
                            hasFlash = controller.cameraInfo?.hasFlashUnit() == true
                        } catch (_: Exception) {
                            d.cameraError = "Camera unavailable. Choose a photo instead."
                        }
                },
                executor,
            )
            onDispose {
                active = false
                preview.previewStreamState.removeObserver(stream)
                preview.controller = null
                controller.unbind()
            }
        }
    fun capture() {
        if (!streaming || controller == null || capturing || d.loading) return
        d.cameraError = ""
        val temp =
            runCatching { File.createTempFile("meal-", ".jpg", context.cacheDir) }.getOrNull()
        if (temp == null) {
            d.cameraError = "Not enough space to save the photo."
            return
        }
        capturing = true
        fun failed() {
            temp.delete()
            capturing = false
            d.cameraError = "Couldn’t capture. Try again or choose a photo."
        }
        try {
            controller.imageCaptureFlashMode =
                if (flash) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF
            controller.takePicture(
                ImageCapture.OutputFileOptions.Builder(temp).build(),
                executor,
                object : ImageCapture.OnImageSavedCallback {
                    override fun onError(exception: ImageCaptureException) {
                        failed()
                    }

                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                        capturing = false
                        d.importPhoto(Uri.fromFile(temp), temp)
                    }
                },
            )
        } catch (_: Exception) {
            failed()
        }
    }
    val waiting = capturing || d.loading
    Box(Modifier.fillMaxSize().background(Color(0xff09090d)).testTag("scanCamera")) {
        if (controller != null)
            AndroidView(factory = { preview }, modifier = Modifier.fillMaxSize())
        Box(
            Modifier.fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(.93f),
                        .28f to Color.Black.copy(.24f),
                        .46f to Color.Transparent,
                        .64f to Color.Transparent,
                        .86f to Color.Black.copy(.87f),
                        1f to Color.Black,
                    )
                )
        )
        Column(
            Modifier.fillMaxSize().safeDrawingPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            LensHeader(d::close) {
                ScanControl(
                    if (flash) "Turn flash off" else "Turn flash on",
                    if (flash) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                    hasFlash,
                ) {
                    flash = !flash
                }
            }
            Box(Modifier.background(Color.Black.copy(.5f), CircleShape)) { ScanGroup(d, true) }
            BoxWithConstraints(
                Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                val side = minOf(maxWidth * .88f, (maxHeight - 52.dp).coerceAtLeast(1.dp))
                if (streaming && side > 82.dp) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Txt(
                            "Fit the whole meal in the frame",
                            13,
                            Color.White,
                            semi,
                            Modifier.background(Color.Black.copy(.44f), CircleShape)
                                .padding(horizontal = 13.dp, vertical = 7.dp),
                        )
                        Spacer(Modifier.height(11.dp))
                        Corners(tint, Modifier.size(side))
                    }
                }
                if (!allowed || controller == null || d.cameraError.isNotEmpty()) {
                    Column(
                        Modifier.padding(horizontal = 22.dp)
                            .verticalScroll(rememberScrollState())
                            .background(Color.Black.copy(.7f), RoundedCornerShape(20.dp))
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(Icons.Rounded.PhotoCamera, null, Modifier.size(35.dp), tint = tint)
                        Txt(
                            d.cameraError.ifBlank {
                                if (!allowed)
                                    "Allow camera access to photograph your meal, or use Gallery."
                                else "Camera unavailable. Choose a photo instead."
                            },
                            15,
                            Color.White,
                            Modifier,
                            center = true,
                        )
                        if (!allowed) {
                            TextButton({ permission.launch(Manifest.permission.CAMERA) }) {
                                Txt("Allow camera", 15, tint, semi)
                            }
                            TextButton({
                                context.startActivity(
                                    android.content.Intent(
                                        android.provider.Settings
                                            .ACTION_APPLICATION_DETAILS_SETTINGS,
                                        ("package:" + context.packageName).toUri(),
                                    )
                                )
                            }) {
                                Txt("App settings", 14, tint)
                            }
                        }
                    }
                } else if (!streaming || waiting) CircularProgressIndicator(color = tint)
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    Modifier.weight(1f).testTag("scanGallery").clickable(enabled = !waiting) {
                        try {
                            gallery.launch("image/*")
                        } catch (_: Exception) {
                            d.cameraError = "No photo picker available."
                        }
                    },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val recent =
                        b.entries.firstOrNull {
                            it.photo.isNotBlank() && it.kind in listOf(Kind.Meal, Kind.Photo)
                        }
                    if (recent != null)
                        Box(Modifier.border(1.dp, Color.White, RoundedCornerShape(15.dp))) {
                            Thumbnail(recent, 40)
                        }
                    else
                        Icon(
                            Icons.Rounded.PhotoLibrary,
                            null,
                            Modifier.size(38.dp).padding(5.dp),
                            tint = Color.White,
                        )
                    Txt("Gallery", 13, Color.White, Modifier.padding(top = 4.dp))
                }
                Box(
                    Modifier.size(78.dp)
                        .alpha(if (streaming) 1f else .46f)
                        .clip(CircleShape)
                        .testTag("scanShutter")
                        .semantics { contentDescription = "Take meal photo" }
                        .clickable(
                            role = Role.Button,
                            enabled = streaming && !waiting,
                            onClick = ::capture,
                        )
                        .border(3.dp, tint, CircleShape)
                        .padding(8.dp)
                        .background(tint, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    ScanGlyph(Color(0xff191027), 30)
                }
                Column(
                    Modifier.weight(1f)
                        .testTag("scanManual")
                        .clickable(enabled = !waiting, onClick = d::manual),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        Icons.Rounded.Edit,
                        null,
                        Modifier.size(40.dp)
                            .background(Color.White.copy(.14f), CircleShape)
                            .padding(10.dp),
                        tint = Color.White,
                    )
                    Txt("Manual", 13, Color.White, Modifier.padding(top = 4.dp))
                }
            }
            if (b.geminiScanner != null) GeminiFallback(camera = true)
            else
                Txt(
                    "Identify offline or choose a connected model.",
                    12,
                    Color(0xffdedce8),
                    Modifier.padding(horizontal = 20.dp, vertical = 11.dp),
                    center = true,
                    fit = true,
                )
        }
    }
}

@Composable
internal fun Detecting(d: MealScanDraft, photo: ImageBitmap?) {
    val b = journal
    val tone = swatches[b.profile.accent]
    val reduced = b.profile.reducedMotion
    Box(Modifier.fillMaxSize().background(Color(0xff09090d)).testTag("detecting")) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            LensHeader(d::stop) {
                Box(Modifier.size(46.dp), contentAlignment = Alignment.Center) {
                    ScanGlyph(Color.White, 18)
                }
            }
            BoxWithConstraints(
                Modifier.fillMaxWidth().weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                if (photo != null) {
                    val aspect = photo.width.toFloat() / photo.height
                    val w = minOf(maxWidth, maxHeight * aspect)
                    val h = w / aspect
                    Box(Modifier.size(w, h)) {
                        Image(photo, "Analyzing meal", Modifier.fillMaxSize())
                        Box(
                            Modifier.fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        0f to Color(0xff09090d),
                                        .19f to Color.Transparent,
                                        .8f to Color.Transparent,
                                        1f to Color(0xff09090d),
                                    )
                                )
                        )
                        val width = minOf(w * .89f, h * .94f)
                        Box(Modifier.align(Alignment.Center).size(width)) {
                            Corners(tone, Modifier.fillMaxSize())
                            if (!reduced) {
                                val progress by
                                    rememberInfiniteTransition(label = "Scan")
                                        .animateFloat(
                                            0f,
                                            .81f,
                                            infiniteRepeatable(
                                                tween(2100, easing = FastOutSlowInEasing),
                                                RepeatMode.Reverse,
                                            ),
                                            label = "Sweep",
                                        )
                                Box(Modifier.fillMaxSize().clip(RoundedCornerShape(17.dp))) {
                                    Box(
                                        Modifier.offset {
                                                IntOffset(0, (width.toPx() * progress).toInt())
                                            }
                                            .fillMaxWidth()
                                            .height(width * .19f)
                                            .background(
                                                Brush.verticalGradient(
                                                    listOf(
                                                        Color.Transparent,
                                                        tone.copy(.46f),
                                                        Color.White.copy(.8f),
                                                    ),
                                                    startY = 0f,
                                                    endY = Float.POSITIVE_INFINITY,
                                                )
                                            )
                                            .padding(top = width * .19f - 1.dp)
                                            .background(Color.White)
                                    )
                                }
                            }
                        }
                        if (w > 154.dp && h > 122.dp) {
                            val occupied = mutableListOf<Pair<Dp, Dp>>()
                            for (pin in d.markers) {
                                val x = w * pin.x
                                val y = h * pin.y
                                val up = y > h * .5f
                                val lx = (x - 42.dp).coerceIn(0.dp, w - 84.dp)
                                val ly =
                                    (if (up) y + 22.dp else y - 51.dp).coerceIn(0.dp, h - 30.dp)
                                if (
                                    occupied.any { (px, py) ->
                                        kotlin.math.abs((px - lx).value) < 85 &&
                                            kotlin.math.abs((py - ly).value) < 34
                                    }
                                )
                                    continue
                                occupied += lx to ly
                                Canvas(Modifier.fillMaxSize()) {
                                    drawLine(
                                        Color.White,
                                        Offset(x.toPx(), y.toPx()),
                                        Offset((lx + 42.dp).toPx(), (ly + 15.dp).toPx()),
                                        1.3.dp.toPx(),
                                    )
                                    drawCircle(
                                        Color.White.copy(.4f),
                                        9.dp.toPx(),
                                        Offset(x.toPx(), y.toPx()),
                                    )
                                    drawCircle(
                                        Color.White,
                                        4.5.dp.toPx(),
                                        Offset(x.toPx(), y.toPx()),
                                    )
                                }
                                Box(
                                    Modifier.absoluteOffset(lx, ly)
                                        .size(84.dp, 30.dp)
                                        .background(Color.Black.copy(.79f), CircleShape)
                                        .border(.8.dp, Color.White.copy(.27f), CircleShape)
                                        .padding(horizontal = 7.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Txt(pin.label.take(15), 12, Color.White, semi, fit = true)
                                }
                            }
                        }
                    }
                }
            }
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (d.items.isNotEmpty()) Icon(Icons.Rounded.CheckCircle, null, tint = tone)
                    else if (reduced) Icon(Icons.Rounded.AutoAwesome, null, tint = tone)
                    else
                        CircularProgressIndicator(
                            Modifier.size(17.dp),
                            color = tone,
                            strokeWidth = 2.dp,
                        )
                    Txt(
                        if (d.automaticRequest) "Gemini · Uncertain offline match"
                        else "${b.scanConnection?.destination.orEmpty()} · ${d.row.group}",
                        14,
                        Color.LightGray,
                    )
                }
                val ready = d.items.isNotEmpty()
                val count = if (ready) d.items.size else d.markers.size
                Txt(
                    if (ready) "Estimate ready"
                    else if (count == 0) "Identifying foods…" else "Estimating portions…",
                    24,
                    Color.White,
                    bold,
                )
                if (count > 0)
                    Txt(
                        count.toString() + if (count == 1) " food found" else " foods found",
                        14,
                        Color.LightGray,
                    )
                if (!reduced && !ready)
                    LinearProgressIndicator(
                        Modifier.fillMaxWidth().padding(top = 6.dp),
                        color = tone,
                        trackColor = Color.White.copy(.17f),
                    )
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Link(if (d.automaticRequest) "Use offline results" else "Cancel", tone, d::stop)
                    Row(
                        Modifier.clip(CircleShape)
                            .clickable(enabled = ready) { d.step = ScanStep.Review }
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 6.dp)
                            .alpha(if (ready) 1f else .6f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowForward,
                            null,
                            Modifier.size(17.dp),
                            tint = tone,
                        )
                        Txt("View result", 14, tone, semi)
                    }
                }
            }
        }
    }
}
